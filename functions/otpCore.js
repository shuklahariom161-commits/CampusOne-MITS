"use strict";

const crypto = require("crypto");

const OTP_EXPIRY_MS = 5 * 60 * 1000; // 5 minutes
const RESEND_COOLDOWN_MS = 60 * 1000; // 60 seconds
const MAX_VERIFY_ATTEMPTS = 5;
const RATE_LIMIT_WINDOW_MS = 15 * 60 * 1000; // 15 minutes
const MAX_SENDS_PER_EMAIL_WINDOW = 5;
const MAX_SENDS_PER_IP_WINDOW = 15;

const STUDENT_DOMAIN = "mitsgwl.ac.in";
const FACULTY_DOMAIN = "mitsgwalior.in";
const COLLEGE_ID = "mits_gwalior";
const COLLEGE_NAME = "Madhav Institute of Technology and Science";

function normalizeEmail(raw) {
  return String(raw || "").trim().toLowerCase();
}

function isValidEmailFormat(email) {
  if (!email || typeof email !== "string") return false;
  if (email.length < 6 || email.length > 120) return false;
  return /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(email);
}

/**
 * Strictly maps authorized MITS institutional email domains to CampusOne roles.
 * Rejects any other domain (e.g., gmail.com, mits.ac.in, etc.).
 */
function resolveRoleForCollegeEmail(emailRaw) {
  const email = normalizeEmail(emailRaw);
  if (!isValidEmailFormat(email)) return null;
  const atIdx = email.lastIndexOf("@");
  if (atIdx <= 0) return null;
  const domain = email.slice(atIdx + 1);
  if (domain === STUDENT_DOMAIN) {
    return {
      email,
      domain,
      role: "STUDENT",
      collegeId: COLLEGE_ID,
      collegeName: COLLEGE_NAME,
    };
  }
  if (domain === FACULTY_DOMAIN) {
    return {
      email,
      domain,
      role: "FACULTY",
      collegeId: COLLEGE_ID,
      collegeName: COLLEGE_NAME,
    };
  }
  return null;
}

function hashIdentifier(prefix, value) {
  const digest = crypto
    .createHash("sha256")
    .update(`${prefix}:${String(value || "").trim().toLowerCase()}`)
    .digest("hex")
    .slice(0, 32);
  return `${prefix}_${digest}`;
}

function generateSixDigitOtp() {
  return crypto.randomInt(100000, 1000000).toString();
}

function hashOtp(otp, salt, email, pepper) {
  const resolvedPepper = (typeof pepper === "function" ? pepper() : pepper) || "campusone_dev_pepper";
  return crypto
    .createHmac("sha256", `${resolvedPepper}:${salt}`)
    .update(`${normalizeEmail(email)}:${String(otp)}`)
    .digest("hex");
}

function verifyOtpHash(otp, salt, email, expectedHex, pepper) {
  if (!expectedHex || typeof expectedHex !== "string") return false;
  const actualHex = hashOtp(otp, salt, email, pepper);
  const actualBuf = Buffer.from(actualHex, "hex");
  const expectedBuf = Buffer.from(expectedHex, "hex");
  if (actualBuf.length === 0 || actualBuf.length !== expectedBuf.length) {
    return false;
  }
  return crypto.timingSafeEqual(actualBuf, expectedBuf);
}

function buildDefaultUsername(email, uid) {
  const prefix = normalizeEmail(email)
    .split("@")[0]
    .replace(/[^a-zA-Z0-9._]/g, "_")
    .replace(/^_+|_+$/g, "");
  const safeBase = prefix.length >= 3 ? prefix.slice(0, 23) : "campus";
  const suffix = String(uid || "01")
    .replace(/[^a-zA-Z0-9]/g, "")
    .slice(0, 5)
    .toLowerCase() || "01";
  return `${safeBase}_${suffix}`.slice(0, 30);
}

class OtpHttpError extends Error {
  constructor(status, code, message, extra = {}) {
    super(message);
    this.status = status;
    this.code = code;
    this.extra = extra;
  }
}

function createOtpService({
  db,
  auth,
  sendEmail,
  nowMs = () => Date.now(),
  serverTimestamp = () => new Date(),
  pepper,
}) {
  if (!db) throw new Error("Firestore instance is required");
  if (!auth) throw new Error("Firebase Auth instance is required");
  if (typeof sendEmail !== "function") throw new Error("sendEmail function is required");

  const otpCollection = db.collection("email_otps");
  const rateLimitCollection = db.collection("otp_rate_limits");
  const usersCollection = db.collection("users");
  const directoryCollection = db.collection("directory_profiles");
  const connectionsCollection = db.collection("connections");

  async function checkAndConsumeRateLimit(docId, maxCount, currentNow) {
    const ref = rateLimitCollection.doc(docId);
    return db.runTransaction(async (tx) => {
      const snap = await tx.get(ref);
      const data = snap.exists ? snap.data() : null;
      const windowStart =
        data && typeof data.windowStartMs === "number" && currentNow - data.windowStartMs < RATE_LIMIT_WINDOW_MS
          ? data.windowStartMs
          : currentNow;
      const count =
        data && windowStart === data.windowStartMs && typeof data.count === "number" ? data.count : 0;

      if (count >= maxCount) {
        const retryAfterSeconds = Math.max(1, Math.ceil((windowStart + RATE_LIMIT_WINDOW_MS - currentNow) / 1000));
        return { allowed: false, retryAfterSeconds };
      }

      tx.set(ref, {
        windowStartMs: windowStart,
        count: count + 1,
        updatedAtMs: currentNow,
      });
      return { allowed: true, retryAfterSeconds: 0 };
    });
  }

  async function sendEmailOtp({ emailRaw, clientIp = "unknown" }) {
    const email = normalizeEmail(emailRaw);
    if (!isValidEmailFormat(email)) {
      throw new OtpHttpError(400, "INVALID_EMAIL", "Please enter a valid college email address.");
    }

    const domainInfo = resolveRoleForCollegeEmail(email);
    if (!domainInfo) {
      throw new OtpHttpError(
        400,
        "UNAUTHORIZED_DOMAIN",
        "Unauthorized email domain. Use @mitsgwl.ac.in (Student) or @mitsgwalior.in (Faculty)."
      );
    }

    const currentNow = nowMs();
    const emailDocId = hashIdentifier("email", email);
    const otpRef = otpCollection.doc(emailDocId);

    // Check 60s resend cooldown before consuming rate limit quota
    const existingSnap = await otpRef.get();
    if (existingSnap.exists) {
      const prev = existingSnap.data();
      if (prev && typeof prev.lastSentAtMs === "number" && !prev.deliveryFailed) {
        const elapsed = currentNow - prev.lastSentAtMs;
        if (elapsed >= 0 && elapsed < RESEND_COOLDOWN_MS) {
          const retryAfterSeconds = Math.max(1, Math.ceil((RESEND_COOLDOWN_MS - elapsed) / 1000));
          throw new OtpHttpError(
            429,
            "RESEND_COOLDOWN",
            `Please wait ${retryAfterSeconds}s before requesting a new code.`,
            { retryAfterSeconds }
          );
        }
      }
    }

    const emailLimit = await checkAndConsumeRateLimit(hashIdentifier("rl_email", email), MAX_SENDS_PER_EMAIL_WINDOW, currentNow);
    if (!emailLimit.allowed) {
      throw new OtpHttpError(
        429,
        "RATE_LIMITED",
        `Too many OTP requests for this email. Try again in ${emailLimit.retryAfterSeconds}s.`,
        { retryAfterSeconds: emailLimit.retryAfterSeconds }
      );
    }

    if (clientIp && clientIp !== "unknown") {
      const ipLimit = await checkAndConsumeRateLimit(hashIdentifier("rl_ip", clientIp), MAX_SENDS_PER_IP_WINDOW, currentNow);
      if (!ipLimit.allowed) {
        throw new OtpHttpError(
          429,
          "RATE_LIMITED",
          `Too many OTP requests from this network. Try again in ${ipLimit.retryAfterSeconds}s.`,
          { retryAfterSeconds: ipLimit.retryAfterSeconds }
        );
      }
    }

    const otp = generateSixDigitOtp();
    const salt = crypto.randomBytes(16).toString("hex");
    const otpHash = hashOtp(otp, salt, email, pepper);

    const prevVersion = existingSnap.exists && typeof existingSnap.data()?.version === "number"
      ? existingSnap.data().version
      : 0;

    // Atomically overwrite previous OTP so any older OTP becomes immediately invalid
    await otpRef.set({
      emailHash: emailDocId,
      otpHash,
      salt,
      role: domainInfo.role,
      collegeId: domainInfo.collegeId,
      createdAtMs: currentNow,
      lastSentAtMs: currentNow,
      expiresAtMs: currentNow + OTP_EXPIRY_MS,
      usedAtMs: null,
      attemptCount: 0,
      version: prevVersion + 1,
      deliveryFailed: false,
    });

    try {
      await sendEmail({
        to: email,
        otp,
        role: domainInfo.role,
        expiresMinutes: Math.floor(OTP_EXPIRY_MS / 60000),
      });
    } catch (deliveryErr) {
      // Clear cooldown & invalidate undelivered OTP so user can retry once configured
      await otpRef.set(
        {
          deliveryFailed: true,
          lastSentAtMs: null,
          otpHash: null,
          usedAtMs: currentNow,
        },
        { merge: true }
      );
      if (deliveryErr instanceof OtpHttpError) {
        throw deliveryErr;
      }
      throw new OtpHttpError(
        503,
        "EMAIL_DELIVERY_FAILED",
        deliveryErr?.message || "Failed to send verification email. Check email delivery configuration."
      );
    }

    return {
      ok: true,
      email,
      role: domainInfo.role,
      collegeId: domainInfo.collegeId,
      cooldownSeconds: Math.floor(RESEND_COOLDOWN_MS / 1000),
      expiresInSeconds: Math.floor(OTP_EXPIRY_MS / 1000),
      message: "Verification code sent to your college email.",
    };
  }

  async function resolveOrProvisionAuthUser(email) {
    try {
      const existingAuth = await auth.getUserByEmail(email);
      if (!existingAuth.emailVerified) {
        await auth.updateUser(existingAuth.uid, { emailVerified: true });
      }
      return existingAuth;
    } catch (err) {
      const code = err?.code || err?.errorInfo?.code;
      if (code !== "auth/user-not-found") {
        throw err;
      }
    }

    // Check if an existing user profile already exists with this collegeEmail so chats/groups stay intact
    const byCollegeEmail = await usersCollection
      .where("collegeEmail", "==", email)
      .limit(1)
      .get();

    if (!byCollegeEmail.empty) {
      const docSnap = byCollegeEmail.docs[0];
      const existingUid = docSnap.id;
      try {
        const authByUid = await auth.getUser(existingUid);
        if (!authByUid.emailVerified || normalizeEmail(authByUid.email) !== email) {
          await auth.updateUser(existingUid, { emailVerified: true });
        }
        return authByUid;
      } catch (_) {
        // Fall through to create user pinned to existingUid if possible
        return auth.createUser({
          uid: existingUid,
          email,
          emailVerified: true,
        });
      }
    }

    return auth.createUser({
      email,
      emailVerified: true,
    });
  }

  async function verifyEmailOtp({ emailRaw, otpRaw }) {
    const email = normalizeEmail(emailRaw);
    const otp = String(otpRaw || "").trim();

    if (!isValidEmailFormat(email)) {
      throw new OtpHttpError(400, "INVALID_EMAIL", "Please enter a valid college email address.");
    }
    const domainInfo = resolveRoleForCollegeEmail(email);
    if (!domainInfo) {
      throw new OtpHttpError(
        400,
        "UNAUTHORIZED_DOMAIN",
        "Unauthorized email domain. Use @mitsgwl.ac.in (Student) or @mitsgwalior.in (Faculty)."
      );
    }
    if (!/^\d{6}$/.test(otp)) {
      throw new OtpHttpError(400, "INVALID_OTP_FORMAT", "Please enter a valid 6-digit verification code.");
    }

    const currentNow = nowMs();
    const emailDocId = hashIdentifier("email", email);
    const otpRef = otpCollection.doc(emailDocId);

    const verificationOutcome = await db.runTransaction(async (tx) => {
      const snap = await tx.get(otpRef);
      if (!snap.exists) {
        return { ok: false, status: 400, code: "OTP_NOT_FOUND", message: "No verification code found. Please request a new OTP." };
      }

      const data = snap.data();
      if (!data || !data.otpHash || !data.salt || data.deliveryFailed) {
        return { ok: false, status: 400, code: "OTP_NOT_FOUND", message: "No active verification code found. Please request a new OTP." };
      }
      if (data.usedAtMs != null) {
        return { ok: false, status: 400, code: "OTP_ALREADY_USED", message: "This verification code has already been used. Request a new OTP." };
      }
      const attempts = typeof data.attemptCount === "number" ? data.attemptCount : 0;
      if (attempts >= MAX_VERIFY_ATTEMPTS) {
        return {
          ok: false,
          status: 429,
          code: "MAX_ATTEMPTS_EXCEEDED",
          message: "Maximum incorrect attempts reached. Please request a new OTP.",
          attemptsRemaining: 0,
        };
      }
      if (typeof data.expiresAtMs !== "number" || currentNow > data.expiresAtMs) {
        return { ok: false, status: 400, code: "OTP_EXPIRED", message: "This verification code has expired. Please request a new OTP." };
      }

      const isMatch = verifyOtpHash(otp, data.salt, email, data.otpHash, pepper);
      if (!isMatch) {
        const nextAttempts = attempts + 1;
        tx.update(otpRef, {
          attemptCount: nextAttempts,
          lastFailedAtMs: currentNow,
        });
        const remaining = Math.max(0, MAX_VERIFY_ATTEMPTS - nextAttempts);
        return {
          ok: false,
          status: nextAttempts >= MAX_VERIFY_ATTEMPTS ? 429 : 400,
          code: nextAttempts >= MAX_VERIFY_ATTEMPTS ? "MAX_ATTEMPTS_EXCEEDED" : "INVALID_OTP",
          message:
            remaining > 0
              ? `Incorrect verification code. ${remaining} attempt${remaining === 1 ? "" : "s"} remaining.`
              : "Maximum incorrect attempts reached. Please request a new OTP.",
          attemptsRemaining: remaining,
        };
      }

      // Single-use: invalidate immediately and scrub secret hash material
      tx.update(otpRef, {
        usedAtMs: currentNow,
        otpHash: null,
        salt: null,
      });
      return { ok: true };
    });

    if (!verificationOutcome.ok) {
      throw new OtpHttpError(
        verificationOutcome.status,
        verificationOutcome.code,
        verificationOutcome.message,
        verificationOutcome.attemptsRemaining != null
          ? { attemptsRemaining: verificationOutcome.attemptsRemaining }
          : {}
      );
    }

    const userRecord = await resolveOrProvisionAuthUser(email);
    const uid = userRecord.uid;
    const userRef = usersCollection.doc(uid);
    const userDocSnap = await userRef.get();
    const existingData = userDocSnap.exists ? userDocSnap.data() : null;

    if (existingData && existingData.accountSuspended === true) {
      throw new OtpHttpError(403, "ACCOUNT_SUSPENDED", "Your CampusOne account has been suspended by administration.");
    }

    let profileCreated = false;
    if (!existingData) {
      const nowTs = serverTimestamp();
      const defaultUsername = buildDefaultUsername(email, uid);
      const localDisplay = email.split("@")[0].slice(0, 80) || "Campus Member";
      const emailLookupHash = crypto
        .createHash("sha256")
        .update(`${domainInfo.collegeId}:${email}`)
        .digest("hex")
        .slice(0, 32);

      const userPayload = {
        userId: uid,
        username: defaultUsername,
        realName: localDisplay,
        fullName: localDisplay,
        email,
        collegeEmail: email,
        collegeEmailVerified: true,
        emailVerified: true,
        accountType: domainInfo.role,
        collegeId: domainInfo.collegeId,
        collegeName: domainInfo.collegeName,
        branch: domainInfo.role === "STUDENT" ? "Computer Science" : "",
        department: domainInfo.role === "FACULTY" ? "CSE" : "",
        semester: domainInfo.role === "STUDENT" ? "Sem 1" : "",
        enrollmentNumber: "",
        facultyId: "",
        facultyDesignation: "",
        designation: "",
        verificationStatus: "VERIFIED",
        profileCompleted: false,
        showRealName: false,
        bio: "",
        avatarBase64: null,
        profilePicture: null,
        profilePictureStoragePath: null,
        onlineVisibility: "EVERYONE",
        readReceiptsEnabled: true,
        profileVisibility: "CAMPUS",
        connectionPrivacy: "EVERYONE",
        statusPrivacy: "CONNECTIONS_AND_BRANCH",
        notifyDm: true,
        notifyGroups: true,
        notifyStatuses: true,
        notifyConnections: true,
        notifyAnnouncements: true,
        notifyPreviews: true,
        role: domainInfo.role,
        accountSuspended: false,
        createdAt: nowTs,
        updatedAt: nowTs,
      };

      const directoryPayload = {
        userId: uid,
        username: defaultUsername,
        usernameLower: defaultUsername.toLowerCase(),
        visibleName: "",
        showRealName: false,
        accountType: domainInfo.role,
        collegeId: domainInfo.collegeId,
        collegeName: domainInfo.collegeName,
        branch: domainInfo.role === "STUDENT" ? "Computer Science" : "",
        department: domainInfo.role === "FACULTY" ? "CSE" : "",
        semester: domainInfo.role === "STUDENT" ? "Sem 1" : "",
        facultyDesignation: "",
        designation: "",
        enrollmentLookupHash: "",
        emailLookupHash,
        verificationStatus: "VERIFIED",
        bio: "",
        avatarBase64: null,
        profilePicture: null,
        onlineNow: true,
        lastSeenAt: nowTs,
        onlineVisibility: "EVERYONE",
        readReceiptsEnabled: true,
        profileVisibility: "CAMPUS",
        connectionPrivacy: "EVERYONE",
        accountSuspended: false,
        createdAt: nowTs,
        updatedAt: nowTs,
      };

      const connectionsPayload = {
        userId: uid,
        connectedUserIds: [],
        updatedAt: nowTs,
      };

      await Promise.all([
        userRef.set(userPayload),
        directoryCollection.doc(uid).set(directoryPayload),
        connectionsCollection.doc(uid).set(connectionsPayload),
      ]);
      profileCreated = true;
    }

    const isExistingProfile = Boolean(
      existingData &&
        existingData.profileCompleted !== false &&
        typeof existingData.username === "string" &&
        existingData.username.length >= 3
    );

    const customToken = await auth.createCustomToken(uid, {
      collegeEmail: email,
      collegeEmailVerified: true,
      domainRole: domainInfo.role,
      collegeId: domainInfo.collegeId,
    });

    return {
      ok: true,
      customToken,
      uid,
      email,
      role: domainInfo.role,
      collegeId: domainInfo.collegeId,
      isExistingProfile,
      profileCreated,
    };
  }

  return {
    sendEmailOtp,
    verifyEmailOtp,
  };
}

module.exports = {
  OTP_EXPIRY_MS,
  RESEND_COOLDOWN_MS,
  MAX_VERIFY_ATTEMPTS,
  RATE_LIMIT_WINDOW_MS,
  MAX_SENDS_PER_EMAIL_WINDOW,
  MAX_SENDS_PER_IP_WINDOW,
  STUDENT_DOMAIN,
  FACULTY_DOMAIN,
  COLLEGE_ID,
  COLLEGE_NAME,
  normalizeEmail,
  isValidEmailFormat,
  resolveRoleForCollegeEmail,
  hashIdentifier,
  generateSixDigitOtp,
  hashOtp,
  verifyOtpHash,
  OtpHttpError,
  createOtpService,
};

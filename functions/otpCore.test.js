"use strict";

const { test } = require("node:test");
const assert = require("node:assert/strict");
const {
  OTP_EXPIRY_MS,
  RESEND_COOLDOWN_MS,
  MAX_VERIFY_ATTEMPTS,
  resolveRoleForCollegeEmail,
  hashIdentifier,
  createOtpService,
} = require("./otpCore");

function createInMemoryDb(seedUsers = {}) {
  const store = new Map();
  for (const [uid, data] of Object.entries(seedUsers)) {
    store.set(`users/${uid}`, { ...data });
  }

  function collection(colName) {
    return {
      doc(docId) {
        const path = `${colName}/${docId}`;
        return {
          _path: path,
          async get() {
            const val = store.get(path);
            return {
              id: docId,
              exists: val !== undefined,
              data: () => (val ? { ...val } : undefined),
            };
          },
          async set(data, opts) {
            if (opts && opts.merge && store.has(path)) {
              store.set(path, { ...store.get(path), ...data });
            } else {
              store.set(path, { ...data });
            }
          },
          async update(data) {
            if (!store.has(path)) throw new Error(`Missing doc: ${path}`);
            store.set(path, { ...store.get(path), ...data });
          },
        };
      },
      where(field, op, value) {
        return {
          limit() {
            return {
              async get() {
                const docs = [];
                for (const [k, v] of store.entries()) {
                  if (k.startsWith(`${colName}/`) && op === "==" && v[field] === value) {
                    const id = k.slice(colName.length + 1);
                    docs.push({ id, data: () => ({ ...v }) });
                  }
                }
                return {
                  empty: docs.length === 0,
                  docs,
                };
              },
            };
          },
        };
      },
    };
  }

  return {
    _store: store,
    collection,
    async runTransaction(fn) {
      const tx = {
        get: (ref) => ref.get(),
        set: (ref, data, opts) => ref.set(data, opts),
        update: (ref, data) => ref.update(data),
      };
      return fn(tx);
    },
  };
}

function createFakeAuth(seedUsers = []) {
  const usersByUid = new Map();
  const uidByEmail = new Map();
  let seq = 1;
  for (const u of seedUsers) {
    usersByUid.set(u.uid, { ...u });
    if (u.email) uidByEmail.set(u.email.toLowerCase(), u.uid);
  }
  return {
    async getUserByEmail(email) {
      const uid = uidByEmail.get(email.toLowerCase());
      if (!uid) {
        const err = new Error("User not found");
        err.code = "auth/user-not-found";
        throw err;
      }
      return { ...usersByUid.get(uid) };
    },
    async getUser(uid) {
      const u = usersByUid.get(uid);
      if (!u) {
        const err = new Error("User not found");
        err.code = "auth/user-not-found";
        throw err;
      }
      return { ...u };
    },
    async createUser({ uid, email, emailVerified }) {
      const resolvedUid = uid || `uid_${seq++}`;
      const record = { uid: resolvedUid, email, emailVerified: Boolean(emailVerified) };
      usersByUid.set(resolvedUid, record);
      if (email) uidByEmail.set(email.toLowerCase(), resolvedUid);
      return { ...record };
    },
    async updateUser(uid, patch) {
      const existing = usersByUid.get(uid);
      const next = { ...existing, ...patch };
      usersByUid.set(uid, next);
      return { ...next };
    },
    async createCustomToken(uid, claims) {
      return `custom-token.${uid}.${Buffer.from(JSON.stringify(claims)).toString("base64url")}`;
    },
  };
}

test("Domain resolution strictly enforces Student and Faculty MITS domains", () => {
  assert.equal(resolveRoleForCollegeEmail("0901CS231042@mitsgwl.ac.in")?.role, "STUDENT");
  assert.equal(resolveRoleForCollegeEmail("  PROF.SHARMA@MITSGWALIOR.IN ")?.role, "FACULTY");
  assert.equal(resolveRoleForCollegeEmail("student@gmail.com"), null);
  assert.equal(resolveRoleForCollegeEmail("faculty@mits.ac.in"), null);
  assert.equal(resolveRoleForCollegeEmail("spoof@evil-mitsgwl.ac.in"), null);
  assert.equal(resolveRoleForCollegeEmail("spoof@evil.mitsgwalior.in"), null);
});

test("Student login with @mitsgwl.ac.in sends hashed OTP, verifies once, and assigns STUDENT role", async () => {
  let clock = 1_700_000_000_000;
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const sent = [];
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async (payload) => sent.push(payload),
  });

  const sendRes = await svc.sendEmailOtp({ emailRaw: "Alice23@mitsgwl.ac.in", clientIp: "10.0.0.1" });
  assert.equal(sendRes.ok, true);
  assert.equal(sendRes.role, "STUDENT");
  assert.equal(sent.length, 1);
  assert.match(sent[0].otp, /^\d{6}$/);

  // Verify OTP doc never stores plaintext OTP
  const otpDoc = db._store.get(`email_otps/${hashIdentifier("email", "alice23@mitsgwl.ac.in")}`);
  assert.ok(otpDoc);
  assert.equal(otpDoc.otp, undefined);
  assert.notEqual(otpDoc.otpHash, sent[0].otp);

  // Verify succeeds, mints custom token with STUDENT claim, and auto-creates Firestore STUDENT profile
  const verifyRes = await svc.verifyEmailOtp({ emailRaw: "alice23@mitsgwl.ac.in", otpRaw: sent[0].otp });
  assert.equal(verifyRes.ok, true);
  assert.equal(verifyRes.role, "STUDENT");
  assert.equal(verifyRes.isExistingProfile, false);
  assert.equal(verifyRes.profileCreated, true);
  assert.ok(verifyRes.customToken.startsWith(`custom-token.${verifyRes.uid}.`));

  const createdUser = db._store.get(`users/${verifyRes.uid}`);
  assert.ok(createdUser);
  assert.equal(createdUser.accountType, "STUDENT");
  assert.equal(createdUser.role, "STUDENT");
  assert.equal(createdUser.collegeEmail, "alice23@mitsgwl.ac.in");
  assert.equal(createdUser.collegeEmailVerified, true);
  assert.equal(createdUser.verificationStatus, "VERIFIED");
  assert.equal(createdUser.profileCompleted, false);

  const createdDirectory = db._store.get(`directory_profiles/${verifyRes.uid}`);
  assert.ok(createdDirectory);
  assert.equal(createdDirectory.accountType, "STUDENT");

  const createdConnections = db._store.get(`connections/${verifyRes.uid}`);
  assert.ok(createdConnections);

  // Single-use: replaying the same OTP immediately fails
  await assert.rejects(
    () => svc.verifyEmailOtp({ emailRaw: "alice23@mitsgwl.ac.in", otpRaw: sent[0].otp }),
    (err) => err.code === "OTP_NOT_FOUND" || err.code === "OTP_ALREADY_USED"
  );
});

test("Faculty login with @mitsgwalior.in assigns FACULTY role and preserves existing user UID & data", async () => {
  let clock = 1_700_000_000_000;
  const existingUid = "existing_faculty_uid_77";
  const db = createInMemoryDb({
    [existingUid]: {
      userId: existingUid,
      username: "dr_verma",
      collegeEmail: "dr.verma@mitsgwalior.in",
      accountType: "FACULTY",
    },
  });
  const auth = createFakeAuth([
    { uid: existingUid, email: "dr.verma@mitsgwalior.in", emailVerified: false },
  ]);
  const sent = [];
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async (payload) => sent.push(payload),
  });

  const sendRes = await svc.sendEmailOtp({ emailRaw: "dr.verma@mitsgwalior.in", clientIp: "10.0.0.2" });
  assert.equal(sendRes.role, "FACULTY");

  const verifyRes = await svc.verifyEmailOtp({ emailRaw: "dr.verma@mitsgwalior.in", otpRaw: sent[0].otp });
  assert.equal(verifyRes.uid, existingUid);
  assert.equal(verifyRes.role, "FACULTY");
  assert.equal(verifyRes.isExistingProfile, true);
  assert.equal(verifyRes.profileCreated, false);
});

test("New Faculty login with @mitsgwalior.in auto-creates FACULTY Firestore profile", async () => {
  let clock = 1_700_000_000_000;
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const sent = [];
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async (payload) => sent.push(payload),
  });

  await svc.sendEmailOtp({ emailRaw: "prof.patel@mitsgwalior.in", clientIp: "10.0.0.12" });
  const verifyRes = await svc.verifyEmailOtp({ emailRaw: "prof.patel@mitsgwalior.in", otpRaw: sent[0].otp });
  assert.equal(verifyRes.ok, true);
  assert.equal(verifyRes.role, "FACULTY");
  assert.equal(verifyRes.profileCreated, true);
  assert.equal(verifyRes.isExistingProfile, false);

  const createdUser = db._store.get(`users/${verifyRes.uid}`);
  assert.equal(createdUser.accountType, "FACULTY");
  assert.equal(createdUser.role, "FACULTY");
  assert.equal(createdUser.collegeEmail, "prof.patel@mitsgwalior.in");
  assert.equal(createdUser.verificationStatus, "VERIFIED");
});

test("Wrong OTP increments attempts and locks after 5 failed attempts", async () => {
  let clock = 1_700_000_000_000;
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const sent = [];
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async (payload) => sent.push(payload),
  });

  await svc.sendEmailOtp({ emailRaw: "student1@mitsgwl.ac.in", clientIp: "10.0.0.3" });
  const wrongOtp = sent[0].otp === "000000" ? "111111" : "000000";

  for (let i = 1; i < MAX_VERIFY_ATTEMPTS; i++) {
    await assert.rejects(
      () => svc.verifyEmailOtp({ emailRaw: "student1@mitsgwl.ac.in", otpRaw: wrongOtp }),
      (err) => err.code === "INVALID_OTP" && err.extra.attemptsRemaining === MAX_VERIFY_ATTEMPTS - i
    );
  }

  // 5th wrong attempt triggers MAX_ATTEMPTS_EXCEEDED
  await assert.rejects(
    () => svc.verifyEmailOtp({ emailRaw: "student1@mitsgwl.ac.in", otpRaw: wrongOtp }),
    (err) => err.code === "MAX_ATTEMPTS_EXCEEDED"
  );

  // Even the real OTP is rejected once locked
  await assert.rejects(
    () => svc.verifyEmailOtp({ emailRaw: "student1@mitsgwl.ac.in", otpRaw: sent[0].otp }),
    (err) => err.code === "MAX_ATTEMPTS_EXCEEDED"
  );
});

test("Expired OTP fails after 5 minutes", async () => {
  let clock = 1_700_000_000_000;
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const sent = [];
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async (payload) => sent.push(payload),
  });

  await svc.sendEmailOtp({ emailRaw: "student2@mitsgwl.ac.in", clientIp: "10.0.0.4" });
  clock += OTP_EXPIRY_MS + 1000;

  await assert.rejects(
    () => svc.verifyEmailOtp({ emailRaw: "student2@mitsgwl.ac.in", otpRaw: sent[0].otp }),
    (err) => err.code === "OTP_EXPIRED"
  );
});

test("Resend enforces 60s cooldown and invalidates previous OTP when resent", async () => {
  let clock = 1_700_000_000_000;
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const sent = [];
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async (payload) => sent.push(payload),
  });

  await svc.sendEmailOtp({ emailRaw: "student3@mitsgwl.ac.in", clientIp: "10.0.0.5" });
  const firstOtp = sent[0].otp;

  // Immediate resend within 60s fails
  clock += 10_000;
  await assert.rejects(
    () => svc.sendEmailOtp({ emailRaw: "student3@mitsgwl.ac.in", clientIp: "10.0.0.5" }),
    (err) => err.code === "RESEND_COOLDOWN" && err.extra.retryAfterSeconds === 50
  );

  // After 60s resend succeeds and invalidates firstOtp
  clock += RESEND_COOLDOWN_MS;
  await svc.sendEmailOtp({ emailRaw: "student3@mitsgwl.ac.in", clientIp: "10.0.0.5" });
  assert.equal(sent.length, 2);
  const secondOtp = sent[1].otp;

  if (firstOtp !== secondOtp) {
    await assert.rejects(
      () => svc.verifyEmailOtp({ emailRaw: "student3@mitsgwl.ac.in", otpRaw: firstOtp }),
      (err) => err.code === "INVALID_OTP"
    );
  }

  const verifySecond = await svc.verifyEmailOtp({ emailRaw: "student3@mitsgwl.ac.in", otpRaw: secondOtp });
  assert.equal(verifySecond.ok, true);
});

test("Rate limiting blocks excessive OTP requests per email", async () => {
  let clock = 1_700_000_000_000;
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const svc = createOtpService({
    db,
    auth,
    nowMs: () => clock,
    pepper: "test-pepper",
    sendEmail: async () => {},
  });

  for (let i = 0; i < 5; i++) {
    await svc.sendEmailOtp({ emailRaw: "spammer@mitsgwl.ac.in", clientIp: "10.0.0.9" });
    clock += RESEND_COOLDOWN_MS + 1000;
  }

  await assert.rejects(
    () => svc.sendEmailOtp({ emailRaw: "spammer@mitsgwl.ac.in", clientIp: "10.0.0.9" }),
    (err) => err.code === "RATE_LIMITED"
  );
});

test("Unauthorized domains reject OTP send", async () => {
  const db = createInMemoryDb();
  const auth = createFakeAuth();
  const svc = createOtpService({
    db,
    auth,
    pepper: "test-pepper",
    sendEmail: async () => {
      throw new Error("Should not attempt email send");
    },
  });

  await assert.rejects(
    () => svc.sendEmailOtp({ emailRaw: "user@gmail.com" }),
    (err) => err.code === "UNAUTHORIZED_DOMAIN"
  );
});

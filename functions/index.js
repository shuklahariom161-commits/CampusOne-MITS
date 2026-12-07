"use strict";

const functions = require("firebase-functions/v1");
const admin = require("firebase-admin");
const { getFirestore } = require("firebase-admin/firestore");
const nodemailer = require("nodemailer");
const { createOtpService, OtpHttpError } = require("./otpCore");

if (!admin.apps.length) {
  admin.initializeApp();
}

const REGION = "us-central1";
const PROJECT_ID = process.env.GCLOUD_PROJECT || process.env.GCP_PROJECT || "gen-lang-client-0996973026";
const FIRESTORE_DATABASE_ID =
  process.env.FIRESTORE_DATABASE_ID || "ai-studio-android-campuson-786955c1-2921-490a-b909-82c8725b6f66";

const db = getFirestore(admin.app(), FIRESTORE_DATABASE_ID);
const auth = admin.auth();

function buildEmailHtml({ otp, role, expiresMinutes }) {
  const roleLabel = role === "FACULTY" ? "Faculty Account" : "Student Account";
  return `
  <div style="font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, sans-serif; background:#071120; color:#F1F5F9; padding:32px 20px;">
    <div style="max-width:480px; margin:0 auto; background:#0E1A2F; border:1px solid #233758; border-radius:16px; padding:28px;">
      <div style="font-size:20px; font-weight:700; color:#06B6D4; margin-bottom:4px;">CampusOne</div>
      <div style="font-size:13px; color:#A3B4CE; margin-bottom:24px;">One Campus. One Community. (${roleLabel})</div>
      <div style="font-size:16px; font-weight:600; margin-bottom:10px;">Your Verification Code</div>
      <p style="font-size:14px; color:#A3B4CE; line-height:1.5; margin-bottom:20px;">
        Use the 6-digit code below to verify your college email address and sign in to CampusOne:
      </p>
      <div style="background:#152642; border:1px solid #1D63ED; border-radius:12px; padding:18px; text-align:center; letter-spacing:10px; font-size:32px; font-weight:700; color:#FFFFFF; margin-bottom:20px;">
        ${otp}
      </div>
      <p style="font-size:12px; color:#A3B4CE; line-height:1.5;">
        This code expires in <strong>${expiresMinutes} minutes</strong> and can only be used once.
        If you did not request this code, you can safely ignore this email.
      </p>
    </div>
  </div>`;
}

function isUsableSecret(val) {
  const clean = String(val || "").trim();
  if (!clean) return false;
  const upper = clean.toUpperCase();
  return upper !== "NONE" && upper !== "DISABLED" && upper !== "SMTP";
}

async function sendRealOtpEmail({ to, otp, role, expiresMinutes }) {
  const fromEmail = (process.env.OTP_FROM_EMAIL || process.env.SMTP_USER || "").trim();
  const resendKey = (process.env.RESEND_API_KEY || "").trim();
  const smtpHost = (process.env.SMTP_HOST || "").trim();
  const smtpPort = parseInt(process.env.SMTP_PORT || "587", 10);
  const smtpUser = (process.env.SMTP_USER || "").trim();
  const smtpPass = (process.env.SMTP_PASS || "").trim();

  const subject = `${otp} is your CampusOne verification code`;
  const text = `Your CampusOne verification code is ${otp}. It expires in ${expiresMinutes} minutes and can be used once.`;
  const html = buildEmailHtml({ otp, role, expiresMinutes });

  if (isUsableSecret(resendKey)) {
    const sender = fromEmail || "CampusOne <onboarding@resend.dev>";
    const resp = await fetch("https://api.resend.com/emails", {
      method: "POST",
      headers: {
        Authorization: `Bearer ${resendKey}`,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        from: sender,
        to: [to],
        subject,
        text,
        html,
      }),
    });
    if (!resp.ok) {
      const errBody = await resp.text().catch(() => "");
      throw new OtpHttpError(502, "EMAIL_PROVIDER_ERROR", `Email delivery failed: HTTP ${resp.status} ${errBody}`.trim());
    }
    return;
  }

  if (smtpHost && smtpUser && smtpPass) {
    const transporter = nodemailer.createTransport({
      host: smtpHost,
      port: smtpPort,
      secure: smtpPort === 465,
      auth: {
        user: smtpUser,
        pass: smtpPass,
      },
    });
    await transporter.sendMail({
      from: fromEmail || `"CampusOne" <${smtpUser}>`,
      to,
      subject,
      text,
      html,
    });
    return;
  }

  throw new OtpHttpError(
    503,
    "EMAIL_NOT_CONFIGURED",
    "Email delivery credentials are not configured on Firebase Functions. Set RESEND_API_KEY (or SMTP credentials) as Firebase Secrets / environment variables and redeploy."
  );
}

const otpService = createOtpService({
  db,
  auth,
  sendEmail: sendRealOtpEmail,
  serverTimestamp: () => admin.firestore.FieldValue.serverTimestamp(),
  pepper: () => (process.env.OTP_PEPPER || "").trim() || `${PROJECT_ID}:campusone_otp_pepper`,
});

function setCors(res) {
  res.set("Access-Control-Allow-Origin", "*");
  res.set("Access-Control-Allow-Methods", "POST, OPTIONS");
  res.set("Access-Control-Allow-Headers", "Content-Type");
}

function getClientIp(req) {
  const fwd = req.headers["x-forwarded-for"];
  if (typeof fwd === "string" && fwd.trim()) {
    return fwd.split(",")[0].trim();
  }
  return req.ip || "unknown";
}

function sendErrorResponse(res, err) {
  if (err instanceof OtpHttpError) {
    return res.status(err.status).json({
      ok: false,
      code: err.code,
      message: err.message,
      ...err.extra,
    });
  }
  console.error("Unhandled OTP endpoint error:", err);
  return res.status(500).json({
    ok: false,
    code: "INTERNAL_ERROR",
    message: "Internal server error while processing authentication request.",
  });
}

function parseJsonBody(req) {
  if (req.body && typeof req.body === "object" && !Buffer.isBuffer(req.body)) {
    return req.body;
  }
  const rawText = Buffer.isBuffer(req.body)
    ? req.body.toString("utf8")
    : typeof req.body === "string"
      ? req.body
      : typeof req.rawBody === "string" || Buffer.isBuffer(req.rawBody)
        ? req.rawBody.toString("utf8")
        : "";
  if (!rawText.trim()) return {};
  try {
    const parsed = JSON.parse(rawText);
    return parsed && typeof parsed === "object" ? parsed : {};
  } catch (_) {
    throw new OtpHttpError(400, "INVALID_JSON", "Request body must be valid JSON.");
  }
}

exports.sendEmailOtp = functions
  .region(REGION)
  .runWith({ secrets: ["OTP_PEPPER", "RESEND_API_KEY"] })
  .https.onRequest(async (req, res) => {
    setCors(res);
    if (req.method === "OPTIONS") return res.status(204).send("");
    if (req.method !== "POST") {
      return res.status(405).json({ ok: false, code: "METHOD_NOT_ALLOWED", message: "Use POST." });
    }
    try {
      const body = parseJsonBody(req);
      const result = await otpService.sendEmailOtp({
        emailRaw: body.email,
        clientIp: getClientIp(req),
      });
      return res.status(200).json(result);
    } catch (err) {
      return sendErrorResponse(res, err);
    }
  });

exports.verifyEmailOtp = functions
  .region(REGION)
  .runWith({ secrets: ["OTP_PEPPER"] })
  .https.onRequest(async (req, res) => {
    setCors(res);
    if (req.method === "OPTIONS") return res.status(204).send("");
    if (req.method !== "POST") {
      return res.status(405).json({ ok: false, code: "METHOD_NOT_ALLOWED", message: "Use POST." });
    }
    try {
      const body = parseJsonBody(req);
      const result = await otpService.verifyEmailOtp({
        emailRaw: body.email,
        otpRaw: body.otp,
      });
      return res.status(200).json(result);
    } catch (err) {
      return sendErrorResponse(res, err);
    }
  });

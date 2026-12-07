package com.example.data

import android.util.Log
import com.example.BuildConfig
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

data class SendOtpResponse(
    val email: String,
    val role: AccountType,
    val collegeId: String,
    val cooldownSeconds: Int,
    val expiresInSeconds: Int,
    val message: String
)

data class VerifyOtpResponse(
    val uid: String,
    val email: String,
    val role: AccountType,
    val collegeId: String,
    val isExistingProfile: Boolean
)

class OtpBackendException(
    val code: String,
    override val message: String,
    val retryAfterSeconds: Int? = null,
    val attemptsRemaining: Int? = null
) : Exception(message)

object EmailOtpAuthClient {
    private const val TAG = "EmailOtpAuthClient"

    @Volatile
    var lastVerifiedEmail: String? = null
        private set

    @Volatile
    var lastVerifiedRole: AccountType? = null
        private set

    internal fun resolveFunctionsBaseUri(
        raw: String? = runCatching { BuildConfig.OTP_FUNCTIONS_BASE_URI }.getOrNull()
    ): Result<String> {
        val trimmed = raw?.trim()?.trimEnd('/').orEmpty()
        if (trimmed.isBlank()) {
            return Result.failure(
                OtpBackendException(
                    code = "BACKEND_NOT_CONFIGURED",
                    message = "OTP backend URI is not configured. Deploy functions/ to Firebase and set OTP_FUNCTIONS_BASE_URI in Google AI Studio Secrets."
                )
            )
        }
        val lower = trimmed.lowercase()
        if (lower.contains("your_") || lower.contains("change_me") || lower.contains("example.com") || lower.contains("<")) {
            return Result.failure(
                OtpBackendException(
                    code = "BACKEND_NOT_CONFIGURED",
                    message = "OTP_FUNCTIONS_BASE_URI still contains a placeholder value. Set your deployed Firebase Functions URI in Google AI Studio Secrets."
                )
            )
        }
        val parsedUri = runCatching { URI(trimmed) }.getOrNull()
        val scheme = parsedUri?.scheme?.lowercase().orEmpty()
        val host = parsedUri?.host?.lowercase().orEmpty()
        val isLocalEmulator = scheme == "http" && (host == "10.0.2.2" || host == "127.0.0.1" || host == "localhost")
        if (parsedUri == null || host.isBlank() || (scheme != "https" && !isLocalEmulator)) {
            return Result.failure(
                OtpBackendException(
                    code = "INVALID_BACKEND_URI",
                    message = "OTP_FUNCTIONS_BASE_URI must be a valid HTTPS Cloud Functions base URL."
                )
            )
        }
        return Result.success(trimmed)
    }

    suspend fun sendEmailOtp(emailRaw: String): Result<SendOtpResponse> = withContext(Dispatchers.IO) {
        try {
            val normalized = DomainRolePolicy.normalizeEmail(emailRaw)
            if (!DomainRolePolicy.isValidEmailFormat(normalized)) {
                return@withContext Result.failure(
                    OtpBackendException("INVALID_EMAIL", "Please enter a valid college email address.")
                )
            }
            if (DomainRolePolicy.resolveForEmail(normalized) == null) {
                return@withContext Result.failure(
                    OtpBackendException(
                        "UNAUTHORIZED_DOMAIN",
                        "Unauthorized email domain. Use @mitsgwl.ac.in (Student) or @mitsgwalior.in (Faculty)."
                    )
                )
            }

            val baseUri = resolveFunctionsBaseUri().getOrElse { err ->
                return@withContext Result.failure(err)
            }
            val json = postJson(
                baseUri = baseUri,
                endpointPath = "sendEmailOtp",
                body = JSONObject().put("email", normalized)
            )
            val role = safeEnumValue(json.optString("role"), AccountType.STUDENT)
            Result.success(
                SendOtpResponse(
                    email = json.optString("email", normalized),
                    role = role,
                    collegeId = json.optString("collegeId", DomainRolePolicy.MITS_COLLEGE_ID),
                    cooldownSeconds = json.optInt("cooldownSeconds", 60),
                    expiresInSeconds = json.optInt("expiresInSeconds", 300),
                    message = json.optString("message", "Verification code sent to your college email.")
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: OtpBackendException) {
            Result.failure(e)
        } catch (e: Exception) {
            Log.e(TAG, "sendEmailOtp failed", e)
            Result.failure(mapNetworkException(e))
        }
    }

    suspend fun verifyEmailOtp(emailRaw: String, otpRaw: String): Result<VerifyOtpResponse> = withContext(Dispatchers.IO) {
        try {
            val normalized = DomainRolePolicy.normalizeEmail(emailRaw)
            val otp = otpRaw.trim()
            if (DomainRolePolicy.resolveForEmail(normalized) == null) {
                return@withContext Result.failure(
                    OtpBackendException(
                        "UNAUTHORIZED_DOMAIN",
                        "Unauthorized email domain. Use @mitsgwl.ac.in (Student) or @mitsgwalior.in (Faculty)."
                    )
                )
            }
            if (!otp.matches(Regex("^\\d{6}$"))) {
                return@withContext Result.failure(
                    OtpBackendException("INVALID_OTP_FORMAT", "Please enter all 6 digits of your verification code.")
                )
            }

            val baseUri = resolveFunctionsBaseUri().getOrElse { err ->
                return@withContext Result.failure(err)
            }
            val json = postJson(
                baseUri = baseUri,
                endpointPath = "verifyEmailOtp",
                body = JSONObject()
                    .put("email", normalized)
                    .put("otp", otp)
            )

            val customToken = json.optString("customToken")
            if (customToken.isBlank()) {
                return@withContext Result.failure(
                    OtpBackendException("INVALID_RESPONSE", "Authentication token was missing from server response.")
                )
            }

            Firebase.auth.signInWithCustomToken(customToken).await()
            val role = safeEnumValue(json.optString("role"), AccountType.STUDENT)
            val verifiedEmail = json.optString("email", normalized)
            lastVerifiedEmail = verifiedEmail
            lastVerifiedRole = role

            Result.success(
                VerifyOtpResponse(
                    uid = json.optString("uid"),
                    email = verifiedEmail,
                    role = role,
                    collegeId = json.optString("collegeId", DomainRolePolicy.MITS_COLLEGE_ID),
                    isExistingProfile = json.optBoolean("isExistingProfile", false)
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: OtpBackendException) {
            Result.failure(e)
        } catch (e: FirebaseAuthException) {
            Log.e(TAG, "Firebase custom token sign-in failed", e)
            Result.failure(
                OtpBackendException(
                    "AUTH_TOKEN_ERROR",
                    e.localizedMessage ?: "OTP verified, but Firebase sign-in failed. Verify project configuration."
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "verifyEmailOtp failed", e)
            Result.failure(mapNetworkException(e))
        }
    }

    suspend fun resolveAuthenticatedCollegeEmail(user: FirebaseUser?): String {
        val direct = user?.email?.trim().orEmpty()
        if (direct.isNotBlank()) return direct
        val cached = lastVerifiedEmail?.trim().orEmpty()
        if (cached.isNotBlank()) return cached
        val claimEmail = runCatching {
            val tokenResult = user?.getIdToken(false)?.await()
            (tokenResult?.claims?.get("collegeEmail") as? String)
                ?: (tokenResult?.claims?.get("email") as? String)
        }.getOrNull().orEmpty()
        return claimEmail.trim()
    }

    internal fun parseBackendError(
        httpStatus: Int,
        baseUri: String,
        rawBody: String
    ): OtpBackendException {
        if (httpStatus == 404) {
            return OtpBackendException(
                code = "BACKEND_NOT_DEPLOYED",
                message = "Email OTP Cloud Functions are not deployed at $baseUri yet. Deploy functions/ to Firebase (us-central1) and check OTP_FUNCTIONS_BASE_URI in Google AI Studio Secrets."
            )
        }

        val parsed = runCatching { JSONObject(rawBody) }.getOrNull()
        val errCode = parsed?.optString("code")?.takeIf { it.isNotBlank() }
            ?: parsed?.optString("error")?.takeIf { it.isNotBlank() }
            ?: "HTTP_$httpStatus"
        val rawMsg = parsed?.optString("message")?.trim().orEmpty()

        val friendlyMessage = when {
            errCode == "EMAIL_NOT_CONFIGURED" || (httpStatus == 503 && rawMsg.isBlank()) ->
                rawMsg.ifBlank {
                    "OTP email delivery is not configured on Firebase Functions yet. Set RESEND_API_KEY or SMTP credentials in functions/.env and redeploy."
                }
            errCode == "EMAIL_PROVIDER_ERROR" || errCode == "EMAIL_DELIVERY_FAILED" || httpStatus == 502 ->
                rawMsg.ifBlank {
                    "The email provider rejected or failed to deliver the verification code. Check your sender address and provider credentials in functions/.env."
                }
            httpStatus >= 500 ->
                rawMsg.ifBlank {
                    "OTP authentication server returned HTTP $httpStatus. Check Firebase Functions logs and try again."
                }
            else ->
                rawMsg.ifBlank {
                    "Server returned HTTP $httpStatus while processing OTP request."
                }
        }

        val retryAfter = if (parsed?.has("retryAfterSeconds") == true) {
            parsed.optInt("retryAfterSeconds")
        } else null
        val attemptsLeft = if (parsed?.has("attemptsRemaining") == true) {
            parsed.optInt("attemptsRemaining")
        } else null

        return OtpBackendException(
            code = errCode,
            message = friendlyMessage,
            retryAfterSeconds = retryAfter,
            attemptsRemaining = attemptsLeft
        )
    }

    internal fun mapNetworkException(e: Exception): OtpBackendException {
        return when (e) {
            is UnknownHostException -> OtpBackendException(
                code = "NETWORK_UNREACHABLE",
                message = "Cannot reach the OTP backend server. Check your internet connection or verify OTP_FUNCTIONS_BASE_URI in Google AI Studio Secrets."
            )
            is SocketTimeoutException -> OtpBackendException(
                code = "NETWORK_TIMEOUT",
                message = "The OTP verification server took too long to respond. Please check your connection and try again."
            )
            is ConnectException -> OtpBackendException(
                code = "CONNECTION_FAILED",
                message = "Could not connect to the OTP backend server. Verify OTP_FUNCTIONS_BASE_URI in Google AI Studio Secrets."
            )
            is SSLException -> OtpBackendException(
                code = "SSL_ERROR",
                message = "Secure HTTPS connection to the OTP backend failed. Verify OTP_FUNCTIONS_BASE_URI."
            )
            else -> OtpBackendException(
                code = "NETWORK_ERROR",
                message = e.message?.takeIf { it.isNotBlank() }
                    ?: "Unable to connect to OTP verification service."
            )
        }
    }

    private fun postJson(baseUri: String, endpointPath: String, body: JSONObject): JSONObject {
        val urlStr = "${baseUri.trimEnd('/')}/$endpointPath"
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body.toString())
                writer.flush()
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val rawText = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()

            if (code in 200..299) {
                return if (rawText.isBlank()) JSONObject() else JSONObject(rawText)
            }

            throw parseBackendError(httpStatus = code, baseUri = baseUri, rawBody = rawText)
        } finally {
            conn.disconnect()
        }
    }
}

fun signOutUser(
    scope: CoroutineScope,
    onSignOutComplete: () -> Unit = {}
) {
    scope.launch {
        withContext(NonCancellable) {
            try {
                Firebase.auth.signOut()
            } finally {
                onSignOutComplete()
            }
        }
    }
}

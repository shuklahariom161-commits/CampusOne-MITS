package com.example

import com.example.data.AccountType
import com.example.data.CollegeCatalog
import com.example.data.DomainRolePolicy
import com.example.data.EmailOtpAuthClient
import com.example.data.OtpBackendException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.SocketTimeoutException
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EmailOtpDomainRoleTest {

    @Test
    fun `buildConfig OTP_FUNCTIONS_BASE_URI resolves to expected Firebase region and project`() {
        val resolved = EmailOtpAuthClient.resolveFunctionsBaseUri()
        assertTrue(resolved.isSuccess)
        assertEquals(
            "https://us-central1-gen-lang-client-0996973026.cloudfunctions.net",
            resolved.getOrNull()
        )
    }

    @Test
    fun `mitsgwl ac in maps strictly to STUDENT`() {
        val resolved = DomainRolePolicy.resolveForEmail("  Rahul.Sharma@MITSGWL.AC.IN ")
        assertNotNull(resolved)
        assertEquals("rahul.sharma@mitsgwl.ac.in", resolved!!.email)
        assertEquals(AccountType.STUDENT, resolved.accountType)
        assertEquals(DomainRolePolicy.MITS_COLLEGE_ID, resolved.collegeId)
    }

    @Test
    fun `mitsgwalior in maps strictly to FACULTY`() {
        val resolved = DomainRolePolicy.resolveForEmail("prof.verma@mitsgwalior.in")
        assertNotNull(resolved)
        assertEquals("prof.verma@mitsgwalior.in", resolved!!.email)
        assertEquals(AccountType.FACULTY, resolved.accountType)
        assertEquals(DomainRolePolicy.MITS_COLLEGE_ID, resolved.collegeId)
    }

    @Test
    fun `unauthorized domains and subdomains are rejected`() {
        assertNull(DomainRolePolicy.resolveForEmail("user@gmail.com"))
        assertNull(DomainRolePolicy.resolveForEmail("user@mits.ac.in"))
        assertNull(DomainRolePolicy.resolveForEmail("spoof@sub.mitsgwl.ac.in"))
        assertNull(DomainRolePolicy.resolveForEmail("spoof@evil.mitsgwalior.in"))
        assertNull(DomainRolePolicy.resolveForEmail("invalid-email"))
        assertNull(DomainRolePolicy.resolveForEmail(""))
    }

    @Test
    fun `college catalog enforces strict MITS domain approval`() {
        val mits = CollegeCatalog.defaultColleges.first()
        assertTrue(CollegeCatalog.isApprovedDomain("student@mitsgwl.ac.in", mits))
        assertTrue(CollegeCatalog.isApprovedDomain("faculty@mitsgwalior.in", mits))
        assertFalse(CollegeCatalog.isApprovedDomain("outsider@gmail.com", mits))
        assertFalse(CollegeCatalog.isApprovedDomain("fake@x.mitsgwl.ac.in", mits))
    }

    @Test
    fun `resolveFunctionsBaseUri trims trailing slash and validates schemes`() {
        val valid = EmailOtpAuthClient.resolveFunctionsBaseUri(
            "  https://us-central1-gen-lang-client-0996973026.cloudfunctions.net/  "
        )
        assertTrue(valid.isSuccess)
        assertEquals(
            "https://us-central1-gen-lang-client-0996973026.cloudfunctions.net",
            valid.getOrNull()
        )

        val blank = EmailOtpAuthClient.resolveFunctionsBaseUri("   ")
        assertTrue(blank.isFailure)
        assertEquals("BACKEND_NOT_CONFIGURED", (blank.exceptionOrNull() as OtpBackendException).code)

        val placeholder = EmailOtpAuthClient.resolveFunctionsBaseUri("https://YOUR_REGION-YOUR_PROJECT.cloudfunctions.net")
        assertTrue(placeholder.isFailure)
        assertEquals("BACKEND_NOT_CONFIGURED", (placeholder.exceptionOrNull() as OtpBackendException).code)

        val insecureRemote = EmailOtpAuthClient.resolveFunctionsBaseUri("http://example-host.cloudfunctions.net")
        assertTrue(insecureRemote.isFailure)
        assertEquals("INVALID_BACKEND_URI", (insecureRemote.exceptionOrNull() as OtpBackendException).code)

        val localEmulator = EmailOtpAuthClient.resolveFunctionsBaseUri("http://10.0.2.2:5001/gen-lang-client-0996973026/us-central1/")
        assertTrue(localEmulator.isSuccess)
    }

    @Test
    fun `parseBackendError extracts code retryAfter and friendly 404 or 503 messages`() {
        val notDeployed = EmailOtpAuthClient.parseBackendError(
            httpStatus = 404,
            baseUri = "https://us-central1-gen-lang-client-0996973026.cloudfunctions.net",
            rawBody = "Not Found"
        )
        assertEquals("BACKEND_NOT_DEPLOYED", notDeployed.code)
        assertTrue(notDeployed.message.contains("not deployed", ignoreCase = true))

        val cooldown = EmailOtpAuthClient.parseBackendError(
            httpStatus = 429,
            baseUri = "https://us-central1-gen-lang-client-0996973026.cloudfunctions.net",
            rawBody = """{"ok":false,"code":"RESEND_COOLDOWN","message":"Please wait 42s before requesting a new code.","retryAfterSeconds":42}"""
        )
        assertEquals("RESEND_COOLDOWN", cooldown.code)
        assertEquals(42, cooldown.retryAfterSeconds)
        assertEquals("Please wait 42s before requesting a new code.", cooldown.message)

        val unconfiguredEmail = EmailOtpAuthClient.parseBackendError(
            httpStatus = 503,
            baseUri = "https://us-central1-gen-lang-client-0996973026.cloudfunctions.net",
            rawBody = """{"ok":false,"code":"EMAIL_NOT_CONFIGURED"}"""
        )
        assertEquals("EMAIL_NOT_CONFIGURED", unconfiguredEmail.code)
        assertTrue(unconfiguredEmail.message.contains("RESEND_API_KEY", ignoreCase = true))
    }

    @Test
    fun `mapNetworkException translates DNS and timeout errors clearly`() {
        val dnsErr = EmailOtpAuthClient.mapNetworkException(UnknownHostException("host"))
        assertEquals("NETWORK_UNREACHABLE", dnsErr.code)
        assertTrue(dnsErr.message.contains("OTP_FUNCTIONS_BASE_URI"))

        val timeoutErr = EmailOtpAuthClient.mapNetworkException(SocketTimeoutException("timeout"))
        assertEquals("NETWORK_TIMEOUT", timeoutErr.code)
    }
}

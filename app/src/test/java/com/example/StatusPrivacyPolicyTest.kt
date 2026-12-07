package com.example

import com.example.data.AccountType
import com.example.data.StatusAudience
import com.example.data.StatusPrivacyPolicy
import com.example.data.UserAccount
import com.example.data.VerificationStatus
import com.example.data.isFacultyAccount
import com.example.data.isVerifiedFacultyAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusPrivacyPolicyTest {

    private fun studentAccount(
        statusPrivacy: String = StatusAudience.CONNECTIONS_AND_BRANCH.name
    ) = UserAccount(
        userId = "stu_1",
        username = "student_one",
        accountType = AccountType.STUDENT.name,
        verificationStatus = VerificationStatus.VERIFIED.name,
        statusPrivacy = statusPrivacy
    )

    private fun facultyAccount(
        verificationStatus: String = VerificationStatus.VERIFIED.name,
        statusPrivacy: String = StatusAudience.CONNECTIONS_AND_BRANCH.name,
        suspended: Boolean = false
    ) = UserAccount(
        userId = "fac_1",
        username = "prof_sharma",
        accountType = AccountType.FACULTY.name,
        verificationStatus = verificationStatus,
        statusPrivacy = statusPrivacy,
        accountSuspended = suspended
    )

    @Test
    fun studentAccount_onlyReceivesConnectionsAndConnectionsPlusBranch() {
        val student = studentAccount()
        val allowed = StatusPrivacyPolicy.allowedCreateAudiences(student)
        assertEquals(
            listOf(StatusAudience.CONNECTIONS, StatusAudience.CONNECTIONS_AND_BRANCH),
            allowed
        )
        assertFalse(StatusAudience.CENTRAL in allowed)
        assertFalse(StatusPrivacyPolicy.canPublishCentralStatus(student))
        assertFalse(student.isFacultyAccount())
    }

    @Test
    fun studentAccount_sanitizesCentralOrBranchToSafeAudience() {
        val student = studentAccount(statusPrivacy = StatusAudience.CENTRAL.name)
        assertEquals(
            StatusAudience.CONNECTIONS_AND_BRANCH,
            StatusPrivacyPolicy.defaultCreateAudience(student)
        )
        assertEquals(
            StatusAudience.CONNECTIONS_AND_BRANCH,
            StatusPrivacyPolicy.sanitizeAudienceForAccount(StatusAudience.CENTRAL, student)
        )
        assertEquals(
            StatusAudience.CONNECTIONS,
            StatusPrivacyPolicy.sanitizeAudienceForAccount(StatusAudience.CONNECTIONS, student)
        )
    }

    @Test
    fun verifiedFacultyAccount_hasAllThreeOptionsAndCanPublishCentralStatus() {
        val faculty = facultyAccount(verificationStatus = VerificationStatus.VERIFIED.name)
        val allowed = StatusPrivacyPolicy.allowedCreateAudiences(faculty)
        assertEquals(
            listOf(
                StatusAudience.CONNECTIONS,
                StatusAudience.CONNECTIONS_AND_BRANCH,
                StatusAudience.CENTRAL
            ),
            allowed
        )
        assertTrue(faculty.isVerifiedFacultyAccount())
        assertTrue(StatusPrivacyPolicy.canPublishCentralStatus(faculty))
        assertEquals(
            StatusAudience.CENTRAL,
            StatusPrivacyPolicy.sanitizeAudienceForAccount(StatusAudience.CENTRAL, faculty)
        )
    }

    @Test
    fun adminVerifiedFaculty_canPublishCentralStatus_whilePendingOrSuspendedCannot() {
        val adminVerifiedFaculty = facultyAccount(verificationStatus = VerificationStatus.ADMIN_VERIFIED.name)
        val pendingFaculty = facultyAccount(verificationStatus = VerificationStatus.PENDING.name)
        val suspendedFaculty = facultyAccount(suspended = true)

        assertTrue(StatusPrivacyPolicy.canPublishCentralStatus(adminVerifiedFaculty))
        assertFalse(StatusPrivacyPolicy.canPublishCentralStatus(pendingFaculty))
        assertFalse(StatusPrivacyPolicy.canPublishCentralStatus(suspendedFaculty))
        assertEquals(
            StatusAudience.CONNECTIONS_AND_BRANCH,
            StatusPrivacyPolicy.sanitizeAudienceForAccount(StatusAudience.CENTRAL, pendingFaculty)
        )
    }
}

package com.example

import com.example.data.CampusGroup
import com.example.ui.components.GroupImageCropMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupAvatarCropSpecsTest {

    @Test
    fun computeSourceCropRect_centerSquareCropOnLandscapeImage_fillsShortEdgeAndCenters() {
        val rect = GroupImageCropMath.computeSourceCropRect(
            bitmapWidth = 1600,
            bitmapHeight = 800,
            viewportSizePx = 1000f,
            zoom = 1f,
            offsetX = 0f,
            offsetY = 0f
        )

        assertEquals(800, rect.width)
        assertEquals(800, rect.height)
        assertEquals(400, rect.left)
        assertEquals(0, rect.top)
    }

    @Test
    fun computeSourceCropRect_zoomAndClampedPan_staysStrictlyWithinBitmapBounds() {
        val (clampedX, clampedY) = GroupImageCropMath.clampOffset(
            offsetX = 5000f,
            offsetY = -5000f,
            bitmapWidth = 1200,
            bitmapHeight = 900,
            viewportSizePx = 1000f,
            zoom = 2f
        )
        assertTrue(clampedX > 0f)
        assertTrue(clampedY < 0f)

        val rect = GroupImageCropMath.computeSourceCropRect(
            bitmapWidth = 1200,
            bitmapHeight = 900,
            viewportSizePx = 1000f,
            zoom = 2f,
            offsetX = 5000f,
            offsetY = -5000f
        )

        assertEquals(450, rect.width)
        assertEquals(450, rect.height)
        assertEquals(0, rect.left)
        assertEquals(450, rect.top)
        assertTrue(rect.left + rect.width <= 1200)
        assertTrue(rect.top + rect.height <= 900)
    }

    @Test
    fun campusGroupAdminAndEditPermissions_respectCreatorAdminsAndMemberToggle() {
        val lockedGroup = CampusGroup(
            id = "grp_1",
            creatorUid = "creator_1",
            adminUids = listOf("creator_1", "admin_2"),
            memberUids = listOf("creator_1", "admin_2", "member_3"),
            allowMembersEditInfo = false
        )

        assertTrue(lockedGroup.isGroupAdmin("creator_1"))
        assertTrue(lockedGroup.isGroupAdmin("admin_2"))
        assertFalse(lockedGroup.isGroupAdmin("member_3"))
        assertTrue(lockedGroup.canEditGroupInfo("creator_1"))
        assertTrue(lockedGroup.canEditGroupInfo("admin_2"))
        assertFalse(lockedGroup.canEditGroupInfo("member_3"))
        assertFalse(lockedGroup.canEditGroupInfo("outsider_4"))

        val openEditGroup = lockedGroup.copy(allowMembersEditInfo = true)
        assertTrue(openEditGroup.canEditGroupInfo("member_3"))
        assertFalse(openEditGroup.canEditGroupInfo("outsider_4"))
        assertFalse(openEditGroup.isGroupAdmin("member_3"))
    }
}

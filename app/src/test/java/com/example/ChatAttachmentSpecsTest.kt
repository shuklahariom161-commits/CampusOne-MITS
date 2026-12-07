package com.example

import com.example.data.ChatAttachmentSpecs
import com.example.data.ChatFileCategory
import com.example.data.ChatMessage
import com.example.data.GroupMessage
import com.example.data.MessageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatAttachmentSpecsTest {

    @Test
    fun supportedImageAndDocumentExtensions_areAcceptedAndCategorizedCorrectly() {
        val images = listOf("photo.jpg", "avatar.JPEG", "diagram.png", "poster.webp")
        images.forEach { name ->
            assertTrue("Expected image $name to be supported", ChatAttachmentSpecs.isSupportedFile(name, null))
            assertEquals(ChatFileCategory.IMAGE, ChatAttachmentSpecs.categorize(name, null))
        }

        val docExpectations = mapOf(
            "syllabus.pdf" to ChatFileCategory.PDF,
            "notes.doc" to ChatFileCategory.WORD,
            "report.docx" to ChatFileCategory.WORD,
            "marks.xls" to ChatFileCategory.EXCEL,
            "attendance.xlsx" to ChatFileCategory.EXCEL,
            "deck.ppt" to ChatFileCategory.POWERPOINT,
            "slides.pptx" to ChatFileCategory.POWERPOINT,
            "readme.txt" to ChatFileCategory.TEXT,
            "roster.csv" to ChatFileCategory.CSV,
            "project.zip" to ChatFileCategory.ZIP
        )

        docExpectations.forEach { (name, expectedCategory) ->
            assertTrue("Expected doc $name to be supported", ChatAttachmentSpecs.isSupportedFile(name, null))
            assertEquals(expectedCategory, ChatAttachmentSpecs.categorize(name, null))
        }

        assertFalse(ChatAttachmentSpecs.isSupportedFile("malware.apk", "application/vnd.android.package-archive"))
        assertFalse(ChatAttachmentSpecs.isSupportedFile("script.exe", "application/octet-stream"))
    }

    @Test
    fun imageSentWithLegacyDocumentType_resolvesAsImagePayload() {
        val legacyGroupPhoto = GroupMessage(
            id = "gmsg_photo_1",
            groupId = "grp_mac",
            senderUid = "u1",
            senderUsername = "rakesh",
            messageType = MessageType.DOCUMENT.name,
            attachmentName = "6471_0fa181665ef118e0.jpg",
            fileUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/photo.jpg",
            storagePath = "group_files/grp_mac/gmsg_photo_1/6471_0fa181665ef118e0.jpg",
            fileSizeBytes = 148_500L
        )

        val payload = legacyGroupPhoto.toAttachmentPayload()
        assertEquals(MessageType.IMAGE, payload.messageType)
        assertEquals("image/jpeg", payload.mimeType)
        assertEquals(ChatFileCategory.IMAGE, payload.category)
        assertTrue(payload.hasDownloadableSource)
    }

    @Test
    fun chatMessageAndGroupMessage_preserveStorageAndLegacySources() {
        val pdfMsg = ChatMessage(
            id = "msg_pdf_1",
            conversationId = "dm_a_b",
            senderUid = "a",
            senderUsername = "alice",
            messageType = MessageType.DOCUMENT.name,
            attachmentName = "Operating_Systems_Unit3.pdf",
            attachmentMime = "application/pdf",
            storagePath = "chat_files/dm_a_b/msg_pdf_1/Operating_Systems_Unit3.pdf",
            fileUrl = "https://firebasestorage.googleapis.com/v0/b/demo/o/os.pdf",
            fileSizeBytes = 2_450_000L
        )

        val payload = pdfMsg.toAttachmentPayload()
        assertEquals(MessageType.DOCUMENT, payload.messageType)
        assertEquals(ChatFileCategory.PDF, payload.category)
        assertEquals(2_450_000L, payload.sizeBytes)
        assertTrue(payload.hasDownloadableSource)

        val emptyLegacyMsg = ChatMessage(
            id = "msg_legacy_meta_only",
            messageType = MessageType.DOCUMENT.name,
            attachmentName = "old_assignment.pdf"
        )
        assertFalse(emptyLegacyMsg.toAttachmentPayload().hasDownloadableSource)
    }

    @Test
    fun formatSize_formatsBytesKbAndMbCleanly() {
        assertEquals("", ChatAttachmentSpecs.formatSize(0L))
        assertEquals("512 B", ChatAttachmentSpecs.formatSize(512L))
        assertEquals("200.0 KB", ChatAttachmentSpecs.formatSize(204_800L))
        assertEquals("2.50 MB", ChatAttachmentSpecs.formatSize(2_621_440L))
    }
}

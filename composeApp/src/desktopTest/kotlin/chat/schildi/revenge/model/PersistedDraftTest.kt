package chat.schildi.revenge.model

import io.element.android.libraries.matrix.api.media.AudioInfo
import io.element.android.libraries.matrix.api.media.MediaSource
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.io.path.createTempFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds

class PersistedDraftTest {
    private val info = AudioInfo(2.seconds, 42L, "audio/ogg")
    private val draft = PersistedDraft(
        sessionId = "@me:example.org",
        roomId = "!room:example.org",
        threadId = "\$thread",
        type = DraftType.ATTACHMENT,
        text = "unfinished",
        replyToEventId = "\$reply",
    )

    private suspend fun roundTrip(attachment: Attachment): DraftStateWrapper {
        val record = draft.copy(attachments = listOf(attachment.toPersistedAttachment()))
        val decoded = Json.decodeFromString<PersistedDraft>(Json.encodeToString(record))
        assertEquals(record.key(), decoded.key())
        return checkNotNull(decoded.restore())
    }

    @Test
    fun voiceDraftKeepsTrimWaveformAndUnsentText() = runBlocking {
        val file = createTempFile(suffix = ".ogg").toFile()
        try {
            val voice = Attachment.Voice(file, info, listOf(0.1f, 0.5f), VoiceTrim(100, 1300))
            val saved = roundTrip(voice)
            assertEquals(voice, saved.auxState.attachment)
            assertEquals(draft.replyToEventId, saved.auxState.inReplyTo?.eventId?.value)
            assertEquals(draft.text, saved.textFieldState.content.text)
            val key = draft.key()
            DraftRepo.replace(key, saved)
            check(DraftRepo.tryBeginSend(key))
            DraftRepo.finishSend(key, sent = false, preserveText = true)
            assertEquals(voice, DraftRepo.lookupDraft(key)?.auxState?.attachment)
            check(DraftRepo.tryBeginSend(key))
            DraftRepo.finishSend(key, sent = true, preserveText = true)
            assertNull(DraftRepo.lookupDraft(key)?.auxState?.attachment)
            assertEquals(draft.text, DraftRepo.lookupDraft(key)?.textFieldState?.content?.text)
            check(file.exists())
            check(DraftRepo.tryBeginSend(key))
            DraftRepo.finishSend(key, sent = true, preserveText = false)
            assertNull(DraftRepo.lookupDraft(key))
        } finally {
            file.delete()
        }
    }

    @Test
    fun missingRecordingKeepsTextOnly() = runBlocking {
        val file = createTempFile().toFile()
        file.delete()
        val saved = roundTrip(Attachment.Voice(file, info, emptyList()))
        assertEquals(DraftType.TEXT, saved.auxState.type)
        assertNull(saved.auxState.attachment)
        assertEquals(draft.text, saved.textFieldState.content.text)
    }

    @Test
    fun forwardedAttachmentKeepsRemoteSource() = runBlocking {
        val remote = DraftAttachmentSource.Remote(MediaSource("mxc://example.org/audio"), "clip.ogg")
        val attachment = Attachment.Audio(remote, info)
        assertEquals(attachment, roundTrip(attachment).auxState.attachment)
    }
}

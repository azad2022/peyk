package com.example

import android.content.Context
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.ChatType
import com.example.data.local.GroupMemberEntity
import com.example.data.local.MemberRole
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerChatEntity
import com.example.data.local.PeykDatabase
import com.example.data.local.PollData
import com.example.data.local.PollOption
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatRepositoryRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: PeykDatabase
    private lateinit var repo: ChatRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, PeykDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = ChatRepository(
            context = context,
            chatDao = db.chatDao(),
            groupMemberDao = db.groupMemberDao(),
            messageDao = db.messageDao(),
            callLogDao = db.callLogDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
        repo.getMediaDir().deleteRecursively()
    }

    @Test
    fun `ensureSavedMessagesExists creates saved chat once with welcome pinned message`() = runTest {
        repo.ensureSavedMessagesExists()
        repo.ensureSavedMessagesExists()

        val saved = repo.getChat(PeykDatabase.SAVED_MESSAGES_ID)
        assertNotNull(saved)
        assertEquals(ChatType.SAVED_MESSAGES, saved?.chatType)
        assertTrue(saved?.isPinned == true)
    }

    @Test
    fun `ensurePeerChat stores unique cache-busting avatar files safely`() = runTest {
        val sampleBytes = byteArrayOf(1, 2, 3, 4, 5, 6)
        val b64 = Base64.encodeToString(sampleBytes, Base64.NO_WRAP)

        val first = repo.ensurePeerChat("../bad:peer", "سهراب", "aa:bb", b64)
        Thread.sleep(5)
        val second = repo.ensurePeerChat("../bad:peer", "سهراب جدید", "aa:bb", b64)

        val firstPath = requireNotNull(first.avatarPath)
        val secondPath = requireNotNull(second.avatarPath)
        assertNotEquals(firstPath, secondPath)
        val mediaCanon = repo.getMediaDir().canonicalPath
        assertTrue(File(secondPath).canonicalPath.startsWith(mediaCanon + File.separator))
        assertFalse(File(firstPath).exists())
        assertTrue(File(secondPath).exists())
    }

    @Test
    fun `group and channel creation enforces roles, invite link, and posting permissions`() = runTest {
        val peer1 = repo.ensurePeerChat("peer_a", "امیر")
        val channel = repo.createGroupOrChannel(
            chatType = ChatType.CHANNEL,
            title = "Channel News",
            description = "اخبار محلی",
            isPublic = true,
            signMessages = true,
            slowModeSec = 30,
            onlyAdminsCanPost = false,
            ownerDisplayName = "مدیر کل",
            ownerAvatarPath = null,
            avatarUri = null,
            initialMembers = listOf(peer1)
        )

        assertEquals(ChatType.CHANNEL, channel.chatType)
        assertTrue(channel.onlyAdminsCanPost)
        assertEquals(0, channel.slowModeSec) // channels disable slow mode
        assertEquals("peyk.offline/channel_news", channel.inviteLink)
        assertEquals(2, channel.memberCount)
        assertTrue(repo.canLocalUserPostInChat(channel.peerId))
        assertTrue(repo.canRemoteSenderPostInRoom(channel.peerId, "me"))
        assertFalse(repo.canRemoteSenderPostInRoom(channel.peerId, "peer_a"))
        assertFalse(repo.isRemoteMemberAdminOrOwner(channel.peerId, "peer_a"))

        // Promote peer_a to admin and verify permission update
        repo.updateMemberRole(channel.peerId, "peer_a", MemberRole.ADMIN)
        assertTrue(repo.isRemoteMemberAdminOrOwner(channel.peerId, "peer_a"))
        assertTrue(repo.canRemoteSenderPostInRoom(channel.peerId, "peer_a"))

        // Mute peer_a -> posting blocked even if admin
        repo.setMemberMuted(channel.peerId, "peer_a", true)
        assertFalse(repo.canRemoteSenderPostInRoom(channel.peerId, "peer_a"))
    }

    @Test
    fun `remote group respects onlyAdminsCanPost and local member role`() = runTest {
        repo.upsertRemoteGroupOrChannel(
            chatId = "grp_remote",
            chatType = ChatType.GROUP,
            title = "گروه تیم",
            description = "",
            inviteLink = "peyk.offline/team",
            ownerId = "peer_owner",
            isPublic = false,
            slowModeSec = 10,
            onlyAdminsCanPost = true,
            signMessages = false,
            myRole = MemberRole.MEMBER,
            avatarBase64 = null,
            members = listOf(
                GroupMemberEntity("grp_remote", "peer_owner", "مالک", role = MemberRole.OWNER),
                GroupMemberEntity("grp_remote", "me", "من", role = MemberRole.MEMBER)
            )
        )

        assertFalse(repo.canLocalUserPostInChat("grp_remote"))
        assertTrue(repo.canRemoteSenderPostInRoom("grp_remote", "peer_owner"))

        repo.updateMemberRole("grp_remote", "me", MemberRole.ADMIN)
        assertTrue(repo.canLocalUserPostInChat("grp_remote"))
    }

    @Test
    fun `poll single-choice and multi-choice voting plus remote vote deltas work accurately`() = runTest {
        val chat = PeerChatEntity(peerId = "grp_poll", displayName = "گروه نظرسنجی", chatType = ChatType.GROUP)
        db.chatDao().upsertChat(chat)

        val singlePoll = PollData(
            question = "کدام زمان؟",
            options = listOf(PollOption("صبح", 0), PollOption("عصر", 0)),
            allowMultiple = false
        )
        val msgId = "poll_1"
        repo.saveMessage(
            MessageEntity(
                id = msgId,
                chatId = "grp_poll",
                senderId = "me",
                senderName = "من",
                type = MessageType.POLL,
                content = singlePoll.question,
                pollJson = repo.encodePoll(singlePoll),
                status = MessageStatus.SENT
            )
        )

        val afterVote0 = repo.votePoll(msgId, 0)!!
        assertEquals(listOf(0), afterVote0.mySelectedIndices)
        assertEquals(1, afterVote0.options[0].votes)
        assertEquals(0, afterVote0.options[1].votes)

        // Switching choice decrements option 0 and increments option 1
        val afterSwitch1 = repo.votePoll(msgId, 1)!!
        assertEquals(listOf(1), afterSwitch1.mySelectedIndices)
        assertEquals(0, afterSwitch1.options[0].votes)
        assertEquals(1, afterSwitch1.options[1].votes)

        // Remote vote delta updates count without losing local selection
        repo.applyRemotePollVote(msgId, 0, +2)
        repo.applyRemotePollVote(msgId, 1, -5) // floors at 0
        val afterRemote = repo.decodePoll(db.messageDao().getMessageById(msgId)?.pollJson)!!
        assertEquals(2, afterRemote.options[0].votes)
        assertEquals(0, afterRemote.options[1].votes)
        assertEquals(listOf(1), afterRemote.mySelectedIndices)
    }

    @Test
    fun `channel view deduplication, reactions, pinning, editing, and deletion work correctly`() = runTest {
        val ch = repo.createGroupOrChannel(
            chatType = ChatType.CHANNEL,
            title = "کانال تست",
            description = "",
            isPublic = true,
            signMessages = false,
            slowModeSec = 0,
            onlyAdminsCanPost = true,
            ownerDisplayName = "من",
            ownerAvatarPath = null,
            avatarUri = null,
            initialMembers = emptyList()
        )
        val m1 = MessageEntity(
            id = "m1",
            chatId = ch.peerId,
            senderId = "me",
            senderName = "من",
            type = MessageType.TEXT,
            content = "پست اول",
            viewCount = 1
        )
        val m2 = MessageEntity(
            id = "m2",
            chatId = ch.peerId,
            senderId = "me",
            senderName = "من",
            type = MessageType.TEXT,
            content = "پست دوم",
            viewCount = 1
        )
        repo.saveMessage(m1)
        repo.saveMessage(m2)

        assertTrue(repo.markChannelMessageViewedIfNeeded("m1"))
        assertFalse(repo.markChannelMessageViewedIfNeeded("m1"))
        assertEquals(2, db.messageDao().getMessageById("m1")?.viewCount)

        repo.toggleReaction("m1", "❤️")
        assertEquals("❤️", db.messageDao().getMessageById("m1")?.myReaction)
        assertEquals("❤️:1", db.messageDao().getMessageById("m1")?.reactionsCsv)
        repo.toggleReaction("m1", "🔥")
        assertEquals("🔥", db.messageDao().getMessageById("m1")?.myReaction)
        assertEquals("🔥:1", db.messageDao().getMessageById("m1")?.reactionsCsv)

        repo.setMessagePinned(ch.peerId, "m1", true)
        assertTrue(db.messageDao().getMessageById("m1")?.isPinned == true)
        repo.setMessagePinned(ch.peerId, "m2", true)
        assertFalse(db.messageDao().getMessageById("m1")?.isPinned == true)
        assertTrue(db.messageDao().getMessageById("m2")?.isPinned == true)

        repo.editMessage("m2", "پست دوم ویرایش‌شده")
        val edited = db.messageDao().getMessageById("m2")!!
        assertEquals("پست دوم ویرایش‌شده", edited.content)
        assertTrue(edited.isEdited)

        repo.deleteMessage("m2")
        assertNull(db.messageDao().getMessageById("m2"))
    }

    @Test
    fun `FileProvider resolves URIs for camera cache and media directory without IllegalArgumentException`() {
        // AndroidX FileProvider caches PathStrategy statically per authority, while Robolectric
        // allocates a fresh temp dataDir per test method. Clear sCache so test order cannot cause
        // stale root mismatches.
        val cacheField = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }
        val cache = cacheField.get(null) as? MutableMap<*, *>
        synchronized(cache ?: Any()) { cache?.clear() }

        val camFile = File(repo.getCameraCacheDir(), "cam_test.jpg").apply { writeText("img") }
        val mediaFile = File(repo.getMediaDir(), "app_test.apk").apply { writeText("apk") }
        val authority = "${context.packageName}.fileprovider"

        val camUri = FileProvider.getUriForFile(context, authority, camFile)
        val mediaUri = FileProvider.getUriForFile(context, authority, mediaFile)

        assertNotNull(camUri)
        assertNotNull(mediaUri)
        assertTrue(camUri.toString().contains("camera_cache"))
        assertTrue(mediaUri.toString().contains("shared_media"))
    }
}

package app.customgram.core

import androidx.compose.runtime.Immutable

sealed interface Auth {
    data object Loading : Auth
    data object Phone : Auth
    data class Code(val phone: String, val viaApp: Boolean, val length: Int) : Auth
    data class Password(val hint: String) : Auth
    data object Email : Auth
    data class EmailCode(val pattern: String) : Auth
    data class Other(val text: String) : Auth
    data object Ready : Auth
}

enum class Conn(val raw: String) { Waiting("Нет сети"), Proxy("Подключение к прокси…"), Connecting("Подключение…"), Updating("Обновление…"), Ready(""); val label get() = app.customgram.ui.tr(raw) }

enum class Kind { Person, Group, Channel, Saved, Bot }

@Immutable data class FolderUi(val id: Int, val title: String)

/** A remote picture: [path] is set once it is on disk. */
@Immutable data class Pic(val fileId: Int, val path: String?, val mini: ByteArray? = null, val w: Int = 0, val h: Int = 0) {
    override fun equals(other: Any?) = other is Pic && other.fileId == fileId && other.path == path && other.w == w && other.h == h
    override fun hashCode() = fileId * 31 + (path?.hashCode() ?: 0)
}

@Immutable data class ChatUi(
    val id: Long, val title: String, val preview: String, val time: String, val unread: Int = 0,
    val muted: Boolean = false, val pinned: Boolean = false, val kind: Kind = Kind.Person, val pic: Pic? = null,
    val online: Boolean = false, val typing: Boolean = false, val outRead: Boolean? = null, val markedUnread: Boolean = false,
    val forum: Boolean = false, val draft: Boolean = false, val mentions: Int = 0,
    /** Custom emoji shown after the name; [mark] is 1 for Premium, 2 for a verified chat; [ring] is 1 for seen stories, 2 for new ones. */
    val badge: Long = 0, val mark: Int = 0, val ring: Int = 0,
)

enum class Sent { None, Sending, Sent, Read, Failed }

@Immutable sealed interface Body {
    data object None : Body
    data class Photo(val pic: Pic) : Body
    data class Video(val fileId: Int, val path: String?, val size: Long, val duration: Int, val thumb: Pic?, val w: Int, val h: Int, val name: String, val mime: String, val gif: Boolean = false, val note: Boolean = false, val said: Said? = null, val viewed: Boolean = true) : Body
    data class Voice(val fileId: Int, val path: String?, val duration: Int, val wave: List<Float>, val listened: Boolean, val said: Said? = null, val size: Long = 0) : Body
    data class Audio(val song: Song) : Body
    /** [anim] is "tgs" for vector stickers, "webm" for video ones. */
    data class Sticker(val pic: Pic?, val emoji: String, val fileId: Int = 0, val anim: String? = null, val w: Int = 512, val h: Int = 512) : Body
    data class Doc(val fileId: Int, val path: String?, val size: Long, val name: String, val mime: String) : Body
    data class Service(val text: String) : Body
}

/** Recognised speech: 0 in progress, 1 ready, 2 failed. */
@Immutable data class Said(val state: Int, val text: String)

enum class Track { Voice, Note, Music }
/** Anything the player can play. Key is unique inside a queue. */
@Immutable data class Song(val key: Long, val fileId: Int, val path: String?, val size: Long, val track: Track, val title: String, val artist: String, val seconds: Int, val cover: Pic? = null, val chatId: Long = 0, val msgId: Long = 0, val fresh: Boolean = false, val mime: String = "")

/** Kinds: b i u s code spoiler a tag, and e for a custom emoji with its id in [url]. */
@Immutable data class Span(val start: Int, val end: Int, val kind: String, val url: String? = null)

@Immutable data class MsgUi(
    val id: Long, val chatId: Long, val out: Boolean, val text: String, val time: String, val date: Int,
    val sent: Sent = Sent.None, val body: Body = Body.None, val spans: List<Span> = emptyList(),
    val sender: String? = null, val replyTo: Long = 0, val replyName: String? = null, val replyText: String? = null,
    val forwarded: String? = null, val edited: Boolean = false, val reactions: List<Triple<String, Int, Boolean>> = emptyList(),
    val views: Int = 0, val album: Long = 0, val senderPic: Pic? = null, val senderId: Long = 0, val pinned: Boolean = false,
    val senderBadge: Long = 0, val senderMark: Int = 0,
)

@Immutable data class SponsorUi(val id: Long, val title: String, val text: String, val button: String, val url: String, val info: String)

@Immutable data class OpenUi(
    val id: Long, val title: String, val status: String, val kind: Kind, val pic: Pic?, val msgs: List<MsgUi>,
    val canWrite: Boolean = true, val muted: Boolean = false, val loading: Boolean = false, val sponsor: SponsorUi? = null,
    val ready: Boolean = true, val topic: Int = 0, val hasNewer: Boolean = false, val unreadAfter: Long = 0, val unread: Int = 0, val pinned: MsgUi? = null, val canPin: Boolean = false, val badge: Long = 0, val mark: Int = 0, val ring: Int = 0,
)

@Immutable data class FileSt(val path: String?, val progress: Float, val active: Boolean)

@Immutable data class ContactUi(val userId: Long, val name: String, val status: String, val pic: Pic?, val online: Boolean, val badge: Long = 0, val mark: Int = 0)

@Immutable data class ProxyUi(val id: Int, val host: String, val port: Int, val type: String, val enabled: Boolean, val ping: String? = null)

@Immutable data class StickerUi(val fileId: Int, val path: String?, val anim: String?, val thumb: Pic?, val emoji: String, val w: Int, val h: Int, val id: Long = 0, val tint: Boolean = false)
@Immutable data class SetUi(val id: Long, val title: String, val cover: StickerUi?)
@Immutable data class GifUi(val fileId: Int, val path: String?, val thumb: Pic?, val w: Int, val h: Int, val duration: Int)
@Immutable data class TopicUi(val id: Int, val title: String, val preview: String, val time: String, val unread: Int, val pinned: Boolean, val color: Int)
@Immutable data class MemberUi(val id: Long, val name: String, val status: String, val pic: Pic?, val role: String?, val online: Boolean)
@Immutable data class ProfileUi(val chatId: Long, val userId: Long, val title: String, val status: String, val kind: Kind, val pic: Pic?, val big: Pic?, val phone: String, val username: String, val about: String, val link: String, val muted: Boolean, val blocked: Boolean, val canLeave: Boolean, val hasMembers: Boolean,
    val badge: Long = 0, val mark: Int = 0, val pattern: Long = 0, val colors: List<Int> = emptyList(), val gifts: Int = 0, val stories: Boolean = false, val born: String = "", val song: Song? = null, val ring: Int = 0, val mine: Boolean = false)
@Immutable data class SessionUi(val id: Long, val app: String, val device: String, val where: String, val seen: String, val current: Boolean)
@Immutable data class MeUi(val id: Long, val first: String, val last: String, val phone: String, val username: String, val bio: String, val pic: Pic?, val badge: Long = 0, val premium: Boolean = false)
@Immutable data class GiftUi(val id: String, val sticker: StickerUi?, val title: String, val sub: String, val stars: Long, val center: Int = 0, val edge: Int = 0, val ink: Int = 0, val symbol: StickerUi? = null, val rows: List<Pair<String, String>> = emptyList(), val text: String = "", val pinned: Boolean = false)
/** A person or channel in the story row. */
@Immutable data class RingUi(val chat: Long, val title: String, val pic: Pic?, val total: Int, val fresh: Int, val mine: Boolean = false)
@Immutable data class StoryUi(val chat: Long, val id: Int, val time: String, val photo: Pic?, val video: Body.Video?, val text: String, val views: Int, val likes: Int, val liked: Boolean, val mine: Boolean, val canReply: Boolean, val who: String, val pinned: Boolean, val canDelete: Boolean)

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

enum class Conn(val label: String) { Waiting("Нет сети"), Proxy("Подключение к прокси…"), Connecting("Подключение…"), Updating("Обновление…"), Ready("") }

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
)

enum class Sent { None, Sending, Sent, Read, Failed }

@Immutable sealed interface Body {
    data object None : Body
    data class Photo(val pic: Pic) : Body
    data class Video(val fileId: Int, val path: String?, val size: Long, val duration: Int, val thumb: Pic?, val w: Int, val h: Int, val name: String, val mime: String, val gif: Boolean = false, val note: Boolean = false) : Body
    data class Voice(val fileId: Int, val path: String?, val duration: Int, val wave: List<Float>, val listened: Boolean) : Body
    /** [anim] is "tgs" for vector stickers, "webm" for video ones. */
    data class Sticker(val pic: Pic?, val emoji: String, val fileId: Int = 0, val anim: String? = null, val w: Int = 512, val h: Int = 512) : Body
    data class Doc(val fileId: Int, val path: String?, val size: Long, val name: String, val mime: String) : Body
    data class Service(val text: String) : Body
}

@Immutable data class Span(val start: Int, val end: Int, val kind: String, val url: String? = null)

@Immutable data class MsgUi(
    val id: Long, val chatId: Long, val out: Boolean, val text: String, val time: String, val date: Int,
    val sent: Sent = Sent.None, val body: Body = Body.None, val spans: List<Span> = emptyList(),
    val sender: String? = null, val replyTo: Long = 0, val replyName: String? = null, val replyText: String? = null,
    val forwarded: String? = null, val edited: Boolean = false, val reactions: List<Triple<String, Int, Boolean>> = emptyList(),
    val views: Int = 0, val album: Long = 0, val senderPic: Pic? = null, val senderId: Long = 0, val pinned: Boolean = false,
)

@Immutable data class SponsorUi(val id: Long, val title: String, val text: String, val button: String, val url: String, val info: String)

@Immutable data class OpenUi(
    val id: Long, val title: String, val status: String, val kind: Kind, val pic: Pic?, val msgs: List<MsgUi>,
    val canWrite: Boolean = true, val muted: Boolean = false, val loading: Boolean = false, val sponsor: SponsorUi? = null,
    val ready: Boolean = true, val topic: Int = 0, val hasNewer: Boolean = false, val unreadAfter: Long = 0, val unread: Int = 0, val pinned: MsgUi? = null, val canPin: Boolean = false,
)

@Immutable data class FileSt(val path: String?, val progress: Float, val active: Boolean)

@Immutable data class ContactUi(val userId: Long, val name: String, val status: String, val pic: Pic?, val online: Boolean)

@Immutable data class ProxyUi(val id: Int, val host: String, val port: Int, val type: String, val enabled: Boolean, val ping: String? = null)

@Immutable data class StickerUi(val fileId: Int, val path: String?, val anim: String?, val thumb: Pic?, val emoji: String, val w: Int, val h: Int)
@Immutable data class SetUi(val id: Long, val title: String, val cover: StickerUi?)
@Immutable data class GifUi(val fileId: Int, val path: String?, val thumb: Pic?, val w: Int, val h: Int, val duration: Int)
@Immutable data class TopicUi(val id: Int, val title: String, val preview: String, val time: String, val unread: Int, val pinned: Boolean, val color: Int)
@Immutable data class MemberUi(val id: Long, val name: String, val status: String, val pic: Pic?, val role: String?, val online: Boolean)
@Immutable data class ProfileUi(val chatId: Long, val userId: Long, val title: String, val status: String, val kind: Kind, val pic: Pic?, val big: Pic?, val phone: String, val username: String, val about: String, val link: String, val muted: Boolean, val blocked: Boolean, val canLeave: Boolean, val hasMembers: Boolean)
@Immutable data class SessionUi(val id: Long, val app: String, val device: String, val where: String, val seen: String, val current: Boolean)
@Immutable data class MeUi(val id: Long, val first: String, val last: String, val phone: String, val username: String, val bio: String, val pic: Pic?)

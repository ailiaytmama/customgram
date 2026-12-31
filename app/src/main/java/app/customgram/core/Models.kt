package app.customgram.core

import androidx.compose.runtime.Immutable

sealed interface Auth {
    data object Loading : Auth
    data object NeedKeys : Auth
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
)

enum class Sent { None, Sending, Sent, Read, Failed }

@Immutable sealed interface Body {
    data object None : Body
    data class Photo(val pic: Pic) : Body
    data class Video(val fileId: Int, val path: String?, val size: Long, val duration: Int, val thumb: Pic?, val w: Int, val h: Int, val name: String, val mime: String) : Body
    data class Voice(val fileId: Int, val path: String?, val duration: Int, val wave: List<Float>, val listened: Boolean) : Body
    data class Sticker(val pic: Pic?, val emoji: String) : Body
    data class Doc(val fileId: Int, val path: String?, val size: Long, val name: String, val mime: String) : Body
    data class Service(val text: String) : Body
}

@Immutable data class Span(val start: Int, val end: Int, val kind: String, val url: String? = null)

@Immutable data class MsgUi(
    val id: Long, val chatId: Long, val out: Boolean, val text: String, val time: String, val date: Int,
    val sent: Sent = Sent.None, val body: Body = Body.None, val spans: List<Span> = emptyList(),
    val sender: String? = null, val replyTo: Long = 0, val replyName: String? = null, val replyText: String? = null,
    val forwarded: String? = null, val edited: Boolean = false, val reactions: List<Triple<String, Int, Boolean>> = emptyList(),
    val views: Int = 0,
)

@Immutable data class SponsorUi(val id: Long, val title: String, val text: String, val button: String, val url: String, val info: String)

@Immutable data class OpenUi(
    val id: Long, val title: String, val status: String, val kind: Kind, val pic: Pic?, val msgs: List<MsgUi>,
    val canWrite: Boolean = true, val muted: Boolean = false, val loading: Boolean = false, val sponsor: SponsorUi? = null,
)

@Immutable data class FileSt(val path: String?, val progress: Float, val active: Boolean)

@Immutable data class ContactUi(val userId: Long, val name: String, val status: String, val pic: Pic?, val online: Boolean)

@Immutable data class ProxyUi(val id: Int, val host: String, val port: Int, val type: String, val enabled: Boolean, val ping: String? = null)

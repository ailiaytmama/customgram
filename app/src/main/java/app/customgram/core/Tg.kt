package app.customgram.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import app.customgram.App
import app.customgram.BuildConfig
import app.customgram.Notify
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.TreeMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

class TdError(val code: Int, override val message: String) : Exception(message)

/** The only place that talks to TDLib. The UI reads the flows and calls the functions; it never sees TdApi types. */
object Tg {
    val auth = MutableStateFlow<Auth>(Auth.Loading)
    val conn = MutableStateFlow(Conn.Connecting)
    val folders = MutableStateFlow(listOf(FolderUi(0, "Все")))
    val folder = MutableStateFlow(0)
    /** Chats by folder id: 0 is the main list, -1 the archive. */
    val lists = MutableStateFlow<Map<Int, List<ChatUi>>>(emptyMap())
    /** Message the open conversation should scroll to and highlight. */
    val focus = MutableStateFlow(0L)
    val open = MutableStateFlow<OpenUi?>(null)
    val contacts = MutableStateFlow<List<ContactUi>>(emptyList())
    val proxies = MutableStateFlow<List<ProxyUi>>(emptyList())
    val me = MutableStateFlow("")
    /** Bumped for every fresh incoming message: the stone flashes on it. */
    val pulse = MutableStateFlow(0)
    val toast = MutableStateFlow<String?>(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var ctx: Context
    private lateinit var vault: Vault
    @Volatile private var client: Client? = null

    private val lock = Any()
    private val chatMap = HashMap<Long, TdApi.Chat>()
    private val users = HashMap<Long, TdApi.User>()
    private val supers = HashMap<Long, TdApi.Supergroup>()
    private val basics = HashMap<Long, TdApi.BasicGroup>()
    private val typing = HashMap<Long, Pair<String, Long>>()
    private val scopes = HashMap<String, Int>()
    private val replies = HashMap<Pair<Long, Long>, TdApi.Message?>()
    private val files = ConcurrentHashMap<Int, MutableStateFlow<FileSt>>()
    private var myId = 0L
    @Volatile private var room: Room? = null
    @Volatile var foreground = false; private set

    /** One open conversation: a continuous window of messages. [newer] is true while the window does not reach the latest message. */
    private class Room(val id: Long, val topic: Int = 0) {
        val msgs = TreeMap<Long, TdApi.Message>()
        var ready = false; var newer = false; var unreadAfter = 0L; var unread = 0; var pinned: TdApi.Message? = null
        var end = false; var loading = false; var sponsor: SponsorUi? = null; val viewed = HashSet<Long>()
    }

    private val dirtyChats = Channel<Unit>(Channel.CONFLATED)
    private val dirtyRoom = Channel<Unit>(Channel.CONFLATED)

    fun start(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext; vault = Vault(ctx)
        scope.launch { for (x in dirtyChats) { runCatching { publishChats() }.onFailure { e -> if (e is CancellationException) throw e; Log.e("Tg", "publish", e) }; delay(90) } }
        scope.launch { for (x in dirtyRoom) { runCatching { publishRoom() }.onFailure { e -> if (e is CancellationException) throw e; Log.e("Tg", "publish", e) }; delay(24) } }
        create(); watchNetwork()
    }

    private fun create() {
        runCatching { Client.execute(TdApi.SetLogVerbosityLevel(1)) }
        client = Client.create({ runCatching { onUpdate(it) }.onFailure { e -> Log.e("Tg", "update", e) } }, null, null)
    }

    // ------------------------------------------------------------ requests

    @Suppress("UNCHECKED_CAST")
    suspend fun <T : TdApi.Object> ask(f: TdApi.Function<T>): T {
        val c = client ?: throw TdError(0, "Клиент не запущен")
        val r = suspendCancellableCoroutine<TdApi.Object> { k -> c.send(f) { if (k.isActive) k.resume(it) } }
        if (r is TdApi.Error) throw TdError(r.code, r.message)
        return r as T
    }

    private fun <T : TdApi.Object> fire(f: TdApi.Function<T>, quiet: Boolean = true, then: (suspend (T) -> Unit)? = null) = scope.launch {
        try { val r = ask(f); then?.invoke(r) } catch (e: TdError) { Log.w("Tg", "${f.javaClass.simpleName}: ${e.code} ${e.message}"); if (!quiet) toast.value = human(e) }
    }

    fun human(e: Throwable): String {
        val m = e.message.orEmpty()
        val wait = Regex("(?:retry after|FLOOD_WAIT_)\\s*(\\d+)", RegexOption.IGNORE_CASE).find(m)?.groupValues?.get(1)?.toIntOrNull()
        return when {
            wait != null -> "Слишком много попыток. Подожди " + if (wait > 90) "${wait / 60 + 1} мин." else "$wait сек."
            "API_ID_INVALID" in m || "api_id" in m.lowercase() -> "Telegram не принял ключи этой сборки. Обнови Customgram."
            "PHONE_NUMBER_INVALID" in m -> "Неверный номер. Введи его с кодом страны."
            "PHONE_NUMBER_BANNED" in m -> "Этот номер заблокирован в Telegram."
            "PHONE_CODE_INVALID" in m || "EMAIL_CODE_INVALID" in m || "CODE_INVALID" in m -> "Код не подошёл. Проверь цифры."
            "CODE_EXPIRED" in m -> "Код устарел. Запроси новый."
            "PASSWORD_HASH_INVALID" in m -> "Пароль не подошёл."
            "UPDATE_APP_TO_LOGIN" in m -> "Telegram требует более новую версию клиента для входа."
            "CHAT_WRITE_FORBIDDEN" in m || "not enough rights" in m.lowercase() -> "В этот чат нельзя писать."
            else -> m.ifBlank { "Не получилось. Попробуй ещё раз." }
        }
    }

    // ------------------------------------------------------------ sign-in

    /** Built into the app at compile time, see secrets.properties. Tests put their own pair here. */
    internal var keys: Pair<Int, String> = BuildConfig.API_ID to BuildConfig.API_HASH

    private fun sendParameters() {
        val (id, hash) = keys
        if (id == 0 || hash.isEmpty()) { auth.value = Auth.Other("Эта сборка собрана без ключей Telegram API и подключиться не может."); return }
        val key = vault.dbKey()
        scope.launch {
            try { ask(TdApi.SetTdlibParameters().apply {
                databaseDirectory = File(ctx.filesDir, "td").path; filesDirectory = File(ctx.filesDir, "td-files").path
                databaseEncryptionKey = key
                useFileDatabase = true; useChatInfoDatabase = true; useMessageDatabase = true; useSecretChats = false
                apiId = id; apiHash = hash; systemLanguageCode = "ru"
                deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}"; systemVersion = "Android ${Build.VERSION.RELEASE}"; applicationVersion = App.VERSION
            }) } catch (e: TdError) { auth.value = Auth.Other("Не удалось открыть базу: ${e.message}") }
        }
    }

    suspend fun phone(number: String) { ask(TdApi.SetAuthenticationPhoneNumber(number.filter { it.isDigit() || it == '+' }, null)) }
    suspend fun code(c: String) { ask(TdApi.CheckAuthenticationCode(c.trim())) }
    suspend fun password(p: String) { ask(TdApi.CheckAuthenticationPassword(p)) }
    suspend fun email(a: String) { ask(TdApi.SetAuthenticationEmailAddress(a.trim())) }
    suspend fun emailCode(c: String) { ask(TdApi.CheckAuthenticationEmailCode(TdApi.EmailAddressAuthenticationCode(c.trim()))) }
    suspend fun resendCode() { ask(TdApi.ResendAuthenticationCode(TdApi.ResendCodeReasonUserRequest())) }
    fun logOut() { fire(TdApi.LogOut(), quiet = false) }

    private fun onAuth(s: TdApi.AuthorizationState) {
        when (s) {
            is TdApi.AuthorizationStateWaitTdlibParameters -> sendParameters()
            is TdApi.AuthorizationStateWaitPhoneNumber -> { auth.value = Auth.Phone; loadProxies() }
            is TdApi.AuthorizationStateWaitCode -> auth.value = Auth.Code(s.codeInfo.phoneNumber, s.codeInfo.type is TdApi.AuthenticationCodeTypeTelegramMessage,
                (s.codeInfo.type as? TdApi.AuthenticationCodeTypeTelegramMessage)?.length ?: 5)
            is TdApi.AuthorizationStateWaitPassword -> auth.value = Auth.Password(s.passwordHint.orEmpty())
            is TdApi.AuthorizationStateWaitEmailAddress -> auth.value = Auth.Email
            is TdApi.AuthorizationStateWaitEmailCode -> auth.value = Auth.EmailCode(s.codeInfo?.emailAddressPattern.orEmpty())
            is TdApi.AuthorizationStateWaitRegistration -> auth.value = Auth.Other("На этот номер нет аккаунта Telegram. Зарегистрируйся в официальном приложении, затем войди здесь.")
            is TdApi.AuthorizationStateWaitPremiumPurchase -> auth.value = Auth.Other("Telegram просит оформить Premium, чтобы отправить код на этот номер. Войди сначала в официальном приложении.")
            is TdApi.AuthorizationStateWaitOtherDeviceConfirmation -> auth.value = Auth.Other("Подтверди вход на другом устройстве.")
            is TdApi.AuthorizationStateReady -> onReady()
            is TdApi.AuthorizationStateLoggingOut, is TdApi.AuthorizationStateClosing -> auth.value = Auth.Loading
            is TdApi.AuthorizationStateClosed -> {
                synchronized(lock) { chatMap.clear(); users.clear(); supers.clear(); basics.clear(); typing.clear(); replies.clear(); files.clear(); room = null; myId = 0 }
                lists.value = emptyMap(); open.value = null; folder.value = 0; folders.value = listOf(FolderUi(0, "Все")); contacts.value = emptyList()
                create()
            }
            else -> {}
        }
    }

    private fun onReady() {
        fire(TdApi.GetMe()) { u -> synchronized(lock) { myId = u.id; users[u.id] = u }; me.value = name(u); touch() }
        fire(TdApi.SetOption("online", TdApi.OptionValueBoolean(foreground)))
        loadMore(0); loadMore(-1); loadProxies(); auth.value = Auth.Ready
        App.syncService(ctx)
    }

    fun setForeground(on: Boolean) {
        foreground = on
        if (auth.value == Auth.Ready) fire(TdApi.SetOption("online", TdApi.OptionValueBoolean(on)))
        if (on) markVisible()
    }

    private fun watchNetwork() {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(n: Network, c: NetworkCapabilities) {
                val t: TdApi.NetworkType = if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) TdApi.NetworkTypeWiFi() else if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) TdApi.NetworkTypeMobile() else TdApi.NetworkTypeOther()
                val k = n.toString() + t.javaClass.simpleName
                if (k != last) { last = k; fire(TdApi.SetNetworkType(t)) }
            }
            override fun onLost(n: Network) { last = ""; fire(TdApi.SetNetworkType(TdApi.NetworkTypeNone())) }
            var last = ""
        }) }
    }

    // ------------------------------------------------------------ proxy

    fun loadProxies() = fire(TdApi.GetProxies()) { r ->
        val old = proxies.value.associate { it.id to it.ping }
        proxies.value = r.proxies.map { ProxyUi(it.id, it.proxy.server, it.proxy.port, when (it.proxy.type) { is TdApi.ProxyTypeMtproto -> "MTProto"; is TdApi.ProxyTypeSocks5 -> "SOCKS5"; else -> "HTTP" }, it.isEnabled, old[it.id]) }
        r.proxies.forEach { p -> scope.launch {
            val t = try { "${(ask(TdApi.PingProxy(p.proxy)).seconds * 1000).toInt()} мс" } catch (e: TdError) { "не отвечает" }
            proxies.value = proxies.value.map { if (it.id == p.id) it.copy(ping = t) else it }
        } }
    }

    suspend fun addProxyLink(link: String) {
        val t = try { ask(TdApi.GetInternalLinkType(link.trim())) } catch (e: TdError) { throw TdError(0, "Это не ссылка на прокси.") }
        val p = (t as? TdApi.InternalLinkTypeProxy)?.proxy ?: throw TdError(0, "Это не ссылка на прокси.")
        ask(TdApi.AddProxy(p, true, "")); loadProxies()
    }
    suspend fun addProxy(host: String, port: Int, mtproto: Boolean, secretOrUser: String, pass: String) {
        val type: TdApi.ProxyType = if (mtproto) TdApi.ProxyTypeMtproto(secretOrUser.trim()) else TdApi.ProxyTypeSocks5(secretOrUser, pass)
        ask(TdApi.AddProxy(TdApi.Proxy(host.trim(), port, type), true, "")); loadProxies()
    }
    fun useProxy(id: Int?) = fire(if (id == null) TdApi.DisableProxy() else TdApi.EnableProxy(id), quiet = false) { loadProxies() }
    fun removeProxy(id: Int) = fire(TdApi.RemoveProxy(id), quiet = false) { loadProxies() }

    // ------------------------------------------------------------ updates

    private fun touch() { dirtyChats.trySend(Unit); dirtyRoom.trySend(Unit) }

    private fun onUpdate(u: TdApi.Object) {
        when (u) {
            is TdApi.UpdateAuthorizationState -> onAuth(u.authorizationState)
            is TdApi.UpdateConnectionState -> conn.value = when (u.state) {
                is TdApi.ConnectionStateReady -> Conn.Ready; is TdApi.ConnectionStateUpdating -> Conn.Updating
                is TdApi.ConnectionStateConnectingToProxy -> Conn.Proxy; is TdApi.ConnectionStateWaitingForNetwork -> Conn.Waiting; else -> Conn.Connecting }
            is TdApi.UpdateUser -> { synchronized(lock) { users[u.user.id] = u.user }; touch() }
            is TdApi.UpdateUserStatus -> { synchronized(lock) { users[u.userId]?.status = u.status }; touch() }
            is TdApi.UpdateSupergroup -> { synchronized(lock) { supers[u.supergroup.id] = u.supergroup }; touch() }
            is TdApi.UpdateBasicGroup -> { synchronized(lock) { basics[u.basicGroup.id] = u.basicGroup }; touch() }
            is TdApi.UpdateNewChat -> { synchronized(lock) { chatMap[u.chat.id] = u.chat }; touch() }
            is TdApi.UpdateChatTitle -> chat(u.chatId) { title = u.title }
            is TdApi.UpdateChatPhoto -> chat(u.chatId) { photo = u.photo }
            is TdApi.UpdateChatPermissions -> chat(u.chatId) { permissions = u.permissions }
            is TdApi.UpdateChatLastMessage -> chat(u.chatId) { lastMessage = u.lastMessage; positions = u.positions }
            is TdApi.UpdateChatDraftMessage -> chat(u.chatId) { draftMessage = u.draftMessage; positions = u.positions }
            is TdApi.UpdateChatPosition -> chat(u.chatId) { positions = (positions.filter { key(it.list) != key(u.position.list) } + listOf(u.position).filter { it.order != 0L }).toTypedArray() }
            is TdApi.UpdateChatReadInbox -> chat(u.chatId) { lastReadInboxMessageId = u.lastReadInboxMessageId; unreadCount = u.unreadCount; if (u.unreadCount == 0) Notify.cancel(ctx, u.chatId) }
            is TdApi.UpdateChatReadOutbox -> chat(u.chatId) { lastReadOutboxMessageId = u.lastReadOutboxMessageId }
            is TdApi.UpdateChatNotificationSettings -> chat(u.chatId) { notificationSettings = u.notificationSettings }
            is TdApi.UpdateChatIsMarkedAsUnread -> chat(u.chatId) { isMarkedAsUnread = u.isMarkedAsUnread }
            is TdApi.UpdateScopeNotificationSettings -> { synchronized(lock) { scopes[u.scope.javaClass.simpleName] = u.notificationSettings.muteFor }; touch() }
            is TdApi.UpdateChatFolders -> {
                folders.value = listOf(FolderUi(0, "Все")) + u.chatFolders.map { FolderUi(it.id, it.name.text.text) }
                if (folders.value.none { it.id == folder.value }) selectFolder(0)
            }
            is TdApi.UpdateChatAction -> {
                val label = when (u.action) { is TdApi.ChatActionCancel -> null; is TdApi.ChatActionRecordingVoiceNote -> "записывает голосовое…"; is TdApi.ChatActionRecordingVideoNote -> "записывает кружок…"; is TdApi.ChatActionChoosingSticker -> "выбирает стикер…"; is TdApi.ChatActionUploadingVideo -> "отправляет видео…"; is TdApi.ChatActionUploadingDocument -> "отправляет файл…"; is TdApi.ChatActionUploadingPhoto -> "отправляет фото…"; else -> "печатает…" }
                synchronized(lock) { if (label == null) typing.remove(u.chatId) else typing[u.chatId] = label to System.currentTimeMillis() + 6000 }
                touch(); if (label != null) scope.launch { delay(6100); touch() }
            }
            is TdApi.UpdateFile -> fileFlow(u.file).value = st(u.file)
            is TdApi.UpdateNewMessage -> {
                val m = u.message
                room?.takeIf { it.id == m.chatId && (it.topic == 0 || topicOf(m) == it.topic) }?.let { r -> if (r.newer) { if (m.isOutgoing) toLatest() } else synchronized(lock) { r.msgs[m.id] = m }; dirtyRoom.trySend(Unit) }
                synchronized(lock) { typing.remove(m.chatId) }
                if (!m.isOutgoing) { if (synchronized(lock) { chatMap[m.chatId]?.let { !muted(it) } } == true) pulse.value++; notifyFor(m) }
            }
            is TdApi.UpdateMessageSendSucceeded -> swap(u.message, u.oldMessageId)
            is TdApi.UpdateMessageSendFailed -> { swap(u.message, u.oldMessageId); toast.value = human(TdError(u.error.code, u.error.message)) }
            is TdApi.UpdateMessageIsPinned -> { msg(u.chatId, u.messageId) { isPinned = u.isPinned }; room?.takeIf { it.id == u.chatId }?.let { loadPinned(it) } }
            is TdApi.UpdateChatUnreadMentionCount -> chat(u.chatId) { unreadMentionCount = u.unreadMentionCount }
            is TdApi.UpdateMessageMentionRead -> chat(u.chatId) { unreadMentionCount = u.unreadMentionCount }
            is TdApi.UpdateMessageContent -> msg(u.chatId, u.messageId) { content = u.newContent }
            is TdApi.UpdateMessageEdited -> msg(u.chatId, u.messageId) { editDate = u.editDate }
            is TdApi.UpdateMessageInteractionInfo -> msg(u.chatId, u.messageId) { interactionInfo = u.interactionInfo }
            is TdApi.UpdateDeleteMessages -> if (u.isPermanent) room?.takeIf { it.id == u.chatId }?.let { r -> synchronized(lock) { u.messageIds.forEach { r.msgs.remove(it) } }; dirtyRoom.trySend(Unit) }
        }
    }

    private inline fun chat(id: Long, f: TdApi.Chat.() -> Unit) { synchronized(lock) { chatMap[id]?.f() }; touch() }
    private inline fun msg(chat: Long, id: Long, f: TdApi.Message.() -> Unit) { room?.takeIf { it.id == chat }?.let { r -> synchronized(lock) { r.msgs[id]?.f() }; dirtyRoom.trySend(Unit) } }
    private fun topicOf(m: TdApi.Message) = (m.topicId as? TdApi.MessageTopicForum)?.forumTopicId ?: 0
    private fun swap(m: TdApi.Message, old: Long) { room?.takeIf { it.id == m.chatId }?.let { r -> synchronized(lock) { r.msgs.remove(old); r.msgs[m.id] = m }; dirtyRoom.trySend(Unit) } }

    // ------------------------------------------------------------ files

    private fun st(f: TdApi.File) = FileSt(f.local.path.takeIf { f.local.isDownloadingCompleted && it.isNotEmpty() },
        f.local.downloadedSize.toFloat() / maxOf(1L, f.size, f.expectedSize), f.local.isDownloadingActive)
    private fun fileFlow(f: TdApi.File) = files.getOrPut(f.id) { MutableStateFlow(st(f)) }
    fun file(id: Int, path: String?) = files.getOrPut(id) { MutableStateFlow(FileSt(path, if (path != null) 1f else 0f, false)) }
    fun download(id: Int, priority: Int = 8) { if (id != 0) fire(TdApi.DownloadFile(id, priority, 0, 0, false)) }
    internal fun pic(f: TdApi.File?, mini: TdApi.Minithumbnail? = null, w: Int = 0, h: Int = 0): Pic? = f?.let { fileFlow(it); Pic(it.id, st(it).path, mini?.data, w, h) }

    // ------------------------------------------------------------ chat list

    private fun key(l: TdApi.ChatList) = when (l) { is TdApi.ChatListMain -> 0; is TdApi.ChatListFolder -> l.chatFolderId; else -> -1 }
    private fun list(id: Int): TdApi.ChatList = when (id) { 0 -> TdApi.ChatListMain(); -1 -> TdApi.ChatListArchive(); else -> TdApi.ChatListFolder(id) }
    fun selectFolder(id: Int) { folder.value = id; if (lists.value[id].isNullOrEmpty()) loadMore(id) }
    fun loadMore(id: Int = folder.value) { fire(TdApi.LoadChats(list(id), 60)) }
    fun archive(id: Long, on: Boolean) = fire(TdApi.AddChatToList(id, if (on) TdApi.ChatListArchive() else TdApi.ChatListMain()), quiet = false)

    private fun kind(c: TdApi.Chat): Kind = when (val t = c.type) {
        is TdApi.ChatTypeSupergroup -> if (t.isChannel) Kind.Channel else Kind.Group
        is TdApi.ChatTypeBasicGroup -> Kind.Group
        is TdApi.ChatTypePrivate -> if (t.userId == myId) Kind.Saved else if (users[t.userId]?.type is TdApi.UserTypeBot) Kind.Bot else Kind.Person
        else -> Kind.Person }
    private fun title(c: TdApi.Chat) = if (kind(c) == Kind.Saved) "Избранное" else c.title.ifBlank { "Удалённый аккаунт" }
    private fun muted(c: TdApi.Chat): Boolean {
        val s = c.notificationSettings
        if (!s.useDefaultMuteFor) return s.muteFor > 0
        return (scopes[when (kind(c)) { Kind.Channel -> "NotificationSettingsScopeChannelChats"; Kind.Group -> "NotificationSettingsScopeGroupChats"; else -> "NotificationSettingsScopePrivateChats" }] ?: 0) > 0
    }
    private fun typingOf(id: Long) = typing[id]?.takeIf { it.second > System.currentTimeMillis() }?.first
    private fun online(c: TdApi.Chat) = (c.type as? TdApi.ChatTypePrivate)?.let { it.userId != myId && users[it.userId]?.status is TdApi.UserStatusOnline } ?: false

    private fun chatUi(c: TdApi.Chat, pinned: Boolean = false): ChatUi {
        val m = c.lastMessage; val act = typingOf(c.id); val k = kind(c)
        val draft = (c.draftMessage?.content as? TdApi.DraftMessageContentText)?.text?.text
        val who = if (m == null || k == Kind.Channel) "" else if (m.isOutgoing && k != Kind.Saved) "Ты: " else if (k == Kind.Group && !isService(m.content)) sender(m)?.let { it.substringBefore(' ') + ": " }.orEmpty() else ""
        return ChatUi(c.id, title(c), act ?: if (!draft.isNullOrBlank()) "Черновик: $draft" else m?.let { who + TextOf.preview(it.content, ::uname) }.orEmpty(),
            m?.let { TextOf.shortDate(it.date) }.orEmpty(), c.unreadCount, muted(c), pinned, k, if (k == Kind.Saved) null else pic(c.photo?.small, c.photo?.minithumbnail),
            online(c) && k == Kind.Person, act != null, if (m != null && m.isOutgoing && k != Kind.Saved) m.id <= c.lastReadOutboxMessageId else null, c.isMarkedAsUnread,
            (c.type as? TdApi.ChatTypeSupergroup)?.let { supers[it.supergroupId]?.isForum } == true, act == null && !draft.isNullOrBlank(), c.unreadMentionCount)
    }

    private fun publishChats() {
        lists.value = synchronized(lock) {
            val by = HashMap<Int, ArrayList<Pair<TdApi.Chat, TdApi.ChatPosition>>>()
            chatMap.values.forEach { c -> c.positions.forEach { p -> if (p.order != 0L) by.getOrPut(key(p.list)) { ArrayList() } += c to p } }
            val ready = HashMap<Long, ChatUi>()
            by.mapValues { (_, l) -> l.sortedWith(compareByDescending<Pair<TdApi.Chat, TdApi.ChatPosition>> { it.second.order }.thenByDescending { it.first.id })
                .map { (c, p) -> ready.getOrPut(c.id) { chatUi(c) }.let { if (p.isPinned) it.copy(pinned = true) else it } } }
        }
    }

    suspend fun search(q: String): List<ChatUi> {
        if (q.isBlank()) return emptyList()
        val ids = LinkedHashSet<Long>()
        runCatching { ids += ask(TdApi.SearchChats(q, null, 30)).chatIds.toList() }
        runCatching { ask(TdApi.SearchContacts(q, 20)).userIds.forEach { u -> runCatching { ids += ask(TdApi.CreatePrivateChat(u, false)).id } } }
        if (q.length > 3) runCatching { ids += ask(TdApi.SearchPublicChats(q, null)).chatIds.toList() }
        return synchronized(lock) { ids.mapNotNull { chatMap[it] }.map { chatUi(it) } }
    }

    fun loadContacts() = fire(TdApi.GetContacts()) { r ->
        r.userIds.forEach { id -> if (synchronized(lock) { users[id] } == null) runCatching { ask(TdApi.GetUser(id)) } }
        contacts.value = synchronized(lock) { r.userIds.toList().mapNotNull { users[it] }.map { ContactUi(it.id, name(it), TextOf.status(it.status), pic(it.profilePhoto?.small, it.profilePhoto?.minithumbnail), it.status is TdApi.UserStatusOnline) }
            .sortedWith(compareByDescending<ContactUi> { it.online }.thenBy { it.name.lowercase() }) }
    }
    suspend fun chatWith(userId: Long): Long = ask(TdApi.CreatePrivateChat(userId, false)).id

    fun setMuted(id: Long, on: Boolean) {
        val s = synchronized(lock) { chatMap[id]?.notificationSettings } ?: return
        fire(TdApi.SetChatNotificationSettings(id, s.apply { useDefaultMuteFor = false; muteFor = if (on) Int.MAX_VALUE else 0 }), quiet = false)
    }
    fun togglePin(id: Long, on: Boolean, inFolder: Int = folder.value) = fire(TdApi.ToggleChatIsPinned(list(inFolder), id, on), quiet = false)
    fun markRead(id: Long) = scope.launch {
        val c = synchronized(lock) { chatMap[id] } ?: return@launch
        if (c.isMarkedAsUnread) runCatching { ask(TdApi.ToggleChatIsMarkedAsUnread(id, false)) }
        c.lastMessage?.let { runCatching { ask(TdApi.ViewMessages(id, longArrayOf(it.id), TdApi.MessageSourceChatList(), true)) } }
    }

    // ------------------------------------------------------------ conversation

    fun openChat(id: Long, topic: Int = 0) {
        if (room?.id == id && room?.topic == topic) return
        closeChat(); val r = Room(id, topic); room = r; focus.value = 0
        Notify.cancel(ctx, id); fire(TdApi.OpenChat(id)); dirtyRoom.trySend(Unit)
        scope.launch {
            if (synchronized(lock) { chatMap[id] } == null) runCatching { ask(TdApi.GetChat(id)) }
            synchronized(lock) { chatMap[id] }?.let { c -> if (topic == 0 && c.unreadCount > 0) { r.unreadAfter = c.lastReadInboxMessageId; r.unread = c.unreadCount } }
            fill(r); loadPinned(r)
            if (synchronized(lock) { chatMap[id] }?.isMarkedAsUnread == true) fire(TdApi.ToggleChatIsMarkedAsUnread(id, false))
            runCatching { ask(TdApi.GetChatSponsoredMessages(id)).messages.firstOrNull() }.getOrNull()?.let { s ->
                r.sponsor = SponsorUi(s.messageId, s.title, TextOf.body(s.content).text, s.buttonText.ifBlank { "Открыть" }, s.sponsor.url, listOf(s.sponsor.info, s.additionalInfo).filter { !it.isNullOrBlank() }.joinToString("\n"))
                dirtyRoom.trySend(Unit)
            }
        }
    }

    /** First screenful. The list is shown only once the newest messages are in, so it always starts from the last one. */
    private suspend fun fill(r: Room) {
        val t0 = System.currentTimeMillis(); var tries = 0
        while (room === r && !r.end && r.msgs.size < 40 && tries++ < 8) { older(r); if (!r.ready && (r.msgs.size >= 14 || r.msgs.isNotEmpty() && System.currentTimeMillis() - t0 > 180)) { r.ready = true; dirtyRoom.trySend(Unit) } }
        r.ready = true; dirtyRoom.trySend(Unit)
    }

    private fun loadPinned(r: Room) { if (r.topic == 0) scope.launch { val m = runCatching { ask(TdApi.GetChatPinnedMessage(r.id)) }.getOrNull(); r.pinned = m; dirtyRoom.trySend(Unit) } }

    fun closeChat() { room?.let { fire(TdApi.CloseChat(it.id)) }; room = null; open.value = null; focus.value = 0 }

    fun loadOlder() { val r = room ?: return; if (r.ready && !r.loading && !r.end) scope.launch { older(r) } }
    fun loadNewer() { val r = room ?: return; if (r.ready && !r.loading && r.newer) scope.launch { newer(r) } }

    private suspend fun history(r: Room, from: Long, offset: Int, limit: Int): List<TdApi.Message> =
        (if (r.topic != 0) ask(TdApi.GetForumTopicHistory(r.id, r.topic, from, offset, limit)) else ask(TdApi.GetChatHistory(r.id, from, offset, limit, false))).messages.filterNotNull()

    private suspend fun older(r: Room) {
        synchronized(lock) { if (r.loading || r.end) return; r.loading = true }
        try {
            val from = synchronized(lock) { r.msgs.keys.firstOrNull() } ?: 0L; val got = history(r, from, 0, 50)
            synchronized(lock) { if (got.none { it.id !in r.msgs }) r.end = true; got.forEach { r.msgs[it.id] = it } }
        } catch (e: TdError) { r.end = true; Log.w("Tg", "history ${e.message}") } finally { r.loading = false; dirtyRoom.trySend(Unit) }
    }

    private suspend fun newer(r: Room) {
        synchronized(lock) { if (r.loading || !r.newer) return; r.loading = true }
        try {
            val from = synchronized(lock) { r.msgs.keys.lastOrNull() } ?: 0L; val got = history(r, from, -49, 50)
            synchronized(lock) { val fresh = got.filter { it.id !in r.msgs }; fresh.forEach { r.msgs[it.id] = it }; if (fresh.isEmpty() || (chatMap[r.id]?.lastMessage?.id ?: 0) in r.msgs) r.newer = false }
        } catch (e: TdError) { Log.w("Tg", "newer ${e.message}") } finally { r.loading = false; dirtyRoom.trySend(Unit) }
    }

    /** Scroll to a message, loading the part of history around it when needed. */
    fun jump(id: Long) { val r = room ?: return; if (id == 0L) return
        scope.launch {
            if (synchronized(lock) { id !in r.msgs }) {
                val got = runCatching { history(r, id, -25, 50) }.getOrDefault(emptyList())
                if (got.none { it.id == id }) { toast.value = "Сообщение удалено или недоступно"; return@launch }
                synchronized(lock) { r.msgs.clear(); got.forEach { r.msgs[it.id] = it }; r.end = false; r.newer = (chatMap[r.id]?.lastMessage?.id ?: 0) !in r.msgs }
                publishRoom()
            }
            focus.value = 0; focus.value = id
        } }
    /** Back to the newest message after a jump. */
    fun toLatest() { val r = room ?: return; if (!r.newer) return; scope.launch { synchronized(lock) { r.msgs.clear(); r.end = false; r.newer = false }; fill(r) } }

    suspend fun searchHere(q: String): List<Long> { val r = room ?: return emptyList(); if (q.isBlank()) return emptyList()
        return runCatching { ask(TdApi.SearchChatMessages(r.id, if (r.topic != 0) TdApi.MessageTopicForum(r.topic) else null, q, null, 0, 0, 100, null)).messages.map { it.id } }.getOrDefault(emptyList()) }

    /** Called with the ids that are really on screen, so that read receipts stay honest. */
    fun seen(ids: List<Long>) { lastVisible = ids; markVisible() }
    private var lastVisible: List<Long> = emptyList()
    private fun markVisible() {
        val r = room ?: return; if (!foreground) return
        val fresh = synchronized(lock) { lastVisible.filter { it in r.msgs && r.viewed.add(it) } }
        if (fresh.isNotEmpty()) fire(TdApi.ViewMessages(r.id, fresh.toLongArray(), TdApi.MessageSourceChatHistory(), true))
    }
    fun sponsorSeen(s: SponsorUi) { room?.let { r -> if (foreground && synchronized(lock) { r.viewed.add(s.id) }) fire(TdApi.ViewMessages(r.id, longArrayOf(s.id), null, false)) } }
    fun sponsorClicked(s: SponsorUi) { room?.let { fire(TdApi.ClickChatSponsoredMessage(it.id, s.id, false, false)) } }

    private fun name(u: TdApi.User) = listOf(u.firstName, u.lastName).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Удалённый аккаунт" }
    private fun uname(id: Long) = users[id]?.let { name(it) } ?: "Кто-то"
    private fun sender(m: TdApi.Message): String? = when (val s = m.senderId) { is TdApi.MessageSenderUser -> users[s.userId]?.let { name(it) }; is TdApi.MessageSenderChat -> chatMap[s.chatId]?.title; else -> null }
    private fun isService(c: TdApi.MessageContent) = TextOf.service(c, ::uname) != null

    private fun statusOf(c: TdApi.Chat): String = typingOf(c.id) ?: when (val t = c.type) {
        is TdApi.ChatTypePrivate -> when (kind(c)) { Kind.Saved -> "личные заметки"; Kind.Bot -> "бот"; else -> TextOf.status(users[t.userId]?.status) }
        is TdApi.ChatTypeSupergroup -> supers[t.supergroupId]?.memberCount?.takeIf { it > 0 }?.let { TextOf.count(it, if (t.isChannel) listOf("подписчик", "подписчика", "подписчиков") else listOf("участник", "участника", "участников")) } ?: if (t.isChannel) "канал" else "группа"
        is TdApi.ChatTypeBasicGroup -> basics[t.basicGroupId]?.memberCount?.let { TextOf.count(it, listOf("участник", "участника", "участников")) } ?: "группа"
        else -> "" }

    private fun canWrite(c: TdApi.Chat): Boolean {
        val st = when (val t = c.type) { is TdApi.ChatTypeSupergroup -> supers[t.supergroupId]?.status; is TdApi.ChatTypeBasicGroup -> basics[t.basicGroupId]?.status; else -> return true }
        return when (st) {
            is TdApi.ChatMemberStatusCreator -> true
            is TdApi.ChatMemberStatusAdministrator -> kind(c) != Kind.Channel || st.rights.canPostMessages
            is TdApi.ChatMemberStatusMember -> kind(c) != Kind.Channel && c.permissions.canSendBasicMessages
            is TdApi.ChatMemberStatusRestricted -> kind(c) != Kind.Channel && st.permissions.canSendBasicMessages && c.permissions.canSendBasicMessages
            else -> false }
    }

    private fun canPin(c: TdApi.Chat): Boolean {
        val st = when (val t = c.type) { is TdApi.ChatTypeSupergroup -> supers[t.supergroupId]?.status; is TdApi.ChatTypeBasicGroup -> basics[t.basicGroupId]?.status; else -> return true }
        return when (st) { is TdApi.ChatMemberStatusCreator -> true; is TdApi.ChatMemberStatusAdministrator -> if (kind(c) == Kind.Channel) st.rights.canEditMessages else st.rights.canPinMessages; else -> kind(c) != Kind.Channel && c.permissions.canPinMessages }
    }

    /** Maps a message that is not part of the open conversation (shared media, search). */
    internal fun outside(m: TdApi.Message): MsgUi? = synchronized(lock) { chatMap[m.chatId]?.let { msgUi(m, it, Room(m.chatId), ArrayList()) } }

    private fun publishRoom() {
        val r = room ?: return
        val missing = ArrayList<Pair<Long, Long>>()
        val ui = synchronized(lock) {
            val c = chatMap[r.id] ?: return
            OpenUi(c.id, title(c), statusOf(c), kind(c), if (kind(c) == Kind.Saved) null else pic(c.photo?.small, c.photo?.minithumbnail),
                if (r.ready) r.msgs.descendingMap().values.map { msgUi(it, c, r, missing) } else emptyList(), canWrite(c), muted(c), !r.end, r.sponsor.takeIf { !r.newer },
                r.ready, r.topic, r.newer, r.unreadAfter, r.unread, r.pinned?.let { msgUi(it, c, r, missing) }, canPin(c))
        }
        if (room === r) open.value = ui
        missing.forEach { k -> scope.launch { val m = runCatching { ask(TdApi.GetMessage(k.first, k.second)) }.getOrNull(); synchronized(lock) { replies[k] = m }; dirtyRoom.trySend(Unit) } }
    }

    private fun msgUi(m: TdApi.Message, c: TdApi.Chat, r: Room, missing: MutableList<Pair<Long, Long>>): MsgUi {
        val k = kind(c); val t = TextOf.body(m.content); val svc = TextOf.service(m.content, ::uname)
        var rn: String? = null; var rt: String? = null; var rid = 0L
        (m.replyTo as? TdApi.MessageReplyToMessage)?.let { rp ->
            val chatId = if (rp.chatId == 0L) c.id else rp.chatId; val key = chatId to rp.messageId
            val src = r.msgs[rp.messageId]?.takeIf { chatId == c.id } ?: replies[key]
            if (src == null && key !in replies && rp.messageId != 0L) { replies[key] = null; missing += key }
            rid = if (chatId == c.id) rp.messageId else 0
            rn = src?.let { if (it.isOutgoing) "Ты" else sender(it) } ?: origin(rp.origin) ?: "Ответ"
            rt = rp.quote?.text?.text ?: src?.let { TextOf.preview(it.content, ::uname) } ?: rp.content?.let { TextOf.preview(it, ::uname) } ?: "Сообщение"
        }
        val body: Body = if (svc != null) Body.Service(svc) else when (val x = m.content) {
            is TdApi.MessagePhoto -> photo(x.photo)?.let { Body.Photo(it) } ?: Body.None
            is TdApi.MessageVoiceNote -> Body.Voice(x.voiceNote.voice.id, pic(x.voiceNote.voice)?.path, x.voiceNote.duration, TextOf.wave(x.voiceNote.waveform), x.isListened)
            is TdApi.MessageVideo -> x.video.let { v -> Body.Video(v.video.id, pic(v.video)?.path, v.video.size, v.duration, pic(v.thumbnail?.file, v.minithumbnail, v.width, v.height), v.width, v.height, v.fileName, v.mimeType) }
            is TdApi.MessageAnimation -> x.animation.let { v -> Body.Video(v.animation.id, pic(v.animation)?.path, v.animation.size, v.duration, pic(v.thumbnail?.file, v.minithumbnail, v.width, v.height), v.width, v.height, v.fileName, v.mimeType, gif = true) }
            is TdApi.MessageVideoNote -> x.videoNote.let { v -> Body.Video(v.video.id, pic(v.video)?.path, v.video.size, v.duration, pic(v.thumbnail?.file, v.minithumbnail, v.length, v.length), v.length, v.length, "video.mp4", "video/mp4", note = true) }
            is TdApi.MessageSticker -> sticker(x.sticker)
            is TdApi.MessageAnimatedEmoji -> x.animatedEmoji?.sticker?.let { sticker(it).copy(emoji = x.emoji) } ?: Body.Sticker(null, x.emoji)
            is TdApi.MessageDocument -> x.document.let { d -> Body.Doc(d.document.id, pic(d.document)?.path, d.document.size, d.fileName.ifBlank { "Файл" }, d.mimeType) }
            is TdApi.MessageAudio -> x.audio.let { a -> Body.Doc(a.audio.id, pic(a.audio)?.path, a.audio.size, listOf(a.performer, a.title).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { a.fileName.ifBlank { "Аудио" } }, a.mimeType) }
            else -> Body.None
        }
        val sent = if (!m.isOutgoing) Sent.None else when (m.sendingState) { is TdApi.MessageSendingStatePending -> Sent.Sending; is TdApi.MessageSendingStateFailed -> Sent.Failed; else -> if (k == Kind.Saved || m.id <= c.lastReadOutboxMessageId) Sent.Read else Sent.Sent }
        return MsgUi(m.id, m.chatId, m.isOutgoing, t.text, TextOf.time(m.date), m.date, sent, body, t.spans, if (k == Kind.Group && !m.isOutgoing) sender(m) else null,
            rid, rn, rt, m.forwardInfo?.let { origin(it.origin) ?: "Переслано" }, m.editDate > 0,
            m.interactionInfo?.reactions?.reactions?.map { Triple((it.type as? TdApi.ReactionTypeEmoji)?.emoji ?: "★", it.totalCount, it.isChosen) }.orEmpty(), if (m.isChannelPost) m.interactionInfo?.viewCount ?: 0 else 0, m.mediaAlbumId,
            if (k == Kind.Group && !m.isOutgoing) (m.senderId as? TdApi.MessageSenderUser)?.let { u -> users[u.userId]?.profilePhoto?.let { pic(it.small, it.minithumbnail) } } else null, (m.senderId as? TdApi.MessageSenderUser)?.userId ?: 0, m.isPinned)
    }

    private fun anim(f: TdApi.StickerFormat) = when (f) { is TdApi.StickerFormatTgs -> "tgs"; is TdApi.StickerFormatWebm -> "webm"; else -> null }
    private fun sticker(s: TdApi.Sticker): Body.Sticker { val a = anim(s.format); return Body.Sticker(if (a == null) pic(s.sticker, null, s.width, s.height) else pic(s.thumbnail?.file, null, s.width, s.height), s.emoji, s.sticker.id.also { pic(s.sticker) }, a, s.width, s.height) }
    internal fun stickerUi(s: TdApi.Sticker) = StickerUi(s.sticker.id, pic(s.sticker)?.path, anim(s.format), pic(s.thumbnail?.file, null, s.width, s.height), s.emoji, s.width, s.height)
    private fun origin(o: TdApi.MessageOrigin?): String? = when (o) { is TdApi.MessageOriginUser -> uname(o.senderUserId); is TdApi.MessageOriginChat -> chatMap[o.senderChatId]?.title; is TdApi.MessageOriginChannel -> chatMap[o.chatId]?.title; is TdApi.MessageOriginHiddenUser -> o.senderName; else -> null }
    private fun photo(p: TdApi.Photo): Pic? = (p.sizes.filter { it.width <= 1280 && it.height <= 1280 }.maxByOrNull { it.width * it.height } ?: p.sizes.lastOrNull())?.let { pic(it.photo, p.minithumbnail, it.width, it.height) }

    // ------------------------------------------------------------ sending

    private fun reply(id: Long): TdApi.InputMessageReplyTo? = if (id == 0L) null else TdApi.InputMessageReplyToMessage().apply { messageId = id; pollOptionId = "" }
    private fun plain(s: String) = TdApi.FormattedText(s, emptyArray())
    private fun post(chat: Long, content: TdApi.InputMessageContent, replyTo: Long = 0) = fire(TdApi.SendMessage().apply { chatId = chat; topicId = topicHere(chat); this.replyTo = reply(replyTo); inputMessageContent = content }, quiet = false)

    private fun topicHere(chat: Long): TdApi.MessageTopic? = room?.takeIf { it.id == chat && it.topic != 0 }?.let { TdApi.MessageTopicForum(it.topic) }
    /** Several items become one album message (Telegram allows up to ten in each). */
    fun sendAll(chat: Long, items: List<TdApi.InputMessageContent>, replyTo: Long = 0, album: Boolean = true) {
        if (!album || items.size < 2) { items.forEachIndexed { i, c -> post(chat, c, if (i == 0) replyTo else 0) }; return }
        items.chunked(10).forEachIndexed { i, part -> if (part.size == 1) post(chat, part[0]) else fire(TdApi.SendMessageAlbum(chat, topicHere(chat), reply(if (i == 0) replyTo else 0), null, part.toTypedArray()), quiet = false) }
    }
    fun send(chat: Long, c: TdApi.InputMessageContent, replyTo: Long = 0) = post(chat, c, replyTo)
    fun forward(from: Long, ids: List<Long>, to: Long, hideAuthor: Boolean = false) = fire(TdApi.ForwardMessages().apply { chatId = to; fromChatId = from; messageIds = ids.sorted().toLongArray(); sendCopy = hideAuthor }, quiet = false) { toast.value = if (ids.size == 1) "Переслано" else "Переслано сообщений: ${ids.size}" }
    fun pin(chat: Long, id: Long, on: Boolean) = fire(if (on) TdApi.PinChatMessage(chat, id, true, false) else TdApi.UnpinChatMessage(chat, id), quiet = false)
    fun deleteAll(chat: Long, ids: List<Long>, everyone: Boolean) = fire(TdApi.DeleteMessages(chat, ids.toLongArray(), everyone), quiet = false)

    fun sendText(chat: Long, text: String, replyTo: Long = 0) {
        val t = text.trim(); if (t.isEmpty()) return
        t.chunked(4096).forEachIndexed { i, s -> post(chat, TdApi.InputMessageText().apply { this.text = plain(s); clearDraft = true }, if (i == 0) replyTo else 0) }
    }
    fun editText(chat: Long, id: Long, text: String, caption: Boolean) {
        if (caption) fire(TdApi.EditMessageCaption().apply { chatId = chat; messageId = id; this.caption = plain(text.trim()) }, quiet = false)
        else fire(TdApi.EditMessageText().apply { chatId = chat; messageId = id; inputMessageContent = TdApi.InputMessageText().apply { this.text = plain(text.trim()) } }, quiet = false)
    }
    fun sendVoice(chat: Long, f: File, seconds: Int, wave: ByteArray, replyTo: Long = 0) = post(chat, TdApi.InputMessageVoiceNote().apply { voiceNote = TdApi.InputVoiceNote(TdApi.InputFileLocal(f.path), seconds, wave) }, replyTo)
    fun photo(f: File, w: Int, h: Int, caption: String = ""): TdApi.InputMessageContent = TdApi.InputMessagePhoto().apply {
        photo = TdApi.InputPhoto().apply { photo = TdApi.InputFileLocal(f.path); addedStickerFileIds = IntArray(0); width = w; height = h }; this.caption = plain(caption) }
    fun video(f: File, w: Int, h: Int, sec: Int, caption: String = "") = TdApi.InputMessageVideo().apply {
        video = TdApi.InputVideo().apply { video = TdApi.InputFileLocal(f.path); addedStickerFileIds = IntArray(0); width = w; height = h; duration = sec; supportsStreaming = true }; this.caption = plain(caption) }
    fun doc(f: File, caption: String = "") = TdApi.InputMessageDocument().apply { document = TdApi.InputDocument().apply { document = TdApi.InputFileLocal(f.path) }; this.caption = plain(caption) }
    fun sendNote(chat: Long, f: File, side: Int, sec: Int, replyTo: Long = 0) = post(chat, TdApi.InputMessageVideoNote().apply { videoNote = TdApi.InputVideoNote().apply { videoNote = TdApi.InputFileLocal(f.path); duration = sec; length = side } }, replyTo)
    fun sendSticker(chat: Long, x: StickerUi, replyTo: Long = 0) = post(chat, TdApi.InputMessageSticker().apply { sticker = TdApi.InputSticker().apply { sticker = TdApi.InputFileId(x.fileId); width = x.w; height = x.h }; emoji = x.emoji }, replyTo)
    fun sendGif(chat: Long, x: GifUi, replyTo: Long = 0) = post(chat, TdApi.InputMessageAnimation().apply { animation = TdApi.InputAnimation().apply { animation = TdApi.InputFileId(x.fileId); addedStickerFileIds = IntArray(0); width = x.w; height = x.h; duration = x.duration } }, replyTo)
    fun resend(chat: Long, id: Long) = fire(TdApi.ResendMessages().apply { chatId = chat; messageIds = longArrayOf(id) }, quiet = false) { synchronized(lock) { room?.msgs?.remove(id) }; dirtyRoom.trySend(Unit) }
    fun delete(chat: Long, id: Long, everyone: Boolean) = fire(TdApi.DeleteMessages(chat, longArrayOf(id), everyone), quiet = false)
    fun react(chat: Long, id: Long, emoji: String, on: Boolean) = fire(if (on) TdApi.AddMessageReaction(chat, id, TdApi.ReactionTypeEmoji(emoji), false, true) else TdApi.RemoveMessageReaction(chat, id, TdApi.ReactionTypeEmoji(emoji)), quiet = false)
    fun listened(chat: Long, id: Long) = fire(TdApi.OpenMessageContent(chat, id))
    /** can edit, can delete for everyone, can delete for me */
    suspend fun rights(chat: Long, id: Long): Triple<Boolean, Boolean, Boolean> = runCatching { ask(TdApi.GetMessageProperties(chat, id)).let { Triple(it.canBeEdited, it.canBeDeletedForAllUsers, it.canBeDeletedOnlyForSelf) } }.getOrDefault(Triple(false, false, false))
    fun action(chat: Long, recording: Boolean, video: Boolean = false) = fire(TdApi.SendChatAction(chat, topicHere(chat), "", if (recording) (if (video) TdApi.ChatActionRecordingVideoNote() else TdApi.ChatActionRecordingVoiceNote()) else TdApi.ChatActionTyping()))
    fun saveDraft(chat: Long, text: String) = fire(TdApi.SetChatDraftMessage(chat, null, if (text.isBlank()) null else TdApi.DraftMessage().apply { date = (System.currentTimeMillis() / 1000).toInt(); content = TdApi.DraftMessageContentText().apply { this.text = plain(text) } }))
    fun draft(chat: Long): String = synchronized(lock) { (chatMap[chat]?.draftMessage?.content as? TdApi.DraftMessageContentText)?.text?.text.orEmpty() }

    // ------------------------------------------------------------ for More.kt

    internal fun rawChat(id: Long): TdApi.Chat? = synchronized(lock) { chatMap[id] }
    internal fun rawUser(id: Long): TdApi.User? = synchronized(lock) { users[id] }
    internal fun rawSuper(id: Long): TdApi.Supergroup? = synchronized(lock) { supers[id] }
    internal fun meId() = myId
    internal fun nameOf(id: Long) = synchronized(lock) { uname(id) }
    internal fun row(id: Long): ChatUi? = synchronized(lock) { chatMap[id]?.let { chatUi(it) } }
    internal fun statusFor(id: Long) = synchronized(lock) { chatMap[id]?.let { statusOf(it) }.orEmpty() }
    internal fun isMuted(id: Long) = synchronized(lock) { chatMap[id]?.let { muted(it) } ?: false }
    internal fun run(quiet: Boolean = false, f: TdApi.Function<*>) = fire(f, quiet)
    fun scopeMuted(k: Kind) = synchronized(lock) { (scopes[when (k) { Kind.Channel -> "NotificationSettingsScopeChannelChats"; Kind.Group -> "NotificationSettingsScopeGroupChats"; else -> "NotificationSettingsScopePrivateChats" }] ?: 0) > 0 }

    // ------------------------------------------------------------ notifications

    private fun notifyFor(m: TdApi.Message) {
        if (auth.value != Auth.Ready || foreground) return
        if (m.date < System.currentTimeMillis() / 1000 - 600) return
        val (t, text, from) = synchronized(lock) {
            val c = chatMap[m.chatId] ?: return
            if (muted(c) || m.id <= c.lastReadInboxMessageId || c.positions.none { it.order != 0L && it.list !is TdApi.ChatListArchive }) return
            Triple(title(c), TextOf.preview(m.content, ::uname), if (kind(c) == Kind.Group) sender(m) else null)
        }
        Notify.message(ctx, m.chatId, t, from, text)
    }
}

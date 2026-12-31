package app.customgram.core

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.util.Log
import app.customgram.App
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
    val chats = MutableStateFlow<List<ChatUi>>(emptyList())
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

    private class Room(val id: Long) {
        val msgs = TreeMap<Long, TdApi.Message>()
        var end = false; var loading = false; var sponsor: SponsorUi? = null; val viewed = HashSet<Long>()
    }

    private val dirtyChats = Channel<Unit>(Channel.CONFLATED)
    private val dirtyRoom = Channel<Unit>(Channel.CONFLATED)

    fun start(context: Context) {
        if (::ctx.isInitialized) return
        ctx = context.applicationContext; vault = Vault(ctx)
        scope.launch { for (x in dirtyChats) { runCatching { publishChats() }.onFailure { e -> if (e is CancellationException) throw e; Log.e("Tg", "publish", e) }; delay(50) } }
        scope.launch { for (x in dirtyRoom) { runCatching { publishRoom() }.onFailure { e -> if (e is CancellationException) throw e; Log.e("Tg", "publish", e) }; delay(16) } }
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
            "API_ID_INVALID" in m || "api_id" in m.lowercase() -> "Telegram не принял api_id или api_hash. Проверь их и введи заново."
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

    fun saveKeys(id: String, hash: String): String? {
        val n = id.trim().toIntOrNull(); val h = hash.trim().lowercase()
        if (n == null || n <= 0) return "api_id состоит только из цифр."
        if (!h.matches(Regex("[0-9a-f]{32}"))) return "api_hash состоит из 32 символов: цифры и буквы a–f."
        vault.put("api_id", n.toString().toByteArray()); vault.put("api_hash", h.toByteArray())
        auth.value = Auth.Loading; sendParameters(); return null
    }

    /** Forget the keys and restart TDLib so that new ones can be entered. */
    fun changeKeys() { vault.remove("api_id"); vault.remove("api_hash"); auth.value = Auth.Loading; fire(TdApi.Close()) }

    private fun sendParameters() {
        val id = vault.get("api_id")?.let { String(it).toIntOrNull() }; val hash = vault.get("api_hash")?.let { String(it) }
        if (id == null || hash == null) { auth.value = Auth.NeedKeys; return }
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
                chats.value = emptyList(); open.value = null; folder.value = 0; folders.value = listOf(FolderUi(0, "Все")); contacts.value = emptyList()
                create()
            }
            else -> {}
        }
    }

    private fun onReady() {
        fire(TdApi.GetMe()) { u -> synchronized(lock) { myId = u.id; users[u.id] = u }; me.value = name(u); touch() }
        fire(TdApi.SetOption("online", TdApi.OptionValueBoolean(foreground)))
        loadMore(); loadProxies(); auth.value = Auth.Ready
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
                val label = when (u.action) { is TdApi.ChatActionCancel -> null; is TdApi.ChatActionRecordingVoiceNote -> "записывает голосовое…"; is TdApi.ChatActionUploadingPhoto -> "отправляет фото…"; else -> "печатает…" }
                synchronized(lock) { if (label == null) typing.remove(u.chatId) else typing[u.chatId] = label to System.currentTimeMillis() + 6000 }
                touch(); if (label != null) scope.launch { delay(6100); touch() }
            }
            is TdApi.UpdateFile -> fileFlow(u.file).value = st(u.file)
            is TdApi.UpdateNewMessage -> {
                val m = u.message
                room?.takeIf { it.id == m.chatId }?.let { r -> synchronized(lock) { r.msgs[m.id] = m }; dirtyRoom.trySend(Unit) }
                synchronized(lock) { typing.remove(m.chatId) }
                if (!m.isOutgoing) { if (synchronized(lock) { chatMap[m.chatId]?.let { !muted(it) } } == true) pulse.value++; notifyFor(m) }
            }
            is TdApi.UpdateMessageSendSucceeded -> swap(u.message, u.oldMessageId)
            is TdApi.UpdateMessageSendFailed -> { swap(u.message, u.oldMessageId); toast.value = human(TdError(u.error.code, u.error.message)) }
            is TdApi.UpdateMessageContent -> msg(u.chatId, u.messageId) { content = u.newContent }
            is TdApi.UpdateMessageEdited -> msg(u.chatId, u.messageId) { editDate = u.editDate }
            is TdApi.UpdateMessageInteractionInfo -> msg(u.chatId, u.messageId) { interactionInfo = u.interactionInfo }
            is TdApi.UpdateDeleteMessages -> if (u.isPermanent) room?.takeIf { it.id == u.chatId }?.let { r -> synchronized(lock) { u.messageIds.forEach { r.msgs.remove(it) } }; dirtyRoom.trySend(Unit) }
        }
    }

    private inline fun chat(id: Long, f: TdApi.Chat.() -> Unit) { synchronized(lock) { chatMap[id]?.f() }; touch() }
    private inline fun msg(chat: Long, id: Long, f: TdApi.Message.() -> Unit) { room?.takeIf { it.id == chat }?.let { r -> synchronized(lock) { r.msgs[id]?.f() }; dirtyRoom.trySend(Unit) } }
    private fun swap(m: TdApi.Message, old: Long) { room?.takeIf { it.id == m.chatId }?.let { r -> synchronized(lock) { r.msgs.remove(old); r.msgs[m.id] = m }; dirtyRoom.trySend(Unit) } }

    // ------------------------------------------------------------ files

    private fun st(f: TdApi.File) = FileSt(f.local.path.takeIf { f.local.isDownloadingCompleted && it.isNotEmpty() },
        f.local.downloadedSize.toFloat() / maxOf(1L, f.size, f.expectedSize), f.local.isDownloadingActive)
    private fun fileFlow(f: TdApi.File) = files.getOrPut(f.id) { MutableStateFlow(st(f)) }
    fun file(id: Int, path: String?) = files.getOrPut(id) { MutableStateFlow(FileSt(path, if (path != null) 1f else 0f, false)) }
    fun download(id: Int, priority: Int = 8) { if (id != 0) fire(TdApi.DownloadFile(id, priority, 0, 0, false)) }
    private fun pic(f: TdApi.File?, mini: TdApi.Minithumbnail? = null, w: Int = 0, h: Int = 0): Pic? = f?.let { fileFlow(it); Pic(it.id, st(it).path, mini?.data, w, h) }

    // ------------------------------------------------------------ chat list

    private fun key(l: TdApi.ChatList) = when (l) { is TdApi.ChatListMain -> 0; is TdApi.ChatListFolder -> l.chatFolderId; else -> -1 }
    private fun list(id: Int): TdApi.ChatList = if (id == 0) TdApi.ChatListMain() else TdApi.ChatListFolder(id)
    fun selectFolder(id: Int) { folder.value = id; dirtyChats.trySend(Unit); loadMore() }
    fun loadMore() { fire(TdApi.LoadChats(list(folder.value), 60)) }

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
            online(c), act != null, if (m != null && m.isOutgoing && k != Kind.Saved) m.id <= c.lastReadOutboxMessageId else null, c.isMarkedAsUnread)
    }

    private fun publishChats() {
        val f = folder.value
        chats.value = synchronized(lock) {
            chatMap.values.mapNotNull { c -> c.positions.firstOrNull { key(it.list) == f && it.order != 0L }?.let { c to it } }
                .sortedWith(compareByDescending<Pair<TdApi.Chat, TdApi.ChatPosition>> { it.second.order }.thenByDescending { it.first.id }).map { chatUi(it.first, it.second.isPinned) }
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
    fun togglePin(id: Long, on: Boolean) = fire(TdApi.ToggleChatIsPinned(list(folder.value), id, on), quiet = false)
    fun markRead(id: Long) = scope.launch {
        val c = synchronized(lock) { chatMap[id] } ?: return@launch
        if (c.isMarkedAsUnread) runCatching { ask(TdApi.ToggleChatIsMarkedAsUnread(id, false)) }
        c.lastMessage?.let { runCatching { ask(TdApi.ViewMessages(id, longArrayOf(it.id), TdApi.MessageSourceChatList(), true)) } }
    }

    // ------------------------------------------------------------ conversation

    fun openChat(id: Long) {
        if (room?.id == id) return
        closeChat(); val r = Room(id); room = r
        Notify.cancel(ctx, id); dirtyRoom.trySend(Unit)
        fire(TdApi.OpenChat(id))
        scope.launch {
            if (synchronized(lock) { chatMap[id] } == null) runCatching { ask(TdApi.GetChat(id)) }
            var tries = 0
            while (room === r && !r.end && r.msgs.size < 30 && tries++ < 8) older(r)
            if (synchronized(lock) { chatMap[id] }?.isMarkedAsUnread == true) fire(TdApi.ToggleChatIsMarkedAsUnread(id, false))
            runCatching { ask(TdApi.GetChatSponsoredMessages(id)).messages.firstOrNull() }.getOrNull()?.let { s ->
                r.sponsor = SponsorUi(s.messageId, s.title, TextOf.body(s.content).text, s.buttonText.ifBlank { "Открыть" }, s.sponsor.url, listOf(s.sponsor.info, s.additionalInfo).filter { !it.isNullOrBlank() }.joinToString("\n"))
                dirtyRoom.trySend(Unit)
            }
        }
    }

    fun closeChat() { room?.let { fire(TdApi.CloseChat(it.id)) }; room = null; open.value = null }

    fun loadOlder() { val r = room ?: return; if (!r.loading && !r.end) scope.launch { older(r) } }

    private suspend fun older(r: Room) {
        synchronized(lock) { if (r.loading || r.end) return; r.loading = true }
        try {
            val from = synchronized(lock) { r.msgs.keys.firstOrNull() } ?: 0L
            val got = ask(TdApi.GetChatHistory(r.id, from, 0, 50, false)).messages.filterNotNull()
            synchronized(lock) { if (got.none { it.id !in r.msgs }) r.end = true; got.forEach { r.msgs[it.id] = it } }
        } catch (e: TdError) { r.end = true; Log.w("Tg", "history ${e.message}") } finally { r.loading = false; dirtyRoom.trySend(Unit) }
    }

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

    private fun publishRoom() {
        val r = room ?: return
        val missing = ArrayList<Pair<Long, Long>>()
        val ui = synchronized(lock) {
            val c = chatMap[r.id] ?: return
            OpenUi(c.id, title(c), statusOf(c), kind(c), if (kind(c) == Kind.Saved) null else pic(c.photo?.small, c.photo?.minithumbnail),
                r.msgs.descendingMap().values.map { msgUi(it, c, r, missing) }, canWrite(c), muted(c), !r.end, r.sponsor)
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
            is TdApi.MessageAnimation -> x.animation.let { v -> Body.Video(v.animation.id, pic(v.animation)?.path, v.animation.size, v.duration, pic(v.thumbnail?.file, v.minithumbnail, v.width, v.height), v.width, v.height, v.fileName, v.mimeType) }
            is TdApi.MessageVideoNote -> x.videoNote.let { v -> Body.Video(v.video.id, pic(v.video)?.path, v.video.size, v.duration, pic(v.thumbnail?.file, v.minithumbnail, v.length, v.length), v.length, v.length, "video.mp4", "video/mp4") }
            is TdApi.MessageSticker -> x.sticker.let { s -> Body.Sticker(if (s.format is TdApi.StickerFormatWebp) pic(s.sticker, null, s.width, s.height) else pic(s.thumbnail?.file, null, s.width, s.height), s.emoji) }
            is TdApi.MessageAnimatedEmoji -> Body.Sticker(null, x.emoji)
            is TdApi.MessageDocument -> x.document.let { d -> Body.Doc(d.document.id, pic(d.document)?.path, d.document.size, d.fileName.ifBlank { "Файл" }, d.mimeType) }
            is TdApi.MessageAudio -> x.audio.let { a -> Body.Doc(a.audio.id, pic(a.audio)?.path, a.audio.size, listOf(a.performer, a.title).filter { it.isNotBlank() }.joinToString(" — ").ifBlank { a.fileName.ifBlank { "Аудио" } }, a.mimeType) }
            else -> Body.None
        }
        val sent = if (!m.isOutgoing) Sent.None else when (m.sendingState) { is TdApi.MessageSendingStatePending -> Sent.Sending; is TdApi.MessageSendingStateFailed -> Sent.Failed; else -> if (k == Kind.Saved || m.id <= c.lastReadOutboxMessageId) Sent.Read else Sent.Sent }
        return MsgUi(m.id, m.chatId, m.isOutgoing, t.text, TextOf.time(m.date), m.date, sent, body, t.spans, if (k == Kind.Group && !m.isOutgoing) sender(m) else null,
            rid, rn, rt, m.forwardInfo?.let { origin(it.origin) ?: "Переслано" }, m.editDate > 0,
            m.interactionInfo?.reactions?.reactions?.map { Triple((it.type as? TdApi.ReactionTypeEmoji)?.emoji ?: "★", it.totalCount, it.isChosen) }.orEmpty(), if (m.isChannelPost) m.interactionInfo?.viewCount ?: 0 else 0)
    }

    private fun origin(o: TdApi.MessageOrigin?): String? = when (o) { is TdApi.MessageOriginUser -> uname(o.senderUserId); is TdApi.MessageOriginChat -> chatMap[o.senderChatId]?.title; is TdApi.MessageOriginChannel -> chatMap[o.chatId]?.title; is TdApi.MessageOriginHiddenUser -> o.senderName; else -> null }
    private fun photo(p: TdApi.Photo): Pic? = (p.sizes.filter { it.width <= 1280 && it.height <= 1280 }.maxByOrNull { it.width * it.height } ?: p.sizes.lastOrNull())?.let { pic(it.photo, p.minithumbnail, it.width, it.height) }

    // ------------------------------------------------------------ sending

    private fun reply(id: Long): TdApi.InputMessageReplyTo? = if (id == 0L) null else TdApi.InputMessageReplyToMessage().apply { messageId = id; pollOptionId = "" }
    private fun plain(s: String) = TdApi.FormattedText(s, emptyArray())
    private fun post(chat: Long, content: TdApi.InputMessageContent, replyTo: Long = 0) = fire(TdApi.SendMessage().apply { chatId = chat; this.replyTo = reply(replyTo); inputMessageContent = content }, quiet = false)

    fun sendText(chat: Long, text: String, replyTo: Long = 0) {
        val t = text.trim(); if (t.isEmpty()) return
        t.chunked(4096).forEachIndexed { i, s -> post(chat, TdApi.InputMessageText().apply { this.text = plain(s); clearDraft = true }, if (i == 0) replyTo else 0) }
    }
    fun editText(chat: Long, id: Long, text: String, caption: Boolean) {
        if (caption) fire(TdApi.EditMessageCaption().apply { chatId = chat; messageId = id; this.caption = plain(text.trim()) }, quiet = false)
        else fire(TdApi.EditMessageText().apply { chatId = chat; messageId = id; inputMessageContent = TdApi.InputMessageText().apply { this.text = plain(text.trim()) } }, quiet = false)
    }
    fun sendVoice(chat: Long, f: File, seconds: Int, wave: ByteArray, replyTo: Long = 0) = post(chat, TdApi.InputMessageVoiceNote().apply { voiceNote = TdApi.InputVoiceNote(TdApi.InputFileLocal(f.path), seconds, wave) }, replyTo)
    fun sendPhoto(chat: Long, f: File, w: Int, h: Int, caption: String = "", replyTo: Long = 0) = post(chat, TdApi.InputMessagePhoto().apply {
        photo = TdApi.InputPhoto().apply { photo = TdApi.InputFileLocal(f.path); addedStickerFileIds = IntArray(0); width = w; height = h }; this.caption = plain(caption) }, replyTo)
    fun sendVideo(chat: Long, f: File, w: Int, h: Int, sec: Int, replyTo: Long = 0) = post(chat, TdApi.InputMessageVideo().apply {
        video = TdApi.InputVideo().apply { video = TdApi.InputFileLocal(f.path); addedStickerFileIds = IntArray(0); width = w; height = h; duration = sec; supportsStreaming = true } }, replyTo)
    fun sendDoc(chat: Long, f: File, replyTo: Long = 0) = post(chat, TdApi.InputMessageDocument().apply { document = TdApi.InputDocument().apply { document = TdApi.InputFileLocal(f.path) } }, replyTo)
    fun resend(chat: Long, id: Long) = fire(TdApi.ResendMessages().apply { chatId = chat; messageIds = longArrayOf(id) }, quiet = false) { synchronized(lock) { room?.msgs?.remove(id) }; dirtyRoom.trySend(Unit) }
    fun delete(chat: Long, id: Long, everyone: Boolean) = fire(TdApi.DeleteMessages(chat, longArrayOf(id), everyone), quiet = false)
    fun react(chat: Long, id: Long, emoji: String, on: Boolean) = fire(if (on) TdApi.AddMessageReaction(chat, id, TdApi.ReactionTypeEmoji(emoji), false, true) else TdApi.RemoveMessageReaction(chat, id, TdApi.ReactionTypeEmoji(emoji)), quiet = false)
    fun listened(chat: Long, id: Long) = fire(TdApi.OpenMessageContent(chat, id))
    /** can edit, can delete for everyone, can delete for me */
    suspend fun rights(chat: Long, id: Long): Triple<Boolean, Boolean, Boolean> = runCatching { ask(TdApi.GetMessageProperties(chat, id)).let { Triple(it.canBeEdited, it.canBeDeletedForAllUsers, it.canBeDeletedOnlyForSelf) } }.getOrDefault(Triple(false, false, false))
    fun action(chat: Long, recording: Boolean) = fire(TdApi.SendChatAction(chat, null, "", if (recording) TdApi.ChatActionRecordingVoiceNote() else TdApi.ChatActionTyping()))
    fun saveDraft(chat: Long, text: String) = fire(TdApi.SetChatDraftMessage(chat, null, if (text.isBlank()) null else TdApi.DraftMessage().apply { date = (System.currentTimeMillis() / 1000).toInt(); content = TdApi.DraftMessageContentText().apply { this.text = plain(text) } }))
    fun draft(chat: Long): String = synchronized(lock) { (chatMap[chat]?.draftMessage?.content as? TdApi.DraftMessageContentText)?.text?.text.orEmpty() }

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

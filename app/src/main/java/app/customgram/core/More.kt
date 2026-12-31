package app.customgram.core

import org.drinkless.tdlib.TdApi
import java.io.File

/** Profiles, stickers, topics and account settings. */
object More {
    private suspend fun <T : TdApi.Object> tryAsk(f: TdApi.Function<T>): T? = runCatching { Tg.ask(f) }.getOrNull()
    private fun link(name: String) = if (name.isBlank()) "" else "https://t.me/$name"

    // ------------------------------------------------------------ profile

    suspend fun profile(chatId: Long): ProfileUi? {
        val c = Tg.rawChat(chatId) ?: tryAsk(TdApi.GetChat(chatId)) ?: return null; val row = Tg.row(chatId) ?: return null
        var phone = ""; var name = ""; var about = ""; var user = 0L; var blocked = false; var leave = false; var members = false; var invite = ""
        when (val t = c.type) {
            is TdApi.ChatTypePrivate -> { user = t.userId; val u = Tg.rawUser(user); phone = u?.phoneNumber.orEmpty(); name = u?.usernames?.activeUsernames?.firstOrNull().orEmpty(); tryAsk(TdApi.GetUserFullInfo(user))?.let { about = it.bio?.text ?: it.botInfo?.shortDescription.orEmpty(); blocked = it.blockList != null } }
            is TdApi.ChatTypeSupergroup -> { val s = Tg.rawSuper(t.supergroupId); name = s?.usernames?.activeUsernames?.firstOrNull().orEmpty(); leave = s?.status !is TdApi.ChatMemberStatusLeft; tryAsk(TdApi.GetSupergroupFullInfo(t.supergroupId))?.let { about = it.description; members = it.canGetMembers; invite = it.inviteLink?.inviteLink.orEmpty() } }
            is TdApi.ChatTypeBasicGroup -> { leave = true; members = true; tryAsk(TdApi.GetBasicGroupFullInfo(t.basicGroupId))?.let { about = it.description; invite = it.inviteLink?.inviteLink.orEmpty() } }
            else -> {}
        }
        return ProfileUi(chatId, user, row.title, Tg.statusFor(chatId), row.kind, row.pic, if (row.kind == Kind.Saved) null else Tg.pic(c.photo?.big, c.photo?.minithumbnail), if (phone.isBlank()) "" else "+$phone", name, about, link(name).ifBlank { invite }, Tg.isMuted(chatId), blocked, leave, members)
    }

    private fun member(m: TdApi.ChatMember): MemberUi? { val id = (m.memberId as? TdApi.MessageSenderUser)?.userId ?: return null; val u = Tg.rawUser(id) ?: return null
        return MemberUi(id, Tg.nameOf(id), TextOf.status(u.status), Tg.pic(u.profilePhoto?.small, u.profilePhoto?.minithumbnail), when (m.status) { is TdApi.ChatMemberStatusCreator -> "владелец"; is TdApi.ChatMemberStatusAdministrator -> "админ"; else -> null }, u.status is TdApi.UserStatusOnline) }
    suspend fun members(chatId: Long): List<MemberUi> = when (val t = Tg.rawChat(chatId)?.type) {
        is TdApi.ChatTypeSupergroup -> tryAsk(TdApi.GetSupergroupMembers(t.supergroupId, TdApi.SupergroupMembersFilterRecent(), 0, 200))?.members
        is TdApi.ChatTypeBasicGroup -> tryAsk(TdApi.GetBasicGroupFullInfo(t.basicGroupId))?.members
        else -> null }?.mapNotNull { member(it) }?.sortedWith(compareByDescending<MemberUi> { it.role == "владелец" }.thenByDescending { it.role != null }.thenByDescending { it.online }).orEmpty()

    /** 0 photos and videos, 1 files, 2 links, 3 voice, 4 GIF */
    suspend fun shared(chatId: Long, what: Int, from: Long): Pair<List<MsgUi>, Long> {
        val f: TdApi.SearchMessagesFilter = when (what) { 0 -> TdApi.SearchMessagesFilterPhotoAndVideo(); 1 -> TdApi.SearchMessagesFilterDocument(); 2 -> TdApi.SearchMessagesFilterUrl(); 3 -> TdApi.SearchMessagesFilterVoiceAndVideoNote(); else -> TdApi.SearchMessagesFilterAnimation() }
        val r = tryAsk(TdApi.SearchChatMessages(chatId, null, "", null, from, 0, 60, f)) ?: return emptyList<MsgUi>() to 0L
        return r.messages.mapNotNull { Tg.outside(it) } to r.nextFromMessageId
    }
    fun block(userId: Long, on: Boolean) = Tg.run(f = TdApi.SetMessageSenderBlockList(TdApi.MessageSenderUser(userId), if (on) TdApi.BlockListMain() else null))
    fun leave(chatId: Long) = Tg.run(f = TdApi.LeaveChat(chatId))
    fun clear(chatId: Long, remove: Boolean, both: Boolean) = Tg.run(f = TdApi.DeleteChatHistory(chatId, remove, both))

    // ------------------------------------------------------------ topics, new chats

    suspend fun topics(chatId: Long): List<TopicUi> = tryAsk(TdApi.GetForumTopics(chatId, "", 0, false, false, 0, 0, 0, 100))?.topics?.map { t ->
        TopicUi(t.info.forumTopicId, t.info.name, t.lastMessage?.let { TextOf.preview(it.content, Tg::nameOf) }.orEmpty(), t.lastMessage?.let { TextOf.shortDate(it.date) }.orEmpty(), t.unreadCount, t.isPinned, t.info.icon.color) }.orEmpty()
    suspend fun newGroup(title: String, users: List<Long>): Long = Tg.ask(TdApi.CreateNewBasicGroupChat(users.toLongArray(), title, 0)).chatId
    suspend fun newChannel(title: String, about: String): Long = Tg.ask(TdApi.CreateNewSupergroupChat().apply { this.title = title; description = about; isChannel = true }).id

    // ------------------------------------------------------------ stickers

    suspend fun recent() = tryAsk(TdApi.GetRecentStickers(false))?.stickers?.map { Tg.stickerUi(it) }.orEmpty()
    suspend fun favorite() = tryAsk(TdApi.GetFavoriteStickers())?.stickers?.map { Tg.stickerUi(it) }.orEmpty()
    suspend fun sets() = tryAsk(TdApi.GetInstalledStickerSets(TdApi.StickerTypeRegular()))?.sets?.map { s -> SetUi(s.id, s.title, s.covers.firstOrNull()?.let { Tg.stickerUi(it) }) }.orEmpty()
    suspend fun set(id: Long) = tryAsk(TdApi.GetStickerSet(id))?.stickers?.map { Tg.stickerUi(it) }.orEmpty()
    suspend fun gifs() = tryAsk(TdApi.GetSavedAnimations())?.animations?.map { a -> GifUi(a.animation.id, Tg.pic(a.animation)?.path, Tg.pic(a.thumbnail?.file, a.minithumbnail, a.width, a.height), a.width, a.height, a.duration) }.orEmpty()
    fun favorite(fileId: Int, on: Boolean) = Tg.run(f = if (on) TdApi.AddFavoriteSticker(TdApi.InputFileId(fileId)) else TdApi.RemoveFavoriteSticker(TdApi.InputFileId(fileId)))

    // ------------------------------------------------------------ account

    suspend fun me(): MeUi? { val u = tryAsk(TdApi.GetMe()) ?: return null; return MeUi(u.id, u.firstName, u.lastName, "+" + u.phoneNumber, u.usernames?.editableUsername.orEmpty(), tryAsk(TdApi.GetUserFullInfo(u.id))?.bio?.text.orEmpty(), Tg.pic(u.profilePhoto?.big, u.profilePhoto?.minithumbnail)) }
    suspend fun saveMe(old: MeUi, first: String, last: String, bio: String, username: String) {
        if (first != old.first || last != old.last) Tg.ask(TdApi.SetName(first.trim(), last.trim())); if (bio != old.bio) Tg.ask(TdApi.SetBio(bio.trim())); if (username != old.username) Tg.ask(TdApi.SetUsername(username.trim().removePrefix("@"))) }
    suspend fun setPhoto(f: File) { Tg.ask(TdApi.SetProfilePhoto(TdApi.InputChatPhotoStatic(TdApi.InputFileLocal(f.path)), false)) }

    /** Privacy rows: title, explanation and the TDLib setting. */
    val privacy: List<Triple<String, String, () -> TdApi.UserPrivacySetting>> = listOf(
        Triple("Номер телефона", "Кто видит твой номер", { TdApi.UserPrivacySettingShowPhoneNumber() }), Triple("Время захода", "Кто видит, когда ты был в сети", { TdApi.UserPrivacySettingShowStatus() }),
        Triple("Фото профиля", "Кто видит твои фото", { TdApi.UserPrivacySettingShowProfilePhoto() }), Triple("О себе", "Кто видит твоё описание", { TdApi.UserPrivacySettingShowBio() }),
        Triple("День рождения", "Кто видит дату", { TdApi.UserPrivacySettingShowBirthdate() }), Triple("Пересылка", "Кто может перейти к тебе из пересланных сообщений", { TdApi.UserPrivacySettingShowLinkInForwardedMessages() }),
        Triple("Звонки", "Кто может тебе звонить", { TdApi.UserPrivacySettingAllowCalls() }), Triple("Приглашения", "Кто может добавлять тебя в группы и каналы", { TdApi.UserPrivacySettingAllowChatInvites() }),
        Triple("Поиск по номеру", "Кто может найти тебя по номеру", { TdApi.UserPrivacySettingAllowFindingByPhoneNumber() }), Triple("Голосовые и кружки", "Кто может их присылать. Менять может только Premium", { TdApi.UserPrivacySettingAllowPrivateVoiceAndVideoNoteMessages() }))
    val levels = listOf("Все", "Контакты", "Никто")
    fun canHide(i: Int) = privacy[i].third() !is TdApi.UserPrivacySettingAllowFindingByPhoneNumber
    private suspend fun rules(i: Int) = tryAsk(TdApi.GetUserPrivacySettingRules(privacy[i].third()))?.rules
    /** Level and the number of personal exceptions. */
    suspend fun privacyOf(i: Int): Pair<Int, Int>? { val r = rules(i) ?: return null
        val n = r.sumOf { when (it) { is TdApi.UserPrivacySettingRuleAllowUsers -> it.userIds.size; is TdApi.UserPrivacySettingRuleRestrictUsers -> it.userIds.size; is TdApi.UserPrivacySettingRuleAllowChatMembers -> it.chatIds.size; is TdApi.UserPrivacySettingRuleRestrictChatMembers -> it.chatIds.size; else -> 0 } }
        return (if (r.any { it is TdApi.UserPrivacySettingRuleAllowAll }) 0 else if (r.any { it is TdApi.UserPrivacySettingRuleAllowContacts }) 1 else 2) to n }
    /** Changes the general level and keeps the exceptions the person has set up elsewhere. */
    suspend fun setPrivacy(i: Int, level: Int) {
        val keep = rules(i).orEmpty().filter { it !is TdApi.UserPrivacySettingRuleAllowAll && it !is TdApi.UserPrivacySettingRuleAllowContacts && it !is TdApi.UserPrivacySettingRuleRestrictAll && it !is TdApi.UserPrivacySettingRuleRestrictContacts }
        val base: List<TdApi.UserPrivacySettingRule> = when (level) { 0 -> listOf(TdApi.UserPrivacySettingRuleAllowAll()); 1 -> listOf(TdApi.UserPrivacySettingRuleAllowContacts(), TdApi.UserPrivacySettingRuleRestrictAll()); else -> listOf(TdApi.UserPrivacySettingRuleRestrictAll()) }
        Tg.ask(TdApi.SetUserPrivacySettingRules(privacy[i].third(), TdApi.UserPrivacySettingRules((keep + base).toTypedArray()))) }

    suspend fun blocked(): List<MemberUi> = tryAsk(TdApi.GetBlockedMessageSenders(TdApi.BlockListMain(), 0, 100))?.senders?.mapNotNull { s -> (s as? TdApi.MessageSenderUser)?.userId?.let { id -> val u = Tg.rawUser(id) ?: tryAsk(TdApi.GetUser(id)); u?.let { MemberUi(id, Tg.nameOf(id), TextOf.status(it.status), Tg.pic(it.profilePhoto?.small, it.profilePhoto?.minithumbnail), null, false) } } }.orEmpty()

    suspend fun sessions(): List<SessionUi> = tryAsk(TdApi.GetActiveSessions())?.sessions?.map { s -> SessionUi(s.id, (s.applicationName + " " + s.applicationVersion).trim(), (s.deviceModel + ", " + s.platform + " " + s.systemVersion).trim(), s.location, if (s.isCurrent) "сейчас" else TextOf.shortDate(s.lastActiveDate), s.isCurrent) }.orEmpty()
    suspend fun endSession(id: Long) { Tg.ask(TdApi.TerminateSession(id)) }
    suspend fun endOthers() { Tg.ask(TdApi.TerminateAllOtherSessions()) }

    /** Size of downloaded files and of the message database, in bytes. */
    suspend fun storage(): Pair<Long, Long> = tryAsk(TdApi.GetStorageStatisticsFast())?.let { it.filesSize to it.databaseSize } ?: (0L to 0L)
    suspend fun clearFiles() { Tg.ask(TdApi.OptimizeStorage().apply { size = 0; ttl = 0; count = 0; immunityDelay = 0; chatLimit = 0 }) }

    private fun scopeOf(k: Kind): TdApi.NotificationSettingsScope = when (k) { Kind.Channel -> TdApi.NotificationSettingsScopeChannelChats(); Kind.Group -> TdApi.NotificationSettingsScopeGroupChats(); else -> TdApi.NotificationSettingsScopePrivateChats() }
    suspend fun setScope(k: Kind, on: Boolean) { val s = Tg.ask(TdApi.GetScopeNotificationSettings(scopeOf(k))); s.muteFor = if (on) 0 else Int.MAX_VALUE; Tg.ask(TdApi.SetScopeNotificationSettings(scopeOf(k), s)) }

    // ------------------------------------------------------------ folders

    data class FolderEdit(val id: Int = 0, val name: String = "", val contacts: Boolean = false, val others: Boolean = false, val groups: Boolean = false, val channels: Boolean = false, val bots: Boolean = false, val noMuted: Boolean = false, val noRead: Boolean = false, val chats: List<Long> = emptyList())
    private val raw = HashMap<Int, TdApi.ChatFolder>()
    private fun edit(id: Int, f: TdApi.ChatFolder) = FolderEdit(id, f.name.text.text, f.includeContacts, f.includeNonContacts, f.includeGroups, f.includeChannels, f.includeBots, f.excludeMuted, f.excludeRead, (f.pinnedChatIds + f.includedChatIds).toList())
    suspend fun folder(id: Int): FolderEdit? = tryAsk(TdApi.GetChatFolder(id))?.let { raw[id] = it; edit(id, it) }
    suspend fun ideas(): List<Pair<FolderEdit, String>> = tryAsk(TdApi.GetRecommendedChatFolders())?.chatFolders?.map { edit(0, it.folder) to it.description }.orEmpty()
    suspend fun saveFolder(e: FolderEdit) {
        val f = (raw[e.id] ?: TdApi.ChatFolder().apply { colorId = -1; excludeArchived = true; excludedChatIds = LongArray(0); pinnedChatIds = LongArray(0) }).apply {
            name = TdApi.ChatFolderName(TdApi.FormattedText(e.name.trim(), emptyArray()), false); includeContacts = e.contacts; includeNonContacts = e.others; includeGroups = e.groups; includeChannels = e.channels; includeBots = e.bots; excludeMuted = e.noMuted; excludeRead = e.noRead
            pinnedChatIds = pinnedChatIds.filter { it in e.chats }.toLongArray(); includedChatIds = e.chats.filter { it !in pinnedChatIds }.toLongArray() }
        if (e.id == 0) Tg.ask(TdApi.CreateChatFolder(f)) else Tg.ask(TdApi.EditChatFolder(e.id, f)); raw.remove(e.id) }
    fun deleteFolder(id: Int) = Tg.run(f = TdApi.DeleteChatFolder(id, LongArray(0)))
}

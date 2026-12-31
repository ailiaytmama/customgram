package app.customgram.core

import app.customgram.ui.tr
import org.drinkless.tdlib.TdApi
import java.io.File

/** Profiles, stickers, topics and account settings. */
object More {
    private suspend fun <T : TdApi.Object> tryAsk(f: TdApi.Function<T>): T? = runCatching { Tg.ask(f) }.getOrNull()
    private fun link(name: String) = if (name.isBlank()) "" else "https://t.me/${name}"

    // ------------------------------------------------------------ profile

    /** Screens can be drawn without a connection when a test fills this in. */
    internal var sample: ((Long) -> ProfileUi)? = null
    suspend fun profile(chatId: Long): ProfileUi? { sample?.let { return it(chatId) }
        val c = Tg.rawChat(chatId) ?: tryAsk(TdApi.GetChat(chatId)) ?: return null; val row = Tg.row(chatId) ?: return null
        var phone = ""; var name = ""; var about = ""; var user = 0L; var blocked = false; var leave = false; var members = false; var invite = ""
        when (val t = c.type) {
            is TdApi.ChatTypePrivate -> { user = t.userId; val u = Tg.rawUser(user); phone = u?.phoneNumber.orEmpty(); name = u?.usernames?.activeUsernames?.firstOrNull().orEmpty(); tryAsk(TdApi.GetUserFullInfo(user))?.let { about = it.bio?.text ?: it.botInfo?.shortDescription.orEmpty(); blocked = it.blockList != null } }
            is TdApi.ChatTypeSupergroup -> { val s = Tg.rawSuper(t.supergroupId); name = s?.usernames?.activeUsernames?.firstOrNull().orEmpty(); leave = s?.status !is TdApi.ChatMemberStatusLeft; tryAsk(TdApi.GetSupergroupFullInfo(t.supergroupId))?.let { about = it.description; members = it.canGetMembers; invite = it.inviteLink?.inviteLink.orEmpty() } }
            is TdApi.ChatTypeBasicGroup -> { leave = true; members = true; tryAsk(TdApi.GetBasicGroupFullInfo(t.basicGroupId))?.let { about = it.description; invite = it.inviteLink?.inviteLink.orEmpty() } }
            else -> {}
        }
        val me = user != 0L && user == Tg.meId(); val u = if (user != 0L) Tg.rawUser(user) else null; val full = if (user != 0L) tryAsk(TdApi.GetUserFullInfo(user)) else null; val (badge, mark, ring) = Tg.markOf(chatId); val own = if (me && u != null) Tg.userMark(u) else null
        val songs = if (user != 0L) tryAsk(TdApi.GetUserProfileAudios(user, 0, 1))?.audios?.firstOrNull()?.let { Tg.song(it, it.audio.id.toLong()) } else null; val gifts = full?.giftCount ?: (c.type as? TdApi.ChatTypeSupergroup)?.let { tryAsk(TdApi.GetSupergroupFullInfo(it.supergroupId))?.giftCount } ?: 0
        if (me && u != null) return ProfileUi(chatId, user, Tg.nameOf(user), TextOf.status(u.status), Kind.Person, Tg.pic(u.profilePhoto?.small, u.profilePhoto?.minithumbnail), Tg.pic(u.profilePhoto?.big, u.profilePhoto?.minithumbnail), "+${phone}", name, about, link(name), false, false, false, false, own!!.first, own.second, u.profileBackgroundCustomEmojiId, colors(u.profileAccentColorId), gifts, full?.hasPostedToProfileStories == true, born(full?.birthdate), songs, ring, true)
        return ProfileUi(chatId, user, row.title, Tg.statusFor(chatId), row.kind, row.pic, if (row.kind == Kind.Saved) null else Tg.pic(c.photo?.big, c.photo?.minithumbnail), if (phone.isBlank()) "" else "+${phone}", name, about, link(name).ifBlank { invite }, Tg.isMuted(chatId), blocked, leave, members,
            badge, mark, c.profileBackgroundCustomEmojiId, colors(c.profileAccentColorId), gifts, full?.hasPostedToProfileStories == true || c.type is TdApi.ChatTypeSupergroup, born(full?.birthdate), songs, ring)
    }

    internal val accents = HashMap<Int, List<Int>>()
    private fun colors(id: Int) = accents[id].orEmpty()
    private fun born(b: TdApi.Birthdate?): String { if (b == null || b.day == 0) return ""; val m = listOf(tr("января"), tr("февраля"), tr("марта"), tr("апреля"), tr("мая"), tr("июня"), tr("июля"), tr("августа"), tr("сентября"), tr("октября"), tr("ноября"), tr("декабря"))[(b.month - 1).coerceIn(0, 11)]; return "${b.day} ${m}" + if (b.year > 0) " ${b.year}" else "" }
    private fun hex(c: Int) = c or (0xFF shl 24)
    suspend fun gifts(chatId: Long, user: Long, from: String): Pair<List<GiftUi>, String> { val who: TdApi.MessageSender = if (user != 0L) TdApi.MessageSenderUser(user) else TdApi.MessageSenderChat(chatId)
        val r = tryAsk(TdApi.GetReceivedGifts().apply { ownerId = who; excludeUnsaved = user != Tg.meId(); offset = from; limit = 60 }) ?: return emptyList<GiftUi>() to ""
        return r.gifts.mapNotNull { x -> val by = (x.senderId as? TdApi.MessageSenderUser)?.userId?.let { Tg.nameOf(it) }; when (val g = x.gift) {
            is TdApi.SentGiftRegular -> GiftUi(x.receivedGiftId.ifBlank { "r${g.gift.id}${x.date}" }, Tg.stickerUi(g.gift.sticker), tr("Подарок"), by?.let { tr("от {0}", it) } ?: "", g.gift.starCount, rows = listOfNotNull(by?.let { tr("От кого") to it }, tr("Когда") to TextOf.day(x.date), tr("Цена") to "${g.gift.starCount} ★"), text = x.text?.text.orEmpty(), pinned = x.isPinned)
            is TdApi.SentGiftUpgraded -> g.gift.let { u -> val b = u.backdrop.colors; GiftUi(x.receivedGiftId.ifBlank { u.name }, Tg.stickerUi(u.model.sticker), u.title, "№ ${u.number}", 0, hex(b.centerColor), hex(b.edgeColor), hex(b.textColor), Tg.stickerUi(u.symbol.sticker), listOfNotNull(tr("Модель") to u.model.name, tr("Узор") to u.symbol.name, tr("Фон") to u.backdrop.name, tr("Выпущено") to tr("{0} из {1}", u.totalUpgradedCount, u.maxUpgradedCount), by?.let { tr("От кого") to it }), x.text?.text.orEmpty(), x.isPinned) }
            else -> null } } to r.nextOffset }
    suspend fun songs(user: Long, from: Int = 0): List<Song> = tryAsk(TdApi.GetUserProfileAudios(user, from, 100))?.audios?.map { Tg.song(it, it.audio.id.toLong()) }.orEmpty()
    suspend fun keepSong(s: Song, on: Boolean) { Tg.ask(if (on) TdApi.AddProfileAudio(TdApi.InputAudio().apply { audio = TdApi.InputFileId(s.fileId); duration = s.seconds; title = s.title; performer = s.artist }) else TdApi.RemoveProfileAudio(s.fileId)); Tg.toast.value = if (on) tr("Трек теперь в твоём профиле") else tr("Трек убран из профиля") }
    suspend fun common(user: Long): List<ChatUi> = tryAsk(TdApi.GetGroupsInCommon(user, 0, 100))?.chatIds?.toList()?.mapNotNull { Tg.row(it) }.orEmpty()
    suspend fun setStatus(emoji: Long) { Tg.ask(TdApi.SetEmojiStatus(if (emoji == 0L) null else TdApi.EmojiStatus(TdApi.EmojiStatusTypeCustomEmoji(emoji), 0))) }

    // ------------------------------------------------------------ custom emoji

    suspend fun emojiSets() = tryAsk(TdApi.GetInstalledStickerSets(TdApi.StickerTypeCustomEmoji()))?.sets?.map { s -> SetUi(s.id, s.title, s.covers.firstOrNull()?.let { Tg.stickerUi(it) }) }.orEmpty()
    suspend fun emojiIdeas() = tryAsk(TdApi.GetTrendingStickerSets(TdApi.StickerTypeCustomEmoji(), 0, 20))?.sets?.map { s -> SetUi(s.id, s.title, s.covers.firstOrNull()?.let { Tg.stickerUi(it) }) }.orEmpty()
    suspend fun addSet(id: Long) = Tg.ask(TdApi.ChangeStickerSet(id, true, false))
    suspend fun statuses(): List<Long> = (tryAsk(TdApi.GetRecentEmojiStatuses())?.emojiStatuses?.mapNotNull { (it.type as? TdApi.EmojiStatusTypeCustomEmoji)?.customEmojiId }.orEmpty() + tryAsk(TdApi.GetThemedEmojiStatuses())?.customEmojiIds?.toList().orEmpty()).distinct()
    /** Ordinary emoji by a word, for example «кот». */
    suspend fun findEmoji(q: String): List<String> = tryAsk(TdApi.SearchEmojis(q, arrayOf("ru", "en")))?.emojiKeywords?.map { it.emoji }?.distinct().orEmpty()

    // ------------------------------------------------------------ stories

    private val seenStories = HashSet<Pair<Long, Int>>()
    fun story(s: TdApi.Story): StoryUi { val video = s.content as? TdApi.StoryContentVideo; val i = s.interactionInfo; val t = s.posterChatId == Tg.meId()
        val p = s.privacySettings; val who = when (p) { is TdApi.StoryPrivacySettingsContacts -> tr("Контакты"); is TdApi.StoryPrivacySettingsCloseFriends -> tr("Близкие друзья"); is TdApi.StoryPrivacySettingsSelectedUsers -> tr("Выбранные люди"); else -> if (s.isVisibleOnlyForSelf) tr("Только ты") else tr("Все") }
        return StoryUi(s.posterChatId, s.id, TextOf.shortDate(s.date), (s.content as? TdApi.StoryContentPhoto)?.photo?.let { Tg.photoOf(it) }, video?.video?.let { v -> Body.Video(v.video.id, Tg.pic(v.video)?.path, v.video.size, v.duration.toInt(), Tg.pic(v.thumbnail?.file, v.minithumbnail, v.width, v.height), v.width, v.height, "story.mp4", "video/mp4", gif = v.isAnimation) },
            s.caption?.text.orEmpty(), i?.viewCount ?: 0, i?.reactionCount ?: 0, s.chosenReactionType != null, t, s.canBeReplied, who, s.isPostedToChatPage, s.canBeDeleted) }
    /** Active stories of a chat and the index to start from. */
    internal var demoStories: List<StoryUi>? = null
    suspend fun activeStories(chat: Long): Pair<List<StoryUi>, Int> { demoStories?.let { return it to 0 }; var (ids, read) = Tg.storiesOf(chat); if (ids.isEmpty()) tryAsk(TdApi.GetChatActiveStories(chat))?.let { s -> ids = s.stories.filter { !it.isLive }.map { it.storyId }; read = s.maxReadStoryId }
        val l = ids.mapNotNull { tryAsk(TdApi.GetStory(chat, it, false)) }.map { story(it) }; return l to l.indexOfFirst { it.id > read }.coerceAtLeast(0) }
    suspend fun pageStories(chat: Long, from: Int, archive: Boolean = false): List<StoryUi> = tryAsk(if (archive) TdApi.GetChatArchivedStories(chat, from, 60) else TdApi.GetChatPostedToChatPageStories(chat, from, 60))?.stories?.map { story(it) }.orEmpty()
    fun openStory(chat: Long, id: Int) = Tg.run(true, TdApi.OpenStory(chat, id))
    fun closeStory(chat: Long, id: Int) = Tg.run(true, TdApi.CloseStory(chat, id))
    fun likeStory(chat: Long, id: Int, on: Boolean) = Tg.run(f = TdApi.SetStoryReaction(chat, id, if (on) TdApi.ReactionTypeEmoji("❤") else null, true))
    fun dropStory(chat: Long, id: Int) = Tg.run(f = TdApi.DeleteStory(chat, id))
    fun keepStory(chat: Long, id: Int, on: Boolean) = Tg.run(f = TdApi.ToggleStoryIsPostedToChatPage(chat, id, on))
    fun answerStory(chat: Long, id: Int, text: String) { Tg.run(f = TdApi.SendMessage().apply { chatId = chat; replyTo = TdApi.InputMessageReplyToStory(chat, id); inputMessageContent = TdApi.InputMessageText().apply { this.text = TdApi.FormattedText(text.trim(), emptyArray()) } }); Tg.toast.value = tr("Ответ отправлен") }
    suspend fun viewers(id: Int): List<Pair<MemberUi, Boolean>> = tryAsk(TdApi.GetStoryInteractions(id, "", false, false, true, "", 100))?.interactions?.mapNotNull { x -> val u = (x.actorId as? TdApi.MessageSenderUser)?.userId ?: return@mapNotNull null; val raw = Tg.rawUser(u) ?: tryAsk(TdApi.GetUser(u)) ?: return@mapNotNull null
        MemberUi(u, Tg.nameOf(u), TextOf.shortDate(x.interactionDate), Tg.pic(raw.profilePhoto?.small, raw.profilePhoto?.minithumbnail), null, false) to ((x.type as? TdApi.StoryInteractionTypeView)?.chosenReactionType != null) }.orEmpty()

    enum class Who(val raw: String) { All("Все"), Contacts("Контакты"), Close("Близкие друзья"), Some("Выбранные люди"); val title get() = app.customgram.ui.tr(raw) }
    /** Null when a story can be posted now, otherwise the reason it cannot. */
    suspend fun storyBlock(): String? = when (val r = tryAsk(TdApi.CanPostStory(Tg.meId()))) { is TdApi.CanPostStoryResultPremiumNeeded -> tr("Telegram разрешает тебе выкладывать истории только с Premium"); is TdApi.CanPostStoryResultActiveStoryLimitExceeded -> tr("Уже опубликовано столько историй, сколько разрешает Telegram. Удали одну или дождись, пока она исчезнет"); is TdApi.CanPostStoryResultWeeklyLimitExceeded -> tr("Недельный лимит историй исчерпан"); is TdApi.CanPostStoryResultMonthlyLimitExceeded -> tr("Месячный лимит историй исчерпан"); is TdApi.CanPostStoryResultLiveStoryIsActive -> tr("Сначала заверши прямой эфир"); else -> null }
    suspend fun postStory(f: File, video: Boolean, seconds: Double, cover: Double, silent: Boolean, text: String, hours: Int, who: Who, people: List<Long>, keep: Boolean, protect: Boolean) {
        val c: TdApi.InputStoryContent = if (video) TdApi.InputStoryContentVideo(TdApi.InputFileLocal(f.path), IntArray(0), seconds.coerceAtMost(60.0), cover, silent) else TdApi.InputStoryContentPhoto(TdApi.InputFileLocal(f.path), IntArray(0)); val ids = people.toLongArray()
        val p: TdApi.StoryPrivacySettings = when (who) { Who.All -> TdApi.StoryPrivacySettingsEveryone(ids); Who.Contacts -> TdApi.StoryPrivacySettingsContacts(ids); Who.Close -> TdApi.StoryPrivacySettingsCloseFriends(); Who.Some -> TdApi.StoryPrivacySettingsSelectedUsers(ids) }
        val chat = Tg.ask(TdApi.CreatePrivateChat(Tg.meId(), false)).id
        Tg.ask(TdApi.PostStory().apply { chatId = chat; content = c; caption = TdApi.FormattedText(text.trim(), emptyArray()); privacySettings = p; albumIds = IntArray(0); activePeriod = hours * 3600; isPostedToChatPage = keep; protectContent = protect }) }

    /** Theme behind a t.me/addtheme link: a file for Android, or colours. */
    suspend fun themeLink(url: String): Pair<Song?, IntArray?> { val t = Tg.ask(TdApi.GetLinkPreview(TdApi.FormattedText(url, emptyArray()), null)).type as? TdApi.LinkPreviewTypeTheme ?: throw TdError(0, tr("По этой ссылке темы нет."))
        val d = t.documents.firstOrNull { it.mimeType.contains("android") || it.fileName.endsWith("attheme") } ?: t.documents.firstOrNull { it.fileName.endsWith("tdesktop-theme") || it.mimeType.contains("tdesktop") }
        if (d != null) return Song(0, d.document.id, Tg.pic(d.document)?.path, d.document.size, Track.Music, d.fileName.ifBlank { if (d.mimeType.contains("tdesktop")) "theme.tdesktop-theme" else "theme.attheme" }, "", 0) to null
        val s = t.settings ?: throw TdError(0, tr("Telegram не отдал файл этой темы.")); val fill = when (val f = s.outgoingMessageFill) { is TdApi.BackgroundFillSolid -> intArrayOf(f.color, f.color); is TdApi.BackgroundFillGradient -> intArrayOf(f.topColor, f.bottomColor); is TdApi.BackgroundFillFreeformGradient -> intArrayOf(f.colors.first(), f.colors.last()); else -> intArrayOf(s.accentColor, s.accentColor) }
        val bg = when (val b = s.background?.type) { is TdApi.BackgroundTypePattern -> b.fill; is TdApi.BackgroundTypeFill -> b.fill; else -> null }.let { f -> when (f) { is TdApi.BackgroundFillSolid -> intArrayOf(f.color); is TdApi.BackgroundFillGradient -> intArrayOf(f.topColor, f.bottomColor); is TdApi.BackgroundFillFreeformGradient -> f.colors; else -> IntArray(0) } }
        val dark = s.baseTheme !is TdApi.BuiltInThemeClassic && s.baseTheme !is TdApi.BuiltInThemeDay; return null to (intArrayOf(if (dark) 1 else 0, s.accentColor) + fill + bg) }

    private fun member(m: TdApi.ChatMember): MemberUi? { val id = (m.memberId as? TdApi.MessageSenderUser)?.userId ?: return null; val u = Tg.rawUser(id) ?: return null
        return MemberUi(id, Tg.nameOf(id), TextOf.status(u.status), Tg.pic(u.profilePhoto?.small, u.profilePhoto?.minithumbnail), when (m.status) { is TdApi.ChatMemberStatusCreator -> tr("владелец"); is TdApi.ChatMemberStatusAdministrator -> tr("админ"); else -> null }, u.status is TdApi.UserStatusOnline) }
    suspend fun members(chatId: Long): List<MemberUi> = when (val t = Tg.rawChat(chatId)?.type) {
        is TdApi.ChatTypeSupergroup -> tryAsk(TdApi.GetSupergroupMembers(t.supergroupId, TdApi.SupergroupMembersFilterRecent(), 0, 200))?.members
        is TdApi.ChatTypeBasicGroup -> tryAsk(TdApi.GetBasicGroupFullInfo(t.basicGroupId))?.members
        else -> null }?.mapNotNull { member(it) }?.sortedWith(compareByDescending<MemberUi> { it.role == tr("владелец") }.thenByDescending { it.role != null }.thenByDescending { it.online }).orEmpty()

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

    suspend fun me(): MeUi? { val u = tryAsk(TdApi.GetMe()) ?: return null; return MeUi(u.id, u.firstName, u.lastName, "+" + u.phoneNumber, u.usernames?.editableUsername.orEmpty(), tryAsk(TdApi.GetUserFullInfo(u.id))?.bio?.text.orEmpty(), Tg.pic(u.profilePhoto?.big, u.profilePhoto?.minithumbnail), Tg.userMark(u).first, u.isPremium) }
    suspend fun saveMe(old: MeUi, first: String, last: String, bio: String, username: String) {
        if (first != old.first || last != old.last) Tg.ask(TdApi.SetName(first.trim(), last.trim())); if (bio != old.bio) Tg.ask(TdApi.SetBio(bio.trim())); if (username != old.username) Tg.ask(TdApi.SetUsername(username.trim().removePrefix("@"))) }
    suspend fun setPhoto(f: File) { Tg.ask(TdApi.SetProfilePhoto(TdApi.InputChatPhotoStatic(TdApi.InputFileLocal(f.path)), false)) }

    /** Privacy rows: title, explanation and the TDLib setting. */
    val privacy: List<Triple<String, String, () -> TdApi.UserPrivacySetting>> get() = listOf(
        Triple(tr("Номер телефона"), tr("Кто видит твой номер"), { TdApi.UserPrivacySettingShowPhoneNumber() }), Triple(tr("Время захода"), tr("Кто видит, когда ты был в сети"), { TdApi.UserPrivacySettingShowStatus() }),
        Triple(tr("Фото профиля"), tr("Кто видит твои фото"), { TdApi.UserPrivacySettingShowProfilePhoto() }), Triple(tr("О себе"), tr("Кто видит твоё описание"), { TdApi.UserPrivacySettingShowBio() }),
        Triple(tr("День рождения"), tr("Кто видит дату"), { TdApi.UserPrivacySettingShowBirthdate() }), Triple(tr("Пересылка"), tr("Кто может перейти к тебе из пересланных сообщений"), { TdApi.UserPrivacySettingShowLinkInForwardedMessages() }),
        Triple(tr("Звонки"), tr("Кто может тебе звонить"), { TdApi.UserPrivacySettingAllowCalls() }), Triple(tr("Приглашения"), tr("Кто может добавлять тебя в группы и каналы"), { TdApi.UserPrivacySettingAllowChatInvites() }),
        Triple(tr("Поиск по номеру"), tr("Кто может найти тебя по номеру"), { TdApi.UserPrivacySettingAllowFindingByPhoneNumber() }), Triple(tr("Голосовые и кружки"), tr("Кто может их присылать. Менять может только Premium"), { TdApi.UserPrivacySettingAllowPrivateVoiceAndVideoNoteMessages() }))
    val levels get() = listOf(tr("Все"), tr("Контакты"), tr("Никто"))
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

    suspend fun sessions(): List<SessionUi> = tryAsk(TdApi.GetActiveSessions())?.sessions?.map { s -> SessionUi(s.id, (s.applicationName + " " + s.applicationVersion).trim(), (s.deviceModel + ", " + s.platform + " " + s.systemVersion).trim(), s.location, if (s.isCurrent) tr("сейчас") else TextOf.shortDate(s.lastActiveDate), s.isCurrent) }.orEmpty()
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

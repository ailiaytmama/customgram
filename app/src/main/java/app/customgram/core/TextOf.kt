package app.customgram.core

import org.drinkless.tdlib.TdApi
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Turns TDLib objects into short Russian text. */
object TextOf {
    class Rich(val text: String, val spans: List<Span>)
    private val ru = Locale("ru")
    private fun f(p: String, sec: Int) = SimpleDateFormat(p, ru).format(Date(sec * 1000L))
    fun time(sec: Int) = f("HH:mm", sec)
    private fun daysAgo(sec: Int): Int {
        fun day(ms: Long) = Calendar.getInstance().run { timeInMillis = ms; (timeInMillis + timeZone.getOffset(timeInMillis)) / 86_400_000L }
        return (day(System.currentTimeMillis()) - day(sec * 1000L)).toInt()
    }
    fun shortDate(sec: Int): String { val d = daysAgo(sec); return when { d <= 0 -> time(sec); d == 1 -> "вчера"; d < 7 -> f("EE", sec); d < 330 -> f("d MMM", sec).trimEnd('.'); else -> f("dd.MM.yy", sec) } }
    fun day(sec: Int): String { val d = daysAgo(sec); return when { d <= 0 -> "Сегодня"; d == 1 -> "Вчера"; d < 330 -> f("d MMMM", sec); else -> f("d MMMM yyyy", sec) } }
    fun duration(s: Int) = "%d:%02d".format(s / 60, s % 60)
    fun size(b: Long) = when { b >= 1 shl 30 -> "%.1f ГБ".format(ru, b / 1073741824f); b >= 1 shl 20 -> "%.1f МБ".format(ru, b / 1048576f); else -> "${maxOf(1, b / 1024)} КБ" }
    fun plural(n: Int, w: List<String>) = when { n % 100 in 11..14 -> w[2]; n % 10 == 1 -> w[0]; n % 10 in 2..4 -> w[1]; else -> w[2] }
    fun count(n: Int, w: List<String>) = "%,d".format(ru, n).replace(',', ' ') + " " + plural(n, w)

    fun status(s: TdApi.UserStatus?) = when (s) {
        is TdApi.UserStatusOnline -> "в сети"
        is TdApi.UserStatusOffline -> daysAgo(s.wasOnline).let { d -> when { s.wasOnline == 0 -> "не в сети"; d <= 0 -> "в сети сегодня в " + time(s.wasOnline); d == 1 -> "в сети вчера в " + time(s.wasOnline); else -> "в сети " + f("d MMMM", s.wasOnline) } }
        is TdApi.UserStatusRecently -> "в сети недавно"
        is TdApi.UserStatusLastWeek -> "в сети на этой неделе"
        is TdApi.UserStatusLastMonth -> "в сети в этом месяце"
        else -> "не в сети"
    }

    private fun rich(t: TdApi.FormattedText?): Rich {
        if (t == null) return Rich("", emptyList())
        return Rich(t.text, t.entities.mapNotNull { e ->
            val s = e.offset; val n = (e.offset + e.length).coerceAtMost(t.text.length); if (s >= n) return@mapNotNull null
            val sub = t.text.substring(s, n)
            when (val k = e.type) {
                is TdApi.TextEntityTypeBold -> Span(s, n, "b"); is TdApi.TextEntityTypeItalic -> Span(s, n, "i")
                is TdApi.TextEntityTypeUnderline -> Span(s, n, "u"); is TdApi.TextEntityTypeStrikethrough -> Span(s, n, "s")
                is TdApi.TextEntityTypeCode, is TdApi.TextEntityTypePre, is TdApi.TextEntityTypePreCode -> Span(s, n, "code")
                is TdApi.TextEntityTypeSpoiler -> Span(s, n, "spoiler")
                is TdApi.TextEntityTypeUrl -> Span(s, n, "a", if ("://" in sub) sub else "https://$sub")
                is TdApi.TextEntityTypeTextUrl -> Span(s, n, "a", k.url)
                is TdApi.TextEntityTypeEmailAddress -> Span(s, n, "a", "mailto:$sub")
                is TdApi.TextEntityTypePhoneNumber -> Span(s, n, "a", "tel:$sub")
                is TdApi.TextEntityTypeMention -> Span(s, n, "a", "https://t.me/" + sub.removePrefix("@"))
                is TdApi.TextEntityTypeHashtag -> Span(s, n, "tag")
                else -> null
            }
        })
    }

    fun body(c: TdApi.MessageContent): Rich = when (c) {
        is TdApi.MessageText -> rich(c.text)
        is TdApi.MessagePhoto -> rich(c.caption); is TdApi.MessageVideo -> rich(c.caption); is TdApi.MessageAnimation -> rich(c.caption)
        is TdApi.MessageDocument -> rich(c.caption); is TdApi.MessageAudio -> rich(c.caption); is TdApi.MessageVoiceNote -> rich(c.caption)
        is TdApi.MessageSticker, is TdApi.MessageAnimatedEmoji, is TdApi.MessageVideoNote -> Rich("", emptyList())
        is TdApi.MessagePoll -> Rich("Опрос: " + c.poll.question.text + c.poll.options.joinToString("") { "\n· ${it.text.text} — ${it.votePercentage}%" }, emptyList())
        is TdApi.MessageLocation -> "https://maps.google.com/?q=${c.location.latitude},${c.location.longitude}".let { Rich("Геопозиция\n$it", listOf(Span(11, 11 + it.length, "a", it))) }
        is TdApi.MessageContact -> Rich("Контакт: ${c.contact.firstName} ${c.contact.lastName}\n${c.contact.phoneNumber}", emptyList())
        is TdApi.MessageDice -> Rich("${c.emoji} ${c.value}", emptyList())
        is TdApi.MessageRichMessage -> Rich(blocks(c.message).ifBlank { "Сообщение пока не поддерживается" }, emptyList())
        else -> Rich("Этот тип сообщения пока не поддерживается", emptyList())
    }

    private fun blocks(m: TdApi.RichMessage) = m.blocks.joinToString("\n") { b -> when (b) { is TdApi.PageBlockParagraph -> flat(b.text); else -> "" } }.trim()
    private fun flat(t: TdApi.RichText?): String = when (t) {
        is TdApi.RichTextPlain -> t.text; is TdApi.RichTexts -> t.texts.joinToString("") { flat(it) }; is TdApi.RichTextBold -> flat(t.text); is TdApi.RichTextItalic -> flat(t.text); is TdApi.RichTextUrl -> flat(t.text); else -> "" }

    /** Text of a service message, or null for an ordinary one. */
    fun service(c: TdApi.MessageContent, who: (Long) -> String): String? = when (c) {
        is TdApi.MessageChatAddMembers -> "В группе: " + c.memberUserIds.joinToString { who(it) }
        is TdApi.MessageChatJoinByLink -> "Новый участник по ссылке"
        is TdApi.MessageChatJoinByRequest -> "Заявка на вступление принята"
        is TdApi.MessageChatDeleteMember -> "Группу покидает " + who(c.userId)
        is TdApi.MessageChatChangeTitle -> "Новое название: ${c.title}"
        is TdApi.MessageChatChangePhoto -> "Новое фото группы"
        is TdApi.MessageBasicGroupChatCreate -> "Создана группа «${c.title}»"
        is TdApi.MessageSupergroupChatCreate -> "Создан чат «${c.title}»"
        is TdApi.MessagePinMessage -> "Закреплено сообщение"
        is TdApi.MessageContactRegistered -> "Теперь в Telegram"
        is TdApi.MessageCall -> (if (c.isVideo) "Видеозвонок" else "Звонок") + if (c.duration > 0) ", " + duration(c.duration) else " без ответа"
        is TdApi.MessageChatUpgradeTo, is TdApi.MessageChatUpgradeFrom -> "Группа стала супергруппой"
        is TdApi.MessageChatSetTheme -> "Изменена тема чата"
        is TdApi.MessageChatSetMessageAutoDeleteTime -> "Изменён таймер автоудаления"
        is TdApi.MessageExpiredPhoto -> "Фото больше недоступно"
        is TdApi.MessageExpiredVideo -> "Видео больше недоступно"
        else -> null
    }

    fun preview(c: TdApi.MessageContent, who: (Long) -> String): String {
        service(c, who)?.let { return it }
        val t = body(c).text.replace('\n', ' ').trim()
        fun or(label: String) = if (t.isEmpty()) label else "$label: $t"
        return when (c) {
            is TdApi.MessagePhoto -> or("Фото"); is TdApi.MessageVideo -> or("Видео"); is TdApi.MessageAnimation -> or("GIF")
            is TdApi.MessageVoiceNote -> "Голосовое, " + duration(c.voiceNote.duration)
            is TdApi.MessageVideoNote -> "Видеосообщение"
            is TdApi.MessageSticker -> (c.sticker.emoji + " Стикер").trim(); is TdApi.MessageAnimatedEmoji -> c.emoji
            is TdApi.MessageDocument -> or(c.document.fileName.ifBlank { "Файл" })
            is TdApi.MessageAudio -> or(c.audio.title.ifBlank { "Аудио" })
            else -> t
        }
    }

    /** Telegram packs the waveform as 5-bit samples. */
    fun wave(b: ByteArray?): List<Float> {
        if (b == null || b.isEmpty()) return List(28) { .25f }
        val n = b.size * 8 / 5
        val all = List(n) { i -> val bit = i * 5; val v = (b[bit / 8].toInt() and 255) or ((b.getOrElse(bit / 8 + 1) { 0 }.toInt() and 255) shl 8); ((v shr (bit % 8)) and 31) / 31f }
        return List(28) { i -> all.subList(i * n / 28, maxOf(i * n / 28 + 1, (i + 1) * n / 28).coerceAtMost(n)).maxOrNull() ?: 0f }
    }
    fun packWave(src: List<Int>): ByteArray {
        if (src.isEmpty()) return ByteArray(0)
        val top = maxOf(1, src.max()); val n = 100; val out = ByteArray((n * 5 + 7) / 8)
        for (i in 0 until n) { val v = src[i * src.size / n] * 31 / top; val bit = i * 5
            val s = (v and 31) shl (bit % 8); out[bit / 8] = (out[bit / 8].toInt() or s).toByte(); if (bit / 8 + 1 < out.size) out[bit / 8 + 1] = (out[bit / 8 + 1].toInt() or (s shr 8)).toByte() }
        return out
    }
}

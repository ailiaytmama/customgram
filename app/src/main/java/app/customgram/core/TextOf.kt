package app.customgram.core

import app.customgram.ui.tr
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
    fun shortDate(sec: Int): String { val d = daysAgo(sec); return when { d <= 0 -> time(sec); d == 1 -> tr("вчера"); d < 7 -> f("EE", sec); d < 330 -> f("d MMM", sec).trimEnd('.'); else -> f("dd.MM.yy", sec) } }
    fun day(sec: Int): String { val d = daysAgo(sec); return when { d <= 0 -> tr("Сегодня"); d == 1 -> tr("Вчера"); d < 330 -> f("d MMMM", sec); else -> f("d MMMM yyyy", sec) } }
    fun duration(s: Int) = "%d:%02d".format(s / 60, s % 60)
    fun size(b: Long) = when { b >= 1 shl 30 -> tr("%.1f ГБ").format(ru, b / 1073741824f); b >= 1 shl 20 -> tr("%.1f МБ").format(ru, b / 1048576f); else -> tr("{0} КБ", maxOf(1, b / 1024)) }
    fun plural(n: Int, w: List<String>) = when { n % 100 in 11..14 -> w[2]; n % 10 == 1 -> w[0]; n % 10 in 2..4 -> w[1]; else -> w[2] }
    fun count(n: Int, w: List<String>) = "%,d".format(ru, n).replace(',', ' ') + " " + plural(n, w)

    fun status(s: TdApi.UserStatus?) = when (s) {
        is TdApi.UserStatusOnline -> tr("в сети")
        is TdApi.UserStatusOffline -> daysAgo(s.wasOnline).let { d -> when { s.wasOnline == 0 -> tr("не в сети"); d <= 0 -> tr("в сети сегодня в {0}", time(s.wasOnline)); d == 1 -> tr("в сети вчера в {0}", time(s.wasOnline)); else -> tr("в сети {0}", f("d MMMM", s.wasOnline)) } }
        is TdApi.UserStatusRecently -> tr("в сети недавно")
        is TdApi.UserStatusLastWeek -> tr("в сети на этой неделе")
        is TdApi.UserStatusLastMonth -> tr("в сети в этом месяце")
        else -> tr("не в сети")
    }

    fun marks(t: TdApi.FormattedText?) = rich(t).spans
    internal fun rich(t: TdApi.FormattedText?): Rich {
        if (t == null) return Rich("", emptyList())
        return Rich(t.text, t.entities.mapNotNull { e ->
            val s = e.offset; val n = (e.offset + e.length).coerceAtMost(t.text.length); if (s >= n) return@mapNotNull null
            val sub = t.text.substring(s, n)
            when (val k = e.type) {
                is TdApi.TextEntityTypeBold -> Span(s, n, "b"); is TdApi.TextEntityTypeItalic -> Span(s, n, "i")
                is TdApi.TextEntityTypeUnderline -> Span(s, n, "u"); is TdApi.TextEntityTypeStrikethrough -> Span(s, n, "s")
                is TdApi.TextEntityTypeCode, is TdApi.TextEntityTypePre, is TdApi.TextEntityTypePreCode -> Span(s, n, "code")
                is TdApi.TextEntityTypeSpoiler -> Span(s, n, "spoiler")
                is TdApi.TextEntityTypeUrl -> Span(s, n, "a", if ("://" in sub) sub else "https://${sub}")
                is TdApi.TextEntityTypeTextUrl -> Span(s, n, "a", k.url)
                is TdApi.TextEntityTypeEmailAddress -> Span(s, n, "a", "mailto:${sub}")
                is TdApi.TextEntityTypePhoneNumber -> Span(s, n, "a", "tel:${sub}")
                is TdApi.TextEntityTypeMention -> Span(s, n, "a", "https://t.me/" + sub.removePrefix("@"))
                is TdApi.TextEntityTypeHashtag -> Span(s, n, "tag"); is TdApi.TextEntityTypeCustomEmoji -> Span(s, n, "e", k.customEmojiId.toString())
                is TdApi.TextEntityTypeBlockQuote, is TdApi.TextEntityTypeExpandableBlockQuote -> Span(s, n, "quote")
                else -> null
            }
        })
    }

    fun body(c: TdApi.MessageContent): Rich = when (c) {
        is TdApi.MessageText -> rich(c.text)
        is TdApi.MessagePhoto -> rich(c.caption); is TdApi.MessageVideo -> rich(c.caption); is TdApi.MessageAnimation -> rich(c.caption)
        is TdApi.MessageDocument -> rich(c.caption); is TdApi.MessageAudio -> rich(c.caption); is TdApi.MessageVoiceNote -> rich(c.caption)
        is TdApi.MessageSticker, is TdApi.MessageAnimatedEmoji, is TdApi.MessageVideoNote -> Rich("", emptyList())
        is TdApi.MessagePoll -> Rich(tr("Опрос: ") + c.poll.question.text + c.poll.options.joinToString("") { "\n· ${it.text.text} — ${it.votePercentage}%" }, emptyList())
        is TdApi.MessageLocation -> "https://maps.google.com/?q=${c.location.latitude},${c.location.longitude}".let { Rich(tr("Геопозиция\n{0}", it), listOf(Span(11, 11 + it.length, "a", it))) }
        is TdApi.MessageContact -> Rich(tr("Контакт: {0} {1}\n{2}", c.contact.firstName, c.contact.lastName, c.contact.phoneNumber), emptyList())
        is TdApi.MessageDice -> Rich("${c.emoji} ${c.value}", emptyList())
        is TdApi.MessageRichMessage -> Rich(blocks(c.message).ifBlank { tr("Сообщение пока не поддерживается") }, emptyList())
        else -> Rich(tr("Этот тип сообщения пока не поддерживается"), emptyList())
    }

    private fun blocks(m: TdApi.RichMessage) = m.blocks.joinToString("\n") { b -> when (b) { is TdApi.PageBlockParagraph -> flat(b.text); else -> "" } }.trim()
    private fun flat(t: TdApi.RichText?): String = when (t) {
        is TdApi.RichTextPlain -> t.text; is TdApi.RichTexts -> t.texts.joinToString("") { flat(it) }; is TdApi.RichTextBold -> flat(t.text); is TdApi.RichTextItalic -> flat(t.text); is TdApi.RichTextUrl -> flat(t.text); else -> "" }

    /** Text of a service message, or null for an ordinary one. */
    fun service(c: TdApi.MessageContent, who: (Long) -> String): String? = when (c) {
        is TdApi.MessageChatAddMembers -> tr("В группе: ") + c.memberUserIds.joinToString { who(it) }
        is TdApi.MessageChatJoinByLink -> tr("Новый участник по ссылке")
        is TdApi.MessageChatJoinByRequest -> tr("Заявка на вступление принята")
        is TdApi.MessageChatDeleteMember -> tr("Группу покидает ") + who(c.userId)
        is TdApi.MessageChatChangeTitle -> tr("Новое название: {0}", c.title)
        is TdApi.MessageChatChangePhoto -> tr("Новое фото группы")
        is TdApi.MessageBasicGroupChatCreate -> tr("Создана группа «{0}»", c.title)
        is TdApi.MessageSupergroupChatCreate -> tr("Создан чат «{0}»", c.title)
        is TdApi.MessagePinMessage -> tr("Закреплено сообщение")
        is TdApi.MessageContactRegistered -> tr("Теперь в Telegram")
        is TdApi.MessageCall -> (if (c.isVideo) tr("Видеозвонок") else tr("Звонок")) + if (c.duration > 0) ", " + duration(c.duration) else tr(" без ответа")
        is TdApi.MessageChatUpgradeTo, is TdApi.MessageChatUpgradeFrom -> tr("Группа стала супергруппой")
        is TdApi.MessageChatSetTheme -> tr("Изменена тема чата")
        is TdApi.MessageChatSetMessageAutoDeleteTime -> tr("Изменён таймер автоудаления")
        is TdApi.MessageExpiredPhoto -> tr("Фото больше недоступно")
        is TdApi.MessageExpiredVideo -> tr("Видео больше недоступно")
        else -> null
    }

    fun preview(c: TdApi.MessageContent, who: (Long) -> String): String {
        service(c, who)?.let { return it }
        val t = body(c).text.replace('\n', ' ').trim()
        fun or(label: String) = if (t.isEmpty()) label else "${label}: ${t}"
        return when (c) {
            is TdApi.MessagePhoto -> or(tr("Фото")); is TdApi.MessageVideo -> or(tr("Видео")); is TdApi.MessageAnimation -> or("GIF")
            is TdApi.MessageVoiceNote -> tr("Голосовое, ") + duration(c.voiceNote.duration)
            is TdApi.MessageVideoNote -> tr("Видеосообщение")
            is TdApi.MessageSticker -> (c.sticker.emoji + tr(" Стикер")).trim(); is TdApi.MessageAnimatedEmoji -> c.emoji
            is TdApi.MessageDocument -> or(c.document.fileName.ifBlank { tr("Файл") })
            is TdApi.MessageAudio -> or(c.audio.title.ifBlank { tr("Аудио") })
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

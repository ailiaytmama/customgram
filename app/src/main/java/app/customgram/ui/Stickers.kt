package app.customgram.ui

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.*
import app.customgram.core.*

private const val EMOJI = "😀 😁 😂 🤣 😊 😇 🙂 🙃 😉 😍 🥰 😘 😋 😜 🤪 🤨 🧐 🤓 😎 🥳 😏 😒 😞 😔 😟 🙁 😣 😖 😫 😩 🥺 😢 😭 😤 😠 😡 🤬 🤯 😳 🥵 🥶 😱 😨 😰 😥 🤗 🤔 🤭 🤫 🤥 😶 😐 😑 😬 🙄 😯 😲 🥱 😴 🤤 😪 😵 🤐 🥴 🤢 🤮 🤧 😷 🤒 🤕 🤑 🤠 😈 👿 👹 👺 🤡 💩 👻 💀 👽 🤖 🎃 😺 😹 😻 😼 🙀 😿 👋 🤚 ✋ 👌 🤌 🤏 ✌ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 🤲 🤝 🙏 ✍ 💪 🧠 👀 👁 👅 👄 💋 ❤ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 💕 💞 💓 💗 💖 💘 💝 🔥 ✨ ⭐ 🌟 💫 💥 💢 💦 💨 💬 💭 💤 🐶 🐱 🐭 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🦆 🦉 🐺 🐴 🦄 🐝 🦋 🐢 🐍 🐙 🐬 🐳 🌹 🌸 🌼 🌻 🌲 🌵 🍀 🍁 🍎 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥑 🍅 🌶 🍞 🧀 🍳 🥓 🍔 🍟 🍕 🌭 🌮 🍣 🍜 🍰 🍩 🍪 🍫 🍿 ☕ 🍵 🍺 🍻 🍷 🥃 🍸 🥂 ⚽ 🏀 🏈 🎾 🏐 🎱 🏓 🥊 🎮 🎲 🎯 🎸 🎧 🎤 🎬 🎨 🚗 🚕 🏎 🚓 🚑 🚀 ✈ 🚲 🏍 🚇 🗿 🏠 🏙 🌃 🌅 🌈 ☀ 🌙 ⚡ ❄ ☔ ⏰ 📱 💻 📷 📞 💡 🔑 🔒 💰 💎 🎁 🎉 🎂 🏆 ✅ ❌ ❗ ❓ 💯 ➕ 🚬 ⚰"

/** Emoji, stickers and GIF in place of the keyboard. */
@Composable fun StickerPanel(onEmoji: (String) -> Unit, onCustom: (StickerUi) -> Unit, onSticker: (StickerUi) -> Unit, onGif: (GifUi) -> Unit) {
    val l = LocalLook.current; var tab by rememberSaveable { mutableIntStateOf(1) }
    Column(Modifier.fillMaxWidth().height(318.dp).padding(horizontal = 8.dp).padding(top = 8.dp).glass(RoundedCornerShape(24.dp), 24.dp, l.panel.copy(alpha = .7f), 12f)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) { listOf(tr("Эмодзи"), tr("Премиум"), tr("Стикеры"), "GIF").forEachIndexed { i, t -> Chip(t, tab == i) { tab = i } } }
        AnimatedContent(tab, transitionSpec = { val d = if (targetState > initialState) 1 else -1; (slideInHorizontally(soft()) { it / 4 * d } + fadeIn()) togetherWith fadeOut(androidx.compose.animation.core.tween(90)) }, label = "p") { t -> when (t) {
            0 -> { val all = remember { EMOJI.split(' ') }; LazyVerticalGrid(GridCells.Adaptive(46.dp), contentPadding = PaddingValues(8.dp)) { items(all) { e -> Box(Modifier.size(46.dp).tap(e, depth = .75f) { onEmoji(e) }, Alignment.Center) { Text(e, fontSize = 27.sp) } } } }
            1 -> CustomEmoji(onPick = onCustom)
            2 -> Stickers(onSticker)
            else -> { val g by produceState<List<GifUi>?>(null) { value = More.gifs() }; LazyVerticalGrid(GridCells.Adaptive(112.dp), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { items(g.orEmpty(), key = { it.fileId }) { x -> Box(Modifier.aspectRatio(1.25f).tap("GIF") { onGif(x) }.clip(RoundedCornerShape(10.dp)).background(Color(0x22FFFFFF))) { x.thumb?.let { Remote(it, Modifier.fillMaxSize()) } } }; if (g?.isEmpty() == true) item(span = { GridItemSpan(maxLineSpan) }) { T(tr("Сохранённые GIF из Telegram появятся здесь."), 15f, l.sub, Modifier.padding(14.dp)) } } } } }
    }
}
@Composable private fun Stickers(onPick: (StickerUi) -> Unit) { val l = LocalLook.current; val sets by produceState<List<SetUi>?>(null) { value = More.sets() }; var at by remember { mutableLongStateOf(-1L) }; val list by produceState<List<StickerUi>?>(null, at) { value = null; value = when (at) { -1L -> More.recent().ifEmpty { More.favorite() }; -2L -> More.favorite(); else -> More.set(at) } }
    Column { LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { item { SetTab(at == -1L, tr("Недавние"), { at = -1L }) { I(Ic.Clock, 23.dp) } }; item { SetTab(at == -2L, tr("Избранные"), { at = -2L }) { T("★", 20f) } }; items(sets.orEmpty(), key = { it.id }) { s -> SetTab(at == s.id, s.title, { at = s.id }) { s.cover?.let { StickerView(it.fileId, it.path, if (it.anim == null) null else it.anim, it.thumb, Modifier.size(30.dp), false) } ?: T(s.title.take(1), 17f) } } }
        LazyVerticalGrid(GridCells.Adaptive(76.dp), contentPadding = PaddingValues(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { items(list.orEmpty(), key = { it.fileId }) { s -> StickerView(s.fileId, s.path, s.anim, if (s.anim == null) Pic(s.fileId, s.path, null, s.w, s.h) else s.thumb, Modifier.aspectRatio(1f).tap(tr("Стикер ") + s.emoji, { More.favorite(s.fileId, true); Tg.toast.value = tr("Добавлено в избранные") }, .85f) { onPick(s) }) }
            if (list?.isEmpty() == true) item(span = { GridItemSpan(maxLineSpan) }) { T(tr("Здесь пусто. Удерживай стикер, чтобы добавить его в избранные."), 15f, l.sub, Modifier.padding(14.dp)) } } } }
@Composable fun SetTab(on: Boolean, name: String, pick: () -> Unit, content: @Composable () -> Unit) { val l = LocalLook.current; Box(Modifier.size(44.dp).tap(name, onClick = pick).background(if (on) l.text.copy(alpha = .16f) else Color.Transparent, RoundedCornerShape(14.dp)), Alignment.Center) { content() } }

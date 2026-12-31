package app.customgram.ui

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import app.customgram.core.*
import kotlinx.coroutines.*
import java.io.File

data class Shot(val uri: Uri, val seconds: Int, val video: Boolean)
private val thumbs = object : LruCache<Uri, Bitmap>(48 * 1024 * 1024) { override fun sizeOf(k: Uri, v: Bitmap) = v.allocationByteCount }

private suspend fun gallery(ctx: Context): List<Shot> = withContext(Dispatchers.IO) { runCatching {
    val base = MediaStore.Files.getContentUri("external"); val f = MediaStore.Files.FileColumns.MEDIA_TYPE; val out = ArrayList<Shot>()
    ctx.contentResolver.query(base, arrayOf(MediaStore.Files.FileColumns._ID, f, MediaStore.MediaColumns.DURATION), "${f} IN (1,3)", null, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c -> while (c.moveToNext() && out.size < 600) { val v = c.getInt(1) == 3; out += Shot(ContentUris.withAppendedId(if (v) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(0)), (c.getLong(2) / 1000).toInt(), v) } }; out }.getOrDefault(emptyList()) }

@Composable private fun Thumb(uri: Uri, modifier: Modifier) { val ctx = LocalContext.current; val b by produceState(thumbs.get(uri), uri) { if (value == null) value = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(uri, Size(320, 320), null) }.getOrNull() }?.also { thumbs.put(uri, it) } }
    val a by androidx.compose.animation.core.animateFloatAsState(if (b == null) 0f else 1f, androidx.compose.animation.core.tween(160), label = "a"); Box(modifier.background(Color(0x22FFFFFF))) { b?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { alpha = a }, contentScale = ContentScale.Crop) } } }

/** Gallery inside the app: pick several photos and videos, they go out as one message. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AttachSheet(close: () -> Unit, send: (List<Uri>, Boolean, Boolean, String) -> Unit) {
    val ctx = LocalContext.current; val l = LocalLook.current; val need = if (Build.VERSION.SDK_INT >= 34) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) else if (Build.VERSION.SDK_INT == 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO) else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    var ok by remember { mutableStateOf(need.any { ctx.has(it) }) }; var tick by remember { mutableIntStateOf(0) }; val full = need.take(2).all { ctx.has(it) }; val shots by produceState<List<Shot>>(emptyList(), ok, tick) { if (ok) value = gallery(ctx) }; val sel = remember { mutableStateListOf<Uri>() }; var cap by remember { mutableStateOf("") }; var file by remember { mutableStateOf(false) }; var album by remember { mutableStateOf(true) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = need.any { p -> ctx.has(p) }; tick++ }; LaunchedEffect(Unit) { if (!ok) perm.launch(need) }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { if (it.isNotEmpty()) send(it, true, true, cap) }; val sys = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { if (it.isNotEmpty()) send(it, false, true, cap) }
    val shot = remember { File(ctx.cacheDir, "shot").apply { mkdirs() }.let { File(it, "camera.jpg") } }; val shotUri = remember { runCatching { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", shot) }.getOrNull() }; val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { if (it && shotUri != null) send(listOf(shotUri), false, false, cap) }
    val camAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { if (it && shotUri != null) runCatching { camera.launch(shotUri) } else Tg.toast.value = tr("Без доступа к камере снимок не сделать") }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(), containerColor = l.panel, contentColor = l.text, scrimColor = Color(0x99000000), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = { Box(Modifier.padding(10.dp).size(38.dp, 4.dp).background(l.line, CircleShape)) }) {
        Box(Modifier.fillMaxHeight(.94f).imePadding()) {
            LazyVerticalGrid(GridCells.Adaptive(112.dp), contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 150.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item(key = "cam") { Column(Modifier.aspectRatio(1f).tap(tr("Камера")) { if (ctx.has(Manifest.permission.CAMERA)) shotUri?.let { runCatching { camera.launch(it) } } else camAsk.launch(Manifest.permission.CAMERA) }.background(l.line.copy(alpha = .5f), RoundedCornerShape(12.dp)), Arrangement.Center, Alignment.CenterHorizontally) { I(Ic.Photo, 30.dp); Spacer(Modifier.height(5.dp)); T(tr("Камера"), 13f, l.sub) } }
                items(shots, key = { it.uri.toString() }) { s -> val n = sel.indexOf(s.uri); val inset by animateDpAsState(if (n >= 0) 9.dp else 0.dp, bouncy(), label = "in"); Box(Modifier.aspectRatio(1f).tap(if (s.video) tr("Видео") else tr("Фото"), depth = .96f) { if (n >= 0) sel.removeAt(n) else sel += s.uri }) { Thumb(s.uri, Modifier.fillMaxSize().padding(inset).clip(RoundedCornerShape(if (n >= 0) 14.dp else 8.dp))); Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) { Tick(n >= 0, n + 1) }; if (s.video) Box(Modifier.align(Alignment.BottomStart).padding(inset + 6.dp).background(Color(0x99000000), CircleShape).padding(horizontal = 7.dp, vertical = 1.dp)) { T(TextOf.duration(s.seconds), 12f, Color.White) } } }
                if (ok && !full) item(key = "more", span = { GridItemSpan(maxLineSpan) }) { GhostBtn(tr("Открыть доступ ко всем фото"), Ic.Image, Modifier.fillMaxWidth()) { perm.launch(need) } }
                if (!ok) item(key = "no", span = { GridItemSpan(maxLineSpan) }) { Column(Modifier.padding(20.dp)) { T(tr("Чтобы выбирать фото прямо здесь, открой доступ к галерее."), 15f, l.sub); Spacer(Modifier.height(10.dp)); MainBtn(tr("Открыть доступ")) { perm.launch(need) } } }
            }
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, l.panel, l.panel))).navigationBarsPadding().padding(12.dp)) { AnimatedContent(sel.isNotEmpty(), transitionSpec = { slideInVertically(soft()) { it / 2 } + fadeIn() togetherWith fadeOut() }, label = "bar") { some ->
                if (some) Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip(tr("Без сжатия"), file) { file = !file }; if (sel.size > 1) Chip(tr("Одним сообщением"), album) { album = !album } }
                    Row(verticalAlignment = Alignment.CenterVertically) { Field(cap, { cap = it }, tr("Подпись"), Modifier.weight(1f)); Spacer(Modifier.width(9.dp)); Box(Modifier.size(56.dp).tap(tr("Отправить")) { send(sel.toList(), file, album, cap) }.background(l.accent, if (l.pendant) GemShape else CircleShape), Alignment.Center) { I(Ic.Send, 25.dp, l.onAccent) } } }
                else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Chip(tr("Файл"), false, Ic.File) { docs.launch(arrayOf("*/*")) }; Chip(tr("Другая галерея"), false, Ic.Image) { sys.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) } } } }
        }
    }
}
@Composable fun Chip(t: String, on: Boolean, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, onClick: () -> Unit) { val l = LocalLook.current; val c by animateColorAsState(if (on) l.accent else l.line.copy(alpha = .55f), label = "c"); val k = if (on) l.onAccent else l.text; Row(Modifier.height(40.dp).tap(t, onClick = onClick).background(c, if (l.pendant) HexShape(12.dp) else RoundedCornerShape(20.dp)).padding(horizontal = 17.dp), verticalAlignment = Alignment.CenterVertically) { if (icon != null) { I(icon, 18.dp, k); Spacer(Modifier.width(8.dp)) } else if (on) { I(Ic.One, 16.dp, k); Spacer(Modifier.width(6.dp)) }; T(t, 14.5f, k, weight = 500, lines = 1) } }

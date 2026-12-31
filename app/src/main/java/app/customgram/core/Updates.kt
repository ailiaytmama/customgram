package app.customgram.core

import app.customgram.ui.tr
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import app.customgram.BuildConfig
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class Release(val version: String, val notes: String, val size: Long, val url: String, val sha256: String?)
sealed interface Up {
    data object Idle : Up
    data object Checking : Up
    data object Latest : Up
    data class Found(val r: Release) : Up
    data class Loading(val r: Release, val done: Float) : Up
    data class Ready(val r: Release, val file: File) : Up
    data class Failed(val text: String, val r: Release? = null) : Up
}

/** Updates from the project's GitHub releases. A file is offered for installation only if it is Customgram signed with the same key. */
object Updates {
    private const val REPO = "ailiaytmama/customgram"
    internal var api = "https://api.github.com/repos/${REPO}/releases/latest"
    internal var allowed = "https://github.com/${REPO}/releases/download/"
    internal var trusted: (Context, File) -> Boolean = ::sameSigner
    val state = MutableStateFlow<Up>(Up.Idle)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO); private var job: Job? = null
    private fun sp(c: Context) = c.getSharedPreferences("app", Context.MODE_PRIVATE)
    fun auto(c: Context) = sp(c).getBoolean("autoUpdate", true)
    fun setAuto(c: Context, on: Boolean) = sp(c).edit().putBoolean("autoUpdate", on).apply()

    /** Quiet check when the app starts, at most twice a day. */
    fun checkQuietly(c: Context) { if (!auto(c) || System.currentTimeMillis() - sp(c).getLong("lastCheck", 0) < 12 * 3600_000L) return
        scope.launch { val was = state.value; runCatching { find() }.onSuccess { r -> sp(c).edit().putLong("lastCheck", System.currentTimeMillis()).apply(); if (r != null && state.value == was) state.value = Up.Found(r) } } }

    fun check() { if (job?.isActive == true) return; job = scope.launch { state.value = Up.Checking; state.value = try { find()?.let { Up.Found(it) } ?: Up.Latest } catch (e: CancellationException) { throw e } catch (e: Closed) { Up.Failed(tr("Страница обновлений пока недоступна.")) } catch (e: Exception) { Up.Failed(tr("Не удалось связаться с GitHub. Проверь интернет или включи VPN.")) } } }

    fun download(c: Context, r: Release) { if (job?.isActive == true) return; val app = c.applicationContext
        job = scope.launch { state.value = Up.Loading(r, 0f); val dir = File(app.cacheDir, "update").apply { mkdirs() }; val f = File(dir, "Customgram-${r.version}.apk"); dir.listFiles()?.filter { it != f }?.forEach { it.delete() }
            state.value = try { fetch(r, f)
                if (r.sha256 != null && hash(f) != r.sha256 || !trusted(app, f)) { f.delete(); Up.Failed(tr("Файл повреждён или подписан чужим ключом. Он удалён, установка отменена."), r) } else Up.Ready(r, f)
            } catch (e: CancellationException) { throw e } catch (e: Exception) { Up.Failed(tr("Загрузка прервалась. Нажми ещё раз, и она продолжится с того же места."), r) } } }
    fun cancel() { job?.cancel(); job = null; state.value = Up.Idle }

    /** Hands the file to the system installer, which asks the person to confirm. */
    fun install(c: Context, f: File) { val u = FileProvider.getUriForFile(c, c.packageName + ".files", f)
        runCatching { c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Tg.toast.value = tr("Не удалось открыть установщик") } }

    private class Closed : IOException()
    private fun open(url: String, from: Long = 0) = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 30000; setRequestProperty("User-Agent", "Customgram/${BuildConfig.VERSION_NAME}"); setRequestProperty("Accept", if (from >= 0 && url == api) "application/vnd.github+json" else "*/*"); if (from > 0) setRequestProperty("Range", "bytes=${from}-") }

    /** The newest release if it is newer than this build. */
    internal fun find(current: String = BuildConfig.VERSION_NAME): Release? {
        val h = open(api); try { if (h.responseCode == 404) throw Closed(); if (h.responseCode != 200) throw IOException("HTTP ${h.responseCode}"); return parse(h.inputStream.bufferedReader().readText())?.takeIf { newer(it.version, current) } } finally { h.disconnect() } }
    internal fun parse(json: String): Release? { val j = JSONObject(json); val a = j.optJSONArray("assets") ?: return null
        val apk = (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk") && it.optString("browser_download_url").startsWith(allowed) } ?: return null
        return Release(j.getString("tag_name").removePrefix("v"), j.optString("body").trim(), apk.optLong("size"), apk.getString("browser_download_url"), apk.optString("digest").takeIf { it.startsWith("sha256:") }?.removePrefix("sha256:")) }
    internal fun newer(a: String, b: String): Boolean { fun n(s: String): List<Int> { return s.split('.', '-').map { it.toIntOrNull() ?: 0 } }
        val x = n(a); val y = n(b); for (i in 0 until maxOf(x.size, y.size)) { val d = x.getOrElse(i) { 0 } - y.getOrElse(i) { 0 }; if (d != 0) return d > 0 }; return false }

    private suspend fun fetch(r: Release, f: File) { if (r.size > 0 && f.length() == r.size) return; if (r.size > 0 && f.length() > r.size) f.delete()
        val h = open(r.url, f.length()); try { val part = h.responseCode == 206; if (!part && h.responseCode != 200) throw IOException("HTTP ${h.responseCode}")
            RandomAccessFile(f, "rw").use { o -> if (part) o.seek(o.length()) else o.setLength(0); var done = o.filePointer; val buf = ByteArray(64 * 1024); var shown = 0L
                h.inputStream.use { i -> while (true) { currentCoroutineContext().ensureActive(); val n = i.read(buf); if (n < 0) break; o.write(buf, 0, n); done += n; val t = System.currentTimeMillis(); if (t - shown > 80) { shown = t; state.value = Up.Loading(r, if (r.size > 0) done.toFloat() / r.size else 0f) } } }
                if (r.size > 0 && done != r.size) throw IOException("short file") } } finally { h.disconnect() } }
    internal fun hash(f: File): String { val d = MessageDigest.getInstance("SHA-256"); f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }; return d.digest().joinToString("") { "%02x".format(it) } }
    private fun sameSigner(c: Context, f: File): Boolean = runCatching { val pm = c.packageManager; val k = PackageManager.GET_SIGNING_CERTIFICATES; val a = pm.getPackageArchiveInfo(f.path, k)!!; val me = pm.getPackageInfo(c.packageName, k)
        fun keys(i: android.content.pm.PackageInfo): Set<String> { return i.signingInfo!!.apkContentsSigners.map { it.toCharsString() }.toSet() }
        a.packageName == c.packageName && a.longVersionCode > me.longVersionCode && keys(a) == keys(me) }.getOrDefault(false)
}

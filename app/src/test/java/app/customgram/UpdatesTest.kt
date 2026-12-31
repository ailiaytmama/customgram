package app.customgram

import android.app.Application
import app.customgram.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket

/** Runs the updater against a small local server that behaves like GitHub releases. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [35], application = Application::class)
class UpdatesTest {
    private val body = ByteArray(700_000) { (it * 31 % 251).toByte() }; private var cut = 0; private var status = 200; private val ranges = ArrayList<String?>(); private lateinit var srv: ServerSocket; private lateinit var base: String; private var sha = ""
    private val ctx get() = RuntimeEnvironment.getApplication()
    @Before fun up() { srv = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1")); base = "http://127.0.0.1:${srv.localPort}"
        sha = Updates.hash(File.createTempFile("body", "x").apply { writeBytes(body) })
        Thread { while (!srv.isClosed) runCatching { srv.accept().use { c -> val lines = c.getInputStream().bufferedReader(); val path = lines.readLine().split(' ')[1]; var range: String? = null
            while (true) { val l = lines.readLine(); if (l.isNullOrEmpty()) break; if (l.startsWith("Range:", true)) range = l.substringAfter(':').trim() }
            fun reply(code: Int, data: ByteArray, from: Int, to: Int) { val o = c.getOutputStream(); o.write("HTTP/1.1 $code X\r\nContent-Length: ${data.size - from}\r\nConnection: close\r\n\r\n".toByteArray()); o.write(data, from, to - from); o.flush() }
            if (path == "/latest") { val j = """{"tag_name":"v9.1","body":"Что нового","assets":[{"name":"x.zip","browser_download_url":"$base/dl/x.zip"},{"name":"evil.apk","browser_download_url":"http://evil/x.apk"},{"name":"Customgram.apk","size":${body.size},"digest":"sha256:$sha","browser_download_url":"$base/dl/Customgram.apk"}]}""".toByteArray(); reply(status, j, 0, j.size) }
            else { ranges += range; val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0; reply(if (from > 0) 206 else 200, body, from, if (cut > 0) cut else body.size) } } } }.apply { isDaemon = true }.start()
        Updates.api = "$base/latest"; Updates.allowed = "$base/dl/"; Updates.trusted = { _, _ -> true }; Updates.cancel() }
    @After fun down() = srv.close()
    private fun wait(f: (Up) -> Boolean): Up { val t = System.currentTimeMillis(); while (!f(Updates.state.value)) { if (System.currentTimeMillis() - t > 15000) fail("state ${Updates.state.value}"); Thread.sleep(20) }; return Updates.state.value }
    @Test fun versions() { assertTrue(Updates.newer("0.10", "0.9")); assertTrue(Updates.newer("1.0", "0.9.9")); assertFalse(Updates.newer("0.2", "0.2.0")); assertFalse(Updates.newer("0.1", "0.2")) }
    @Test fun findsAndDownloads() { Updates.check(); val r = (wait { it is Up.Found } as Up.Found).r; assertEquals("9.1", r.version); assertTrue(r.url.endsWith("Customgram.apk")); Updates.download(ctx, r); assertArrayEquals(body, (wait { it is Up.Ready } as Up.Ready).file.readBytes()) }
    @Test fun resumesAfterBreak() { val r = Updates.find()!!; cut = 300_000; Updates.download(ctx, r); wait { it is Up.Failed }; val f = File(ctx.cacheDir, "update/Customgram-9.1.apk"); f.writeBytes(body.copyOf(250_000)); cut = 0; Updates.download(ctx, r); assertArrayEquals(body, (wait { it is Up.Ready } as Up.Ready).file.readBytes()); assertEquals("bytes=250000-", ranges.last()) }
    @Test fun rejectsForeignFile() { val r = Updates.find()!!; Updates.trusted = { _, _ -> false }; Updates.download(ctx, r); val f = wait { it is Up.Failed } as Up.Failed; assertTrue(f.text.contains("чужим")); assertFalse(File(ctx.cacheDir, "update/Customgram-9.1.apk").exists()) }
    @Test fun rejectsDamagedFile() { sha = "00"; val r = Updates.find()!!; Updates.download(ctx, r); wait { it is Up.Failed }; assertFalse(File(ctx.cacheDir, "update/Customgram-9.1.apk").exists()) }
    @Test fun closedPage() { status = 404; Updates.check(); assertTrue((wait { it is Up.Failed } as Up.Failed).text.contains("недоступна")) }
}

package app.customgram.ui

import android.content.Context
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** Every built-in caption can be replaced by the person. The key is the original Russian text; {0}, {1}… are the changing parts. */
object Words {
    val map = mutableStateMapOf<String, String>()
    private var ctx: Context? = null; private val ser = MapSerializer(String.serializer(), String.serializer())
    fun load(c: Context) { ctx = c.applicationContext; c.getSharedPreferences("words", Context.MODE_PRIVATE).getString("map", null)?.let { runCatching { Style.json.decodeFromString(ser, it) }.getOrNull() }?.let { map.putAll(it) } }
    private fun save() { ctx?.getSharedPreferences("words", Context.MODE_PRIVATE)?.edit()?.putString("map", Style.json.encodeToString(ser, map.toMap()))?.apply(); app.customgram.core.Tg.refresh() }
    fun put(k: String, v: String?) { if (v.isNullOrBlank() || v == k) map.remove(k) else map[k] = v; save() }
    fun putAll(m: Map<String, String>) { map.clear(); map.putAll(m.filter { it.value.isNotBlank() }); save() }
    /** All captions of the app, collected when it is built. */
    val all: List<String> by lazy { ctx?.assets?.open("words.txt")?.bufferedReader()?.readLines()?.filter { it.isNotBlank() }?.map { it.replace("\\n", "\n") }.orEmpty() }
    val popular = listOf("в сети", "в сети недавно", "в сети сегодня в {0}", "в сети вчера в {0}", "не в сети", "печатает…", "записывает голосовое…", "записывает кружок…", "Сообщение", "Чаты", "Контакты", "Настройки", "Профиль", "Избранное", "Архив", "Кружок", "Стикер", "вчера", "Сегодня")
}
fun tr(k: String, vararg a: Any?): String { var s = Words.map[k] ?: k; if (a.isNotEmpty()) for (i in a.indices) s = s.replace("{$i}", a[i].toString()); return s }

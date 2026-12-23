import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Track(val id: String, val title: String, val file: String)

object Library {
    val home = File(System.getProperty("user.home"), "Music/maxannmussic").apply { mkdirs() }
    private val db = File(home, "library.json")
    var dir by mutableStateOf(home)
    var videoDir by mutableStateOf(File(System.getProperty("user.home"), "Videos"))
    var neon by mutableStateOf(false)
    var button by mutableStateOf(-1)
    var volume by mutableStateOf(1f)
    var tracks by mutableStateOf(listOf<Track>())
        private set
    var lists by mutableStateOf(mapOf<String, List<String>>())
        private set
    var theme by mutableStateOf(0)
    var bright by mutableStateOf(4)

    /** Читає library.json (спільний з попередньою версією) і додає нові mp3 з папки. */
    fun scan() {
        val o = if (db.isFile) JSONObject(db.readText()) else JSONObject()
        theme = o.optInt("theme", theme)
        bright = o.optInt("bright", bright)
        neon = o.optBoolean("neon")
        button = o.optInt("button", -1)
        volume = o.optDouble("volume", 1.0).toFloat()
        dir = o.optString("dir").takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.isDirectory } ?: home
        o.optString("videoDir").takeIf { it.isNotEmpty() }?.let { videoDir = File(it) }
        val t = o.optJSONObject("tracks") ?: JSONObject()
        val known = t.keySet().map { Track(it, t.getJSONObject(it).getString("title"), home.resolve(t.getJSONObject(it).getString("file")).path) }
            .filter { File(it.file).isFile }
        val names = known.map { it.file }.toSet()
        val fresh = dir.listFiles().orEmpty().filter { it.extension.equals("mp3", true) && it.path !in names }
            .map { Track(it.name, it.nameWithoutExtension, it.path) }
        tracks = known + fresh
        val l = o.optJSONObject("lists") ?: JSONObject()
        lists = l.keySet().associateWith { k -> l.getJSONArray(k).let { a -> List(a.length()) { a.getString(it) } } }
        save()
    }

    fun save() {
        val t = JSONObject()
        tracks.forEach { t.put(it.id, JSONObject().put("title", it.title).put("file", it.file)) }
        val l = JSONObject()
        lists.forEach { (k, v) -> l.put(k, JSONArray(v)) }
        db.writeText(JSONObject().put("tracks", t).put("lists", l).put("theme", theme).put("bright", bright).put("neon", neon).put("button", button).put("volume", volume.toDouble()).put("dir", dir.path).put("videoDir", videoDir.path).toString(1))
    }

    fun add(t: Track) { tracks = tracks.filter { it.id != t.id && it.file != t.file } + t; save() }
    fun setList(name: String, ids: List<String>) { lists = lists + (name to ids.distinct()); save() }
    fun dropList(name: String) { lists = lists - name; save() }
    fun rename(id: String, title: String) { tracks = tracks.map { if (it.id == id) it.copy(title = title) else it }; save() }
    fun delete(t: Track) {
        if (!File(t.file).delete()) return
        tracks = tracks - t
        lists = lists.mapValues { it.value - t.id }
        save()
    }
}

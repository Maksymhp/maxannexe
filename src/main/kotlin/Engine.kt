import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.util.concurrent.Executors
import javax.swing.SwingUtilities
import kotlin.concurrent.thread

data class Found(val id: String, val title: String, val url: String)
data class BatchItem(val key: Int, val title: String, val percent: Int = 0, val trackId: String? = null, val error: String? = null)
data class Job(val title: String, val percent: Int = 0, val error: String? = null)

private fun ui(block: () -> Unit) = SwingUtilities.invokeLater(block)

object Engine {
    var results by mutableStateOf(listOf<Found>())
        private set
    var status by mutableStateOf("")
        private set
    var jobs by mutableStateOf(mapOf<String, Job>())
        private set
    var query by mutableStateOf("")
    var preparing by mutableStateOf<String?>(null)
        private set
    private val cache = File(System.getProperty("java.io.tmpdir"), "musicbox-preview").apply { mkdirs() }

    /** Прослуховування без збереження: тимчасовий mp3, потім звичайний плеєр. */
    fun preview(f: Found) {
        val id = f.id.replace(Regex("[^\\w-]"), "")
        Library.tracks.find { it.id == id }?.let { Player.play(it, Library.tracks); return }
        preparing = id
        thread(isDaemon = true) {
            val answer = runCatching {
                val ready = File(cache, "$id.mp3")
                if (ready.isFile) ready else {
                    // окрема папка, щоб незавершений файл не вважався готовим
                    val temp = File(cache, "part-$id-${System.nanoTime()}")
                    val cmd = JSONObject().put("cmd", "download").put("url", f.url).put("id", id).put("out", temp.path)
                    File(run(cmd) as String).also { check(it.renameTo(ready) || ready.isFile) }
                    temp.deleteRecursively()
                    ready
                }
            }
            ui {
                if (preparing != id) return@ui
                preparing = null
                answer.onSuccess { val t = Track(id, f.title, it.absolutePath); Player.play(t, listOf(t)) }
                    .onFailure { status = "Помилка: ${it.message}" }
            }
        }
    }
    private var request = 0
    private val pool = Executors.newFixedThreadPool(2) { r -> Thread(r).apply { isDaemon = true } }

    private fun run(cmd: JSONObject, progress: (Int) -> Unit = {}): Any {
        val res = System.getProperty("compose.application.resources.dir") ?: error("Немає папки рушія")
        val dir = File(res, "python")
        val process = ProcessBuilder(File(dir, "python.exe").path, "-X", "utf8", File(dir, "bridge.py").path)
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        process.outputStream.bufferedWriter().use { it.write(cmd.put("dir", Library.dir.path).toString() + "\n") }
        var result: Any? = null
        process.inputStream.bufferedReader().forEachLine { line ->
            if (line.length < 2) return@forEachLine
            val value = JSONTokener(line.substring(2)).nextValue()
            when (line[0]) {
                'P' -> progress(value as Int)
                'R' -> result = value
                'E' -> error(value.toString())
            }
        }
        return result ?: error("Рушій не відповів")
    }

    /** cmd: "search" або "charts"; застаріла відповідь не замінює новішу. */
    fun load(cmd: String) {
        val mine = ++request
        val q = query.trim()
        results = emptyList()
        status = "Шукаю…"
        thread(isDaemon = true) {
            val answer = runCatching {
                val a = run(JSONObject().put("cmd", cmd).put("q", q)) as JSONArray
                List(a.length()) { i ->
                    val o = a.getJSONObject(i)
                    val id = o.getString("id")
                    val url = o.optString("url").takeIf { it.startsWith("http") } ?: "https://www.youtube.com/watch?v=$id"
                    Found(id, o.optString("title", id), url)
                }
            }
            ui {
                if (mine != request) return@ui
                results = answer.getOrDefault(emptyList())
                status = answer.exceptionOrNull()?.let { "Помилка: ${it.message}" } ?: if (results.isEmpty()) "Нічого не знайдено" else ""
            }
        }
    }

    /** Завантажує пісню в папку; викликати лише з фонового потоку. */
    private fun fetch(id: String, url: String, title: String, progress: (Int) -> Unit): Track {
        val cmd = JSONObject().put("cmd", "download").put("url", url).put("id", id)
        val path = File(run(cmd, progress) as String)
        val safe = title.replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "").take(120).trim(' ', '.')
        val target = File(Library.dir, "$safe [$id].mp3")
        check(path.renameTo(target) || target.isFile) { "Не вдалося зберегти файл" }
        return Track(id, title, target.path)
    }

    fun download(f: Found) {
        val id = f.id.replace(Regex("[^\\w-]"), "")
        if (Library.tracks.any { it.id == id } || jobs[id]?.let { it.error == null } == true) return
        jobs = jobs + (id to Job(f.title))
        pool.execute {
            runCatching { fetch(id, f.url, f.title) { p -> ui { jobs = jobs + (id to Job(f.title, p)) } } }
                .onSuccess { t -> ui { Library.add(t); jobs = jobs - id } }
                .onFailure { e -> ui { jobs = jobs + (id to Job(f.title, error = e.message)) } }
        }
    }

    var batch by mutableStateOf(listOf<BatchItem>())
        private set
    private var nextKey = 0

    private fun change(key: Int, edit: (BatchItem) -> BatchItem) = ui { batch = batch.map { if (it.key == key) edit(it) else it } }
    fun removeFromBatch(key: Int) { batch = batch.filter { it.key != key } }
    fun clearBatch() { batch = emptyList() }

    /** Скриншоти: Gemini читає назву, далі перший результат пошуку завантажується. */
    fun batch(photos: List<File>) {
        query = "Зображення"
        Gemini.message = ""
        results = emptyList()
        status = ""
        val items = photos.map { BatchItem(nextKey++, "Зображення: ${it.name}") to it }
        batch = items.map { it.first }
        items.forEach { (item, photo) ->
            pool.execute {
                runCatching {
                    val name = Gemini.recognize(photo)
                    change(item.key) { it.copy(title = name) }
                    val o = (run(JSONObject().put("cmd", "search").put("q", name)) as JSONArray).getJSONObject(0)
                    val id = o.getString("id").replace(Regex("[^\\w-]"), "")
                    val title = o.optString("title", name)
                    change(item.key) { it.copy(title = title) }
                    val url = o.optString("url").takeIf { it.startsWith("http") } ?: "https://www.youtube.com/watch?v=$id"
                    Library.tracks.find { it.id == id } ?: fetch(id, url, title) { p -> change(item.key) { it.copy(percent = p) } }
                }.onSuccess { t ->
                    ui { if (Library.tracks.none { it.id == t.id }) Library.add(t) }
                    change(item.key) { it.copy(trackId = t.id) }
                }.onFailure { e -> change(item.key) { it.copy(error = e.message ?: "Не вдалося") } }
            }
        }
    }

    var videoMode by mutableStateOf(false)

    fun videoEnter() {
        val text = videoUrl.trim()
        if (text.startsWith("http")) probe() else if (text.isNotEmpty()) findVideo(text)
    }

    fun videoPhoto(photo: File) {
        setVideo("Зображення")
        videoMessage = "Читаю зображення…"
        thread(isDaemon = true) {
            val answer = runCatching { Gemini.recognize(photo) }
            ui { answer.onSuccess(::findVideo).onFailure { videoMessage = "Помилка: ${it.message}" } }
        }
    }

    var heights by mutableStateOf(listOf<Int>())
        private set
    var videoMessage by mutableStateOf("")
        private set
    var videoUrl by mutableStateOf("")
    private var videoTitle = ""

    fun setVideo(url: String) { videoUrl = url; heights = emptyList(); videoMessage = "" }

    /** Дізнається, які якості має відео. */
    fun probe() {
        val url = videoUrl.trim()
        if (!url.startsWith("http")) return
        heights = emptyList()
        videoMessage = "Перевіряю…"
        thread(isDaemon = true) {
            val answer = runCatching { run(JSONObject().put("cmd", "formats").put("url", url)) as JSONObject }
            ui {
                if (url != videoUrl.trim()) return@ui
                answer.onSuccess { o ->
                    videoTitle = o.getString("title")
                    val a = o.getJSONArray("heights")
                    heights = List(a.length()) { a.getInt(it) }
                    videoMessage = videoTitle
                }.onFailure { videoMessage = "Помилка: ${it.message}" }
            }
        }
    }

    /** Для скриншота: перший результат пошуку стає посиланням на відео. */
    fun findVideo(text: String) {
        videoMessage = "Шукаю…"
        thread(isDaemon = true) {
            val answer = runCatching {
                (run(JSONObject().put("cmd", "search").put("q", text)) as JSONArray).getJSONObject(0).getString("id")
            }
            ui {
                answer.onSuccess { setVideo("https://www.youtube.com/watch?v=$it"); probe() }
                    .onFailure { videoMessage = "Не знайдено: ${it.message}" }
            }
        }
    }

    fun video(height: Int, folder: File) {
        val key = "video-${System.nanoTime()}"
        val title = videoTitle
        val cmd = JSONObject().put("cmd", "video").put("url", videoUrl.trim()).put("height", height).put("out", folder.path)
        jobs = jobs + (key to Job(title))
        pool.execute {
            runCatching { run(cmd) { p -> ui { jobs = jobs + (key to Job(title, p)) } } }
                .onSuccess { ui { jobs = jobs - key; videoMessage = "Збережено в $folder" } }
                .onFailure { e -> ui { jobs = jobs + (key to Job(title, error = e.message)) } }
        }
    }

    fun update() {
        status = "Оновлюю…"
        thread(isDaemon = true) {
            val r = runCatching { run(JSONObject().put("cmd", "update")).toString() }
            ui { status = r.getOrElse { "Помилка: ${it.message}" } }
        }
    }
}

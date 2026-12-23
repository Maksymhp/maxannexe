import androidx.compose.runtime.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.Base64

object Gemini {
    private val keyFile = File(Library.home, "gemini.key")
    var key by mutableStateOf(if (keyFile.isFile) keyFile.readText().trim() else "")
        private set
    var message by mutableStateOf("")

    fun saveKey(value: String) {
        key = value.trim()
        keyFile.writeText(key)
    }

    fun recognize(photo: File): String {
        check(key.isNotEmpty()) { "Вставте ключ Gemini в налаштуваннях" }
        return ask(photo)
    }

    private fun ask(photo: File): String {
        val prompt = "This image is usually a screenshot of a YouTube video. Copy the video title and channel name EXACTLY as visible, " +
            "keeping words like cover, remix, live and the original language. Never replace them with the original song or artist. " +
            "Reply with one line only: title channel. Only if no text is visible, identify the song: artist - title."
        require(photo.length() < 15_000_000) { "Фото завелике" }
        val mime = if (photo.extension.equals("png", true)) "image/png" else "image/jpeg"
        val data = Base64.getEncoder().encodeToString(photo.readBytes())
        val parts = JSONArray().put(JSONObject().put("text", prompt))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", mime).put("data", data)))
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))).toString()
        var last = ""
        for (model in listOf("gemini-3.8-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite")) {
            val request = HttpRequest.newBuilder(URI("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"))
                .header("Content-Type", "application/json").header("x-goog-api-key", key)
                .timeout(java.time.Duration.ofSeconds(60)).POST(HttpRequest.BodyPublishers.ofString(body)).build()
            val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() != 200) { last = "HTTP ${response.statusCode()}"; continue }
            return JSONObject(response.body()).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
        }
        error(last)
    }
}

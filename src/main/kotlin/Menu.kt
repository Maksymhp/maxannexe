import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpOffset
import java.io.File

const val FAVORITES = "Улюблене"
val DANGER = Color(0xFFE5484D)

/** Меню однієї або кількох пісень; «Додати до» відкриває список добірок у тому ж меню. */
@Composable
fun TrackMenu(open: Boolean, offset: DpOffset, tracks: List<Track>, screen: String, ask: (Pair<String, (String) -> Unit>) -> Unit, close: () -> Unit) {
    var adding by remember(open) { mutableStateOf(false) }
    DropdownMenu(open, close, offset = offset) {
        @Composable
        fun item(text: String, color: Color = Color.Unspecified, action: () -> Unit) =
            DropdownMenuItem({ Text(text, color = color) }, { close(); action() })
        val ids = tracks.map { it.id }
        if (adding) {
            item("＋ Нова добірка") { ask("Нова добірка" to { n -> Library.addTo(n, ids) }) }
            Library.lists.keys.filter { it != FAVORITES }.sorted().forEach { n -> item(n) { Library.addTo(n, ids) } }
        } else {
            DropdownMenuItem({ Text("Додати до  ›") }, { adding = true })
            val liked = ids.all { it in Library.lists[FAVORITES].orEmpty() }
            item(if (liked) "Прибрати з улюбленого" else "Улюблене") { Library.favorite(ids, !liked) }
            tracks.singleOrNull()?.takeIf { it.video }?.let { t ->
                item((if (t.asSong) "☑" else "☐") + " Пісня") { Library.toggleSong(t) }
            }
            if (screen in Library.lists && screen != FAVORITES) item("Прибрати з добірки") { Library.setList(screen, Library.lists[screen].orEmpty() - ids.toSet()) }
            item("Скопіювати") { copyFiles(tracks.map { File(it.file) }) }
            tracks.singleOrNull()?.let { t -> item("Перейменувати") { ask("Нова назва" to { n -> Library.rename(t.id, n) }) } }
            item("Видалити", DANGER) {
                if (Player.current?.id in ids) Player.stop()
                tracks.forEach(Library::delete)
            }
        }
    }
}

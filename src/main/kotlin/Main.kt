@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.PointerMatcher
import androidx.compose.foundation.onClick
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerButton
import java.io.File
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlin.system.exitProcess

private val pal get() = (if (Library.neon) NEON_PALETTES else PALETTES)[Library.theme]
private val btn get() = if (Library.button < 0) pal.accent
    else if (Library.neon) NEON_BUTTONS[Library.button] else if (Library.button < 6) PALETTES[Library.button].accent
    else if (Library.button == 6) Color.White else Color.Black
private val live get() = BRIGHTS[Library.bright]
private const val HOME = ""
private const val ALL = "*"
private const val SETTINGS = "?"
private const val FAV = "Улюблене"
private const val NET = "net"
private const val NOW = "now"
private const val CHARTS = "charts"

fun main() {
    javax.swing.UIManager.setLookAndFeel(javax.swing.UIManager.getSystemLookAndFeelClassName())
    Library.scan()
    application {
        Window(
            onCloseRequest = { exitProcess(0) },
            title = "Maxann",
            icon = painterResource("fox.png"),
            state = rememberWindowState(size = DpSize(1000.dp, 700.dp)),
        ) { App() }
    }
}

@Composable
fun App() {
    var screen by remember { mutableStateOf(HOME) }
    var ask by remember { mutableStateOf<Pair<String, (String) -> Unit>?>(null) }
    MaterialTheme(colorScheme = darkColorScheme(primary = btn, onPrimary = if (btn.luminance() > 0.4f) Color.Black else Color.White, surface = pal.card, onSurface = pal.text, onSurfaceVariant = pal.muted)) {
        Row(Modifier.fillMaxSize().background(pal.bg)) {
            AnimatedContent(
                targetState = screen,
                modifier = Modifier.weight(1f).fillMaxHeight(),
                transitionSpec = { (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { it / 6 } + fadeIn(tween(220))) togetherWith fadeOut(tween(90)) },
            ) { s ->
                val list = rememberLazyListState()
                LaunchedEffect(Unit) {
                    if (s == NOW) list.scrollToItem(Player.queue.indexOfFirst { it.id == Player.current?.id }.coerceAtLeast(0))
                }
                LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (s != HOME) Btn(Icons.Filled.ArrowBack) { screen = HOME }
                            val title = when (s) { HOME -> "Maxann"; ALL -> "Вся музика"; SETTINGS -> "Налаштування"; NET -> "Пошук"; NOW -> "Зараз грає"; CHARTS -> "Чарти"; else -> s }
                            Text(title, color = pal.text, fontSize = 24.sp)
                        }
                    }
                    items(Engine.jobs.values.toList()) { j ->
                        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(j.title, color = pal.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (j.error == null) Bar(j.percent / 100f)
                            else Text("Помилка: ${j.error}", color = live)
                        }
                    }
                    when (s) {
                        NOW -> items(Player.queue) { t -> Song(t, Player.queue, ALL, ask = { a -> ask = a }) }
                        NET, CHARTS -> {
                            if (s == NET) item { SearchFields() }
                            if (s == NET && Engine.batch.isNotEmpty()) {
                                if (Engine.batch.all { it.trackId != null || it.error != null } && Engine.batch.any { it.trackId != null })
                                    item { BatchHeader { a -> ask = a } }
                                items(Engine.batch, key = { "batch-${it.key}" }) { b -> BatchRow(b) { a -> ask = a } }
                            }
                            item { Text(Engine.status, color = pal.muted) }
                            items(Engine.results) { f ->
                                Card({ Engine.preview(f) }) {
                                    Text(f.title, Modifier.weight(1f), color = pal.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (Engine.preparing == f.id) CircularProgressIndicator(Modifier.size(24.dp))
                                    else if (Player.current?.id == f.id && Player.playing) Equalizer()
                                    if (Library.tracks.any { it.id == f.id }) Icon(Icons.Filled.Check, null, tint = pal.accent)
                                    else Btn(Icons.Filled.Download, pal.accent) { Engine.download(f) }
                                }
                            }
                        }
                        HOME -> {
                            item { Folder("Вся музика", Library.tracks.size) { screen = ALL } }
                            item { Folder(FAV, Library.lists[FAV]?.size ?: 0) { screen = FAV } }
                            item { Folder("Чарти", null) { screen = CHARTS; Engine.load("charts") } }
                            items(Library.lists.keys.filter { it != FAV }) { n -> Folder(n, Library.lists[n]?.size ?: 0) { screen = n } }
                        }
                        SETTINGS -> item { Settings() }
                        else -> {
                            val shown = if (s == ALL) Library.tracks
                            else Library.lists[s].orEmpty().mapNotNull { id -> Library.tracks.find { it.id == id } }
                            items(shown, key = { it.id }) { t -> Song(t, shown, s, ask = { a -> ask = a }) }
                            if (s != ALL && s != FAV && s in Library.lists) item {
                                TextButton({ screen = HOME; Library.dropList(s) }) { Text("Видалити добірку") }
                            }
                        }
                    }
                }
            }
            PlayerBar(
                onSettings = { screen = SETTINGS },
                onSearch = { screen = NET },
                onNow = { if (Player.current != null) screen = NOW },
                onNew = { ask = "Нова добірка" to { n -> if (n !in Library.lists) Library.setList(n, emptyList()) } },
            )
        }
        ask?.let { (title, done) ->
            var text by remember(title) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { ask = null },
                title = { Text(title) },
                text = { OutlinedTextField(text, { text = it }, singleLine = true) },
                confirmButton = { TextButton({ if (text.isNotBlank()) done(text.trim()); ask = null }) { Text("Готово") } },
            )
        }
    }
}

@Composable
private fun Btn(icon: ImageVector, tint: Color = btn, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, null, tint = tint) }
}

@Composable
private fun Card(onClick: () -> Unit, icon: ImageVector = Icons.Filled.MusicNote, small: Boolean = true, onMenu: () -> Unit = {}, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(if (small) 12.dp else 20.dp)).background(pal.card)
            .onClick(matcher = PointerMatcher.mouse(PointerButton.Secondary), onClick = onMenu)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = if (small) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(if (small) 28.dp else 48.dp).clip(RoundedCornerShape(if (small) 8.dp else 14.dp)).background(pal.card2), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(if (small) 16.dp else 24.dp), tint = btn)
        }
        content()
    }
}

@Composable
private fun Folder(name: String, count: Int?, open: () -> Unit) = Card(open, small = false, icon = when (name) {
    "Вся музика" -> Icons.Filled.LibraryMusic
    FAV -> Icons.Filled.Favorite
    "Чарти" -> Icons.Filled.TrendingUp
    else -> Icons.Filled.QueueMusic
}) {
    Text(name, Modifier.weight(1f), color = pal.text)
    if (count != null) Text("$count", color = pal.muted)
}

@Composable
private fun Song(t: Track, queue: List<Track>, screen: String, ask: (Pair<String, (String) -> Unit>) -> Unit) {
    val active = Player.current?.id == t.id
    val color by animateColorAsState(if (active) live else pal.text)
    var menu by remember { mutableStateOf(false) }
    Box {
    Card({ Player.play(t, queue) }, onMenu = { menu = true }) {
        Text(t.title, Modifier.weight(1f), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (active && Player.playing) Equalizer()
    }
            DropdownMenu(menu, { menu = false }) {
                fun close(action: () -> Unit): () -> Unit = { menu = false; action() }
                (listOf(FAV) + Library.lists.keys.filter { it != FAV }).forEach { n ->
                    DropdownMenuItem({ Text("Додати: $n") }, close { Library.setList(n, Library.lists[n].orEmpty() + t.id) })
                }
                if (screen != ALL) DropdownMenuItem({ Text("Прибрати з добірки") }, close { Library.setList(screen, Library.lists[screen].orEmpty() - t.id) })
                DropdownMenuItem({ Text("Скопіювати") }, close { copyFile(File(t.file)) })
                DropdownMenuItem({ Text("Перейменувати") }, close { ask("Нова назва" to { n -> Library.rename(t.id, n) }) })
                DropdownMenuItem({ Text("Видалити файл назавжди") }, close { if (active) Player.stop(); Library.delete(t) })
            }
        }
}

@Composable
private fun Equalizer() {
    val anim = rememberInfiniteTransition()
    val bars = listOf(500, 700, 600).map { ms ->
        anim.animateFloat(0.2f, 1f, infiniteRepeatable(tween(ms), RepeatMode.Reverse))
    }
    val color = live
    Canvas(Modifier.size(13.dp, 18.dp)) {
        val w = 3.dp.toPx()
        bars.forEachIndexed { i, v ->
            val h = size.height * v.value
            drawRect(color, Offset(i * (w + 2.dp.toPx()), size.height - h), Size(w, h))
        }
    }
}

@Composable
private fun Dots(title: String, colors: List<Color>, pick: (Int) -> Unit) {
    Column {
        Text(title, color = pal.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
            colors.forEachIndexed { i, c -> Box(Modifier.size(36.dp).clip(CircleShape).background(c).clickable { pick(i) }) }
        }
    }
}

@Composable
private fun PlayerBar(onSettings: () -> Unit, onSearch: () -> Unit, onNew: () -> Unit, onNow: () -> Unit) {
    Column(Modifier.width(380.dp).fillMaxHeight().background(pal.card).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Btn(Icons.Filled.PlaylistAdd, onClick = onNew)
            IconButton(onSearch, Modifier.size(56.dp)) { Icon(Icons.Filled.Public, null, Modifier.size(34.dp), tint = btn) }
            Btn(Icons.Filled.Settings, onClick = onSettings)
        }
        Bar(Library.volume, onChange = { Player.volume(it) }, onDone = { Library.save() })
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(painterResource("cover.jpg"), null, Modifier.sizeIn(maxWidth = 280.dp, maxHeight = 280.dp).aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
        }
        Text(Player.current?.title ?: "", color = live, fontSize = 18.sp, maxLines = 1, modifier = Modifier.padding(top = 16.dp).basicMarquee())
        Seek()
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Btn(Icons.Filled.Shuffle, if (Player.shuffle) btn else pal.muted) { Player.shuffle = !Player.shuffle }
            Btn(Icons.Filled.SkipPrevious) { Player.step(-1) }
            FilledIconButton({ Player.toggle() }, Modifier.size(64.dp)) {
                Icon(if (Player.playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, null, Modifier.size(36.dp))
            }
            Btn(Icons.Filled.SkipNext) { Player.step(1) }
            Btn(Icons.Filled.QueueMusic, onClick = onNow)
        }
    }
}

/** Власна лінія: без крапки в кінці та без проміжків біля риски. */
@Composable
private fun Bar(value: Float, modifier: Modifier = Modifier, onChange: ((Float) -> Unit)? = null, onDone: () -> Unit = {}) {
    val color = btn
    val track = pal.card2
    val change by rememberUpdatedState(onChange)
    val input = if (onChange == null) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            var p = awaitFirstDown()
            while (p.pressed) {
                change?.invoke((p.position.x / size.width).coerceIn(0f, 1f))
                p.consume()
                p = awaitPointerEvent().changes.firstOrNull { it.id == p.id } ?: break
            }
            onDone()
        }
    }
    Canvas(modifier.fillMaxWidth().height(if (onChange == null) 6.dp else 28.dp).then(input)) {
        val h = 6.dp.toPx()
        val y = (size.height - h) / 2
        val x = size.width * value.coerceIn(0f, 1f)
        val round = CornerRadius(h / 2)
        drawRoundRect(track, Offset(0f, y), Size(size.width, h), round)
        drawRoundRect(color, Offset(0f, y), Size(x, h), round)
        if (onChange != null) {
            val w = 4.dp.toPx()
            drawRoundRect(color, Offset((x - w / 2).coerceIn(0f, size.width - w), 2.dp.toPx()), Size(w, size.height - 4.dp.toPx()), CornerRadius(w / 2))
        }
    }
}

@Composable
private fun Seek() {
    Bar(Player.position, onChange = { Player.seek(it) })
}

@Composable
private fun SearchFields() {
    val video = Engine.videoMode
    val fill by animateColorAsState(if (video) btn.copy(alpha = 0.35f) else pal.card2)
    fun photos(files: List<File>) {
        if (files.isEmpty()) return
        if (video) Engine.videoPhoto(files.first()) else Engine.batch(files.take(10))
    }
    fun go() { if (video) Engine.videoEnter() else Engine.load("search") }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextField(
            if (video) Engine.videoUrl else Engine.query,
            { if (video) Engine.setVideo(it) else Engine.query = it },
            Modifier.fillMaxWidth().pasteImage { photos(listOf(it)) },
            singleLine = true,
            shape = RoundedCornerShape(28.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = fill, unfocusedContainerColor = fill,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            keyboardActions = KeyboardActions(onSearch = { go() }),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FilledIconButton({ photos(pickPhotos()) }, Modifier.size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = pal.card2, contentColor = btn)) {
                Icon(Icons.Filled.Image, null, Modifier.size(30.dp))
            }
            FilledIconButton({ Engine.videoMode = !video }, Modifier.size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = fill, contentColor = if (video) pal.text else btn)) {
                Icon(Icons.Filled.Videocam, null, Modifier.size(30.dp))
            }
        }
        if (video) {
            Text(Engine.videoMessage, color = pal.muted)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Engine.heights.forEach { h ->
                    Button({ pickFolder(Library.dir.parentFile)?.let { Engine.video(h, it) } }, Modifier.weight(1f), contentPadding = PaddingValues(0.dp)) {
                        Text("${h}p", fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
        if (Gemini.message.isNotEmpty()) Text(Gemini.message, color = live)
    }
}

@Composable
private fun BatchHeader(ask: (Pair<String, (String) -> Unit>) -> Unit) {
    val done = Engine.batch.mapNotNull { item -> Library.tracks.find { it.id == item.trackId } }
    var menu by remember { mutableStateOf(false) }
    var sure by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            Button({ menu = true }) { Text("Додати до плейлиста") }
            DropdownMenu(menu, { menu = false }) {
                fun addTo(n: String) = Library.setList(n, Library.lists[n].orEmpty() + done.map { it.id })
                (listOf("Улюблене") + Library.lists.keys.filter { it != "Улюблене" }).forEach { n ->
                    DropdownMenuItem({ Text(n) }, { menu = false; addTo(n) })
                }
                DropdownMenuItem({ Text("Новий плейлист…") }, { menu = false; ask("Нова добірка" to { n -> addTo(n) }) })
            }
        }
        Button({ copyFiles(done.map { File(it.file) }) }) { Text("Скопіювати") }
        Button({
            if (!sure) sure = true else {
                if (done.any { it.id == Player.current?.id }) Player.stop()
                done.forEach(Library::delete)
                Engine.clearBatch()
            }
        }) { Text(if (sure) "Точно видалити?" else "Видалити") }
    }
}

@Composable
private fun BatchRow(item: BatchItem, ask: (Pair<String, (String) -> Unit>) -> Unit) {
    val track = Library.tracks.find { it.id == item.trackId }
    if (track != null) {
        Song(track, Engine.batch.mapNotNull { b -> Library.tracks.find { it.id == b.trackId } }, "*", ask)
        return
    }
    val color = if (item.error != null) Color(0xFFE5484D) else pal.muted
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(pal.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, Modifier.weight(1f), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.error != null) Btn(Icons.Filled.Delete, color) { Engine.removeFromBatch(item.key) }
        }
        if (item.error == null) Bar(item.percent / 100f)
        else Text(item.error, color = color, fontSize = 12.sp, maxLines = 2)
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(pal.card).animateContentSize()) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp), Arrangement.SpaceBetween) {
            Text(title, color = pal.text)
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = btn)
        }
        if (open) Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
private fun Settings() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Section("Колір") {
            Dots("Тема", PALETTES.indices.map { if (it == 6) Color.White else if (it == 7) Color.Black else (if (Library.neon) NEON_PALETTES else PALETTES)[it].accent }) { Library.theme = it; Library.save() }
            Dots("Кнопки", (0..7).map { if (Library.neon) NEON_BUTTONS[it] else if (it == 6) Color.White else if (it == 7) Color.Black else PALETTES[it].accent }) { Library.button = it; Library.save() }
            Dots("Активна пісня", BRIGHTS) { Library.bright = it; Library.save() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Неон", Modifier.weight(1f), color = pal.text)
                Switch(Library.neon, { Library.neon = it; Library.save() })
            }
        }
        Section("Папка для пісень") {
            Text(Library.dir.path, color = pal.muted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ pickFolder(Library.dir)?.let { Library.dir = it; Library.save(); Library.scan() } }) { Text("Папка за замовчуванням") }
                Button({ Library.scan() }) { Text("Сканувати") }
            }
        }
        Section("Ключ Gemini") {
            var key by remember { mutableStateOf(Gemini.key) }
            var saved by remember { mutableStateOf(false) }
            OutlinedTextField(key, { key = it; saved = false }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
            Button({ Gemini.saveKey(key); saved = true }) { Text(if (saved) "Збережено ✓" else "Зберегти") }
        }
        Section("Оновлення") {
            Button({ Engine.update() }) { Text("Оновити yt-dlp") }
            Text(Engine.status, color = pal.muted)
        }
    }
}

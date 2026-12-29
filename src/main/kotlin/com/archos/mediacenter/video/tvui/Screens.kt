@file:OptIn(ExperimentalFoundationApi::class)

package com.archos.mediacenter.video.tvui

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

enum class Tab(val label: String) { HOME("Home"), FILMS("Films"), SERIES("Series"), COLLECTIONS("Collections"), FILES("Files") }

class Page(val id: Int, val tab: Tab?, val item: Item?, first: String) {
    val focus = FocusMemory(first)
}

data class PanelItem(val name: String, val sub: String, val icon: String?, val on: Boolean = false, val act: () -> Unit)
data class Panel(val title: String, val sub: String, val items: List<PanelItem>)

/** Everything the screens share: where you are, what is in the library, the panel on the right. */
@Stable
class TvState(val repo: TvRepo, val scope: CoroutineScope) {
    private var count = 0
    private fun page(tab: Tab?, item: Item?, first: String) = Page(count++, tab, item, first)

    var library by mutableStateOf<Library?>(null)
    val pages = mutableStateListOf(page(Tab.HOME, null, "hero-play"))
    var panel by mutableStateOf<Panel?>(null)
    var note by mutableStateOf("")
    var textSize by mutableStateOf(1f)
    var sort by mutableStateOf("Name")
    var genre by mutableStateOf("All")
    var hideWatched by mutableStateOf(false)
    var privateMode by mutableStateOf(repo.privateMode)
    var onTextSize: (Float) -> Unit = {}
    var onLeave: () -> Unit = {}
    private var again = false
    private var busy = false

    /** One read at a time; anything that changes meanwhile gives one more read at the end. */
    fun refresh() {
        privateMode = repo.privateMode
        if (busy) { again = true; return }
        busy = true
        scope.launch {
            do {
                again = false
                runCatching { repo.library() }.onSuccess { library = it }.onFailure { android.util.Log.e("NovaTvUi", "library", it) }
                if (again) delay(1500)
            } while (again)
            busy = false
        }
    }

    fun tab(tab: Tab) {
        genre = "All"
        val p = page(tab, null, "tab-${tab.name}")
        pages.clear(); pages.add(p)
    }

    fun open(item: Item) { pages.add(page(null, item, "hero-play")) }

    /** false when there is nowhere to go back to */
    fun back(): Boolean {
        if (pages.size > 1) {
            pages.removeAt(pages.lastIndex)
            pages.last().focus.let { it.want = it.last }
            return true
        }
        val here = pages.last()
        if (here.tab != Tab.HOME) { tab(Tab.HOME); return true }
        if (library?.empty == false && !here.focus.last.startsWith("hero")) { here.focus.top++; here.focus.want = "hero-play"; return true }
        return false
    }

    fun show(item: Item): Item? = when (item.kind) {
        Kind.SHOW -> item
        Kind.EPISODE -> library?.shows?.firstOrNull { it.showId == item.showId }
        else -> null
    }

    /** the same thing after a refresh, so a page shows the new state */
    fun fresh(item: Item): Item {
        val l = library ?: return item
        val pool = when (item.kind) {
            Kind.SHOW -> l.shows
            Kind.COLLECTION -> l.collections
            else -> l.films + l.watching + l.added + l.played
        }
        return pool.firstOrNull { it.key == item.key } ?: item
    }

    fun watched(item: Item, on: Boolean) = scope.launch {
        if (item.kind == Kind.SHOW) repo.episodes(item).filter { it.watched != on }.forEach { repo.setWatched(it, on) } else repo.setWatched(item, on)
        note = if (on) "Marked as watched" else "Marked as not watched"
        delay(400); refresh()
    }

    fun favourite(item: Item) = scope.launch {
        val target = show(item) ?: item
        repo.setPinned(target, !target.pinned)
        note = if (target.pinned) "Removed from favourites" else "Added to favourites"
        delay(400); refresh()
    }

    fun more(item: Item) {
        val video = item.kind == Kind.FILM || item.kind == Kind.EPISODE || item.kind == Kind.FILE
        val shut = { f: () -> Unit -> { panel = null; f() } }
        val fav = show(item) ?: item
        panel = Panel(item.title, item.sub, buildList {
            if (video) add(PanelItem(if (item.progress > 0f) "Resume" else "Play", item.left, Icons.PLAY, act = shut { repo.play(item, false) }))
            if (video && item.progress > 0f) add(PanelItem("Play from the start", "", Icons.RESTART, act = shut { repo.play(item, true) }))
            if (pages.last().item?.key != item.key && pages.last().item?.showId.let { it == null || it != item.showId || item.showId < 0 })
                add(PanelItem("Details", "", Icons.INFO, act = shut { open(item) }))
            if (fav.kind == Kind.FILM || fav.kind == Kind.SHOW)
                add(PanelItem(if (fav.pinned) "Remove from favourites" else "Add to favourites", if (fav.key != item.key) "The whole series" else "", Icons.HEART, act = shut { favourite(item) }))
            add(PanelItem(if (item.watched) "Mark as not watched" else "Mark as watched", if (item.kind == Kind.SHOW) "Every episode" else if (item.kind == Kind.COLLECTION) "Every film in it" else "", Icons.CHECK, act = shut { watched(item, !item.watched) }))
            if (video) add(PanelItem("Find subtitles", "OpenSubtitles", Icons.SUBS, act = shut { repo.act(item, Act.SUBTITLES) }))
            if (item.kind != Kind.COLLECTION) add(PanelItem(if (item.kind == Kind.FILE) "Find the right match" else "Change the match", if (item.kind == Kind.FILE) "Search for the film or series" else "If this is the wrong one", Icons.WAND, act = shut { repo.act(item, Act.MATCH) }))
            add(PanelItem("Everything else", "Lists, posters, trailers, delete: Nova's current page", Icons.DOTS, act = shut { repo.act(item, Act.OLD_PAGE) }))
        })
    }
}

private class Section(val key: String, val top: Int = 36, val content: @Composable () -> Unit)

// ---- frame around every screen

@Composable
fun TvApp(state: TvState) {
    BackHandler(state.panel == null) { if (!state.back()) state.onLeave() }
    val saved = rememberSaveableStateHolder()
    Box(Modifier.fillMaxSize().background(Ink.page)) {
        val page = state.pages.last()
        saved.SaveableStateProvider(page.id) {
            CompositionLocalProvider(LocalFocus provides page.focus) {
                when {
                    state.library == null -> Loading()
                    page.tab == Tab.HOME && state.library!!.empty -> Empty(state)
                    page.tab == Tab.HOME -> Home(state)
                    page.tab == Tab.FILES -> Files(state)
                    page.tab != null -> Grid(state, page.tab)
                    page.item!!.kind == Kind.COLLECTION -> CollectionPage(state, page.item)
                    state.show(page.item) != null -> SeriesPage(state, state.show(page.item)!!, page.item.takeIf { it.kind == Kind.EPISODE })
                    else -> FilmPage(state, page.item)
                }
            }
        }
        if (state.note.isNotEmpty()) {
            LaunchedEffect(state.note) { delay(2600); state.note = "" }
            Box(Modifier.align(Alignment.BottomStart).padding(start = 41.dp, bottom = 34.dp).clip(RoundedCornerShape(14.dp)).background(Color.White).padding(horizontal = 26.dp, vertical = 15.dp)) {
                Words(state.note, 18, 24, weight = 600, color = Color(0xFF1C1C1F))
            }
        }
    }
    state.panel?.let { SidePanel(it) { state.panel = null } }
}

@Composable
private fun Loading() = Box(Modifier.fillMaxSize(), Alignment.Center) { Words("Opening your library", 20, 28, color = Ink.soft) }

/** Sections from top to bottom. The one you are in always sits at the same height. */
@Composable
private fun Sections(list: List<Section>) {
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val memory = LocalFocus.current
    LaunchedEffect(memory.top) { if (memory.top > 0) state.scrollToItem(0) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides StayPut) {
        LazyColumn(Modifier.fillMaxSize(), state, PaddingValues()) {
            itemsIndexed(list, { _, s -> s.key }) { i, s ->
                Box(Modifier.fillMaxWidth().onFocusChanged {
                    if (it.hasFocus) scope.launch { state.animateScrollToItem(i, with(density) { -s.top.dp.roundToPx() }) }
                }) { s.content() }
            }
        }
    }
}

@Composable
private fun Part(title: String, line: Boolean, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (line) Box(Modifier.padding(horizontal = 41.dp).fillMaxWidth().height(1.dp).background(Ink.line))
        Spacer(Modifier.height(if (line) 35.dp else 36.dp))
        if (title.isNotEmpty()) Heading(title)
        content()
        Spacer(Modifier.height(52.dp))
    }
}

@Composable
private fun Tiles(state: TvState, row: String, items: List<Item>, resume: Boolean = false, onClick: (Item) -> Unit = { state.open(it) }) {
    Strip(remember(items) { items.distinctBy { it.key } }, 346, 26, 195, { it.key }) { Tile(it, "$row-${it.key}", resume, { state.more(it) }) { onClick(it) } }
}

@Composable
private fun Boxes(row: String, items: List<BoxItem>) = Strip(items, 346, 26, 104, { it.name + it.sub }) { FactBox(it, "$row-${it.name}-${it.sub}") }

private fun MutableList<Section>.tiles(state: TvState, title: String, items: List<Item>, resume: Boolean = false, line: Boolean = true) {
    if (items.isNotEmpty()) add(Section(title) { Part(title, line) { Tiles(state, title, items, resume) } })
}

private fun MutableList<Section>.boxes(title: String, items: List<BoxItem>, line: Boolean = true) {
    if (items.isNotEmpty()) add(Section(title) { Part(title, line) { Boxes(title, items) } })
}

@Composable
private fun Bar(state: TvState, overPicture: Boolean) {
    var clock by remember { mutableStateOf(state.repo.clock()) }
    var scan by remember { mutableStateOf(state.repo.scanning()) }
    LaunchedEffect(Unit) { while (isActive) { delay(2000); clock = state.repo.clock(); scan = state.repo.scanning() } }
    val tab = state.pages.last().tab
    TopBar(
        buildList {
            add(TabItem("tab-search", "Search", Icons.SEARCH) { state.repo.open(Place.SEARCH) })
            Tab.entries.forEach { t ->
                if (t == Tab.FILES) add(TabItem("tab-lists", "Lists") { state.repo.open(Place.LISTS) })
                add(TabItem("tab-${t.name}", t.label, on = t == tab) { if (t != tab) state.tab(t) })
            }
            add(TabItem("tab-settings", "Settings", Icons.COG) { state.repo.open(Place.SETTINGS) })
        },
        clock, line(scan, "Private mode".takeIf { state.privateMode }).ifEmpty { null }, overPicture,
    )
}

// ---- the big picture

private data class Fact(val a: String, val b: String, val codes: List<String> = emptyList())

@Composable
private fun Hero(
    item: Item, badge: String, buttons: List<List<Button>>, facts: List<Fact>, tracks: Tracks? = null,
    bar: (@Composable () -> Unit)? = null, dots: Pair<Int, Int>? = null, onSide: ((Int) -> Unit)? = null,
) {
    Box(Modifier.fillMaxWidth().height(860.dp).background(Color(0xFF0C0C0E))) {
        Crossfade(item.backdrop ?: "", animationSpec = tween(500), label = "picture") { path ->
            if (path.isNotEmpty()) BigPicture(path, bar != null, Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Color(0xFF4A4A4F), Ink.page))), Alignment.TopCenter) {
                Mark(Icons.FILM, 210, Color(0xFF77777C), .9f, modifier = Modifier.padding(top = 230.dp))
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.radialGradient(listOf(Color(0x8C08080A), Color.Transparent), Offset(0f, with(LocalDensity.current) { 600.dp.toPx() }), with(LocalDensity.current) { 700.dp.toPx() })))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 41.dp, bottom = 232.dp), Arrangement.spacedBy(14.dp)) {
            if (badge.isNotEmpty()) Box(Modifier.clip(CircleShape).background(Color(0x80141416)).padding(horizontal = 13.dp, vertical = 4.dp)) { Words(badge, 17, 22, weight = 600) }
            val size = when { item.title.length > 44 -> 46; item.title.length > 26 -> 60; else -> 77 }
            Words(item.title, size, (size * 1.05f).toInt(), Modifier.width(1100.dp), weight = 700, color = Color.White, lines = 2)
        }
        Row(Modifier.align(Alignment.BottomStart).padding(start = 41.dp, end = 41.dp, bottom = 66.dp).fillMaxWidth(), Arrangement.spacedBy(30.dp)) {
            val memory = LocalFocus.current
            // left of the first button and right of the last one change the film
            Box(if (onSide == null) Modifier else Modifier.onPreviewKeyEvent { e ->
                val step = when {
                    e.type != KeyEventType.KeyDown -> 0
                    e.key == Key.DirectionLeft && buttons.any { it.first().id == memory.last } -> -1
                    e.key == Key.DirectionRight && buttons.any { it.last().id == memory.last } -> 1
                    else -> 0
                }
                if (step != 0) onSide(step)
                step != 0
            }) { Buttons(buttons) }
            Column(Modifier.weight(1f).height(138.dp), Arrangement.SpaceBetween) {
                Words(item.note, 20, 29, Modifier.heightIn(max = 87.dp), color = Color(0xFFEBEBED), lines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Words(item.sub, 13, 20, weight = 500, color = Color(0xFFD3D3D7))
                    if (item.rating > 0f) Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Mark(Icons.SCORE, 14, Color(0xFFFFC94D), .5f, true)
                        Words(String.format(Locale.getDefault(), "%.1f", item.rating), 13, 20, weight = 500, color = Color(0xFFD3D3D7))
                    }
                    if (item.age.isNotEmpty()) Outlined(item.age)
                    item.tags.forEachIndexed { i, t ->
                        if (i == 0 && t.icon == Icons.SCREEN) Solid(t.text)
                        else if (t.icon == Icons.CHIP) Outlined(t.text)
                        else SmallTag(if (tracks != null && (t.icon == Icons.WAVE || t.icon == Icons.DOME) && tracks.sound.isNotEmpty()) t.copy(text = "${t.text} ${tracks.sound[0].channels}".trim()) else t, 13, 16, Color(0xFFD3D3D7))
                    }
                    if (tracks?.subtitles?.isNotEmpty() == true) Outlined("CC")
                }
            }
            Column(Modifier.width(340.dp).padding(start = 14.dp, top = 3.dp), Arrangement.spacedBy(5.dp)) {
                facts.filter { it.b.isNotBlank() || it.codes.isNotEmpty() }.take(4).forEach { f ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Words(f.a, 15, 21, color = Color.White.copy(alpha = .66f))
                        if (f.b.isNotBlank()) Words(f.b, 15, 21, color = Color(0xFFEBEBED), lines = 2)
                        f.codes.take(4).forEach { Outlined(it) }
                    }
                }
            }
        }
        if (dots != null && dots.second > 1) {
            SideArrow(true, Modifier.padding(start = 3.dp, top = 330.dp).height(200.dp))
            SideArrow(false, Modifier.align(Alignment.TopEnd).padding(end = 3.dp, top = 330.dp).height(200.dp))
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), Arrangement.spacedBy(12.dp)) {
                repeat(dots.second) { Box(Modifier.size(10.dp).clip(CircleShape).background(if (it == dots.first) Color.White else Color.White.copy(alpha = .38f))) }
            }
        }
        bar?.invoke()
    }
}

private fun trackFacts(d: Details?, t: Tracks?): List<Fact> = listOf(
    Fact("Starring", d?.cast?.take(3)?.joinToString(", ") { it.name }.orEmpty()),
    Fact("Director", d?.directors.orEmpty()),
    Fact("Audio", "", t?.sound?.map { it.code }?.filter { it.isNotEmpty() && it != "UND" }?.distinct().orEmpty()),
)

// ---- Home

@Composable
private fun Home(state: TvState) {
    val lib = state.library!!
    val featured = lib.featured.ifEmpty { (lib.watching + lib.added + lib.films).take(1) }
    var at by remember { mutableIntStateOf(0) }
    // coming from the empty page, once the first film has turned up
    val memory = LocalFocus.current
    LaunchedEffect(Unit) { if (memory.last.startsWith("start") || memory.want?.startsWith("start") == true) memory.want = "hero-play" }
    Sections(buildList {
        val now = featured.getOrNull(at.coerceIn(0, (featured.size - 1).coerceAtLeast(0)))
        if (now == null) add(Section("hero", 0) { Column { Bar(state, false); Spacer(Modifier.height(40.dp)) } })
        else add(Section("hero", 0) {
            val fav = (state.show(now) ?: now).pinned
            val details by produce(now.key) { state.repo.details(now) }
            Hero(
                now, if (now.progress > 0f) "Continue watching" else if (lib.added.any { it.key == now.key }) "Recently added" else "From your library",
                listOf(
                    listOf(Button("hero-play", if (now.progress > 0f) "Resume" else "Play", Icons.PLAY, main = true) { state.repo.play(now, false) }),
                    listOf(Button("hero-fav", "Favourite", Icons.HEART, on = fav) { state.favourite(now) }, Button("hero-info", "Details", Icons.INFO) { state.open(now) }),
                ),
                trackFacts(details, null), bar = { Bar(state, true) }, dots = at to featured.size,
                onSide = { if (featured.size > 1) at = (at + it + featured.size) % featured.size },
            )
        })
        tiles(state, "Continue watching", lib.watching, resume = true, line = false)
        tiles(state, "Favourites", lib.pinned)
        tiles(state, "Recently added", lib.added)
        tiles(state, "Recently played", lib.played)
        tiles(state, "Films", lib.films.take(40))
        tiles(state, "Series", lib.shows.take(40))
        boxes("Browse", listOf(
            BoxItem("By genre", "Films and series", Icons.MASK) { state.tab(Tab.FILMS); genres(state, lib.films) },
            BoxItem("By year", "Newest first", Icons.DATE) { state.tab(Tab.FILMS); state.sort = "Year" },
            BoxItem("By rating", "Best first", Icons.STAR) { state.tab(Tab.FILMS); state.sort = "Rating" },
            BoxItem("Episodes by date", "Newest first", Icons.CLOCK) { state.repo.open(Place.EPISODES_BY_DATE) },
            BoxItem("Anime", "Films and series", Icons.FILM) { state.repo.open(Place.ANIME) },
            BoxItem("Collections", count(lib.collections.size, "collection"), Icons.STACK) { state.tab(Tab.COLLECTIONS) },
        ))
        boxes("Files and folders", fileBoxes(state))
        boxes("Nova", novaBoxes(state))
    })
}

private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

private fun fileBoxes(state: TvState) = listOf(
    BoxItem("Network", "NAS and shared folders", Icons.NET) { state.repo.open(Place.NETWORK) },
    BoxItem("This TV", "Internal and USB storage", Icons.FOLDER) { state.repo.open(Place.STORAGE) },
    BoxItem("Not matched", count(state.library?.unmatched ?: 0, "file"), Icons.FILM) { state.repo.open(Place.UNMATCHED) },
    BoxItem("Lists", "Yours and Trakt's", Icons.LIST) { state.repo.open(Place.LISTS) },
)

private fun novaBoxes(state: TvState) = listOf(
    BoxItem("Settings", "", Icons.COG) { state.repo.open(Place.SETTINGS) },
    BoxItem("Rescan", "Look for new files", Icons.SYNC) { state.repo.open(Place.RESCAN); state.note = "Looking for new files" },
    BoxItem("Text size", when { state.textSize > 1.2f -> "Larger"; state.textSize > 1.05f -> "Large"; else -> "Normal" }, Icons.TEXT) {
        state.textSize = when { state.textSize > 1.2f -> 1f; state.textSize > 1.05f -> 1.25f; else -> 1.12f }
        state.onTextSize(state.textSize)
    },
    BoxItem("Private mode", if (state.privateMode) "On, nothing is remembered" else "Off", Icons.LOCK) { state.repo.open(Place.PRIVATE_MODE); state.privateMode = state.repo.privateMode },
    BoxItem("Old Nova screens", "Nova as it is today", Icons.HOME) { state.repo.open(Place.OLD_SCREENS) },
    BoxItem("Help and FAQ", "", Icons.HELP) { state.repo.open(Place.HELP) },
)

@Composable
private fun Empty(state: TvState) {
    LaunchedEffect(Unit) { state.pages.last().focus.want = "start-Network-NAS and shared folders" }
    Sections(listOf(
        Section("head", 0) {
            Column {
                Bar(state, false)
                Words("Your library is empty", 38, 46, Modifier.padding(start = 41.dp, top = 150.dp), weight = 700)
                Words("Add a folder from your NAS or a drive and Nova will find the films and series in it. They show up here as it goes.", 20, 29, Modifier.padding(start = 41.dp, top = 12.dp, bottom = 40.dp).width(900.dp), color = Ink.soft, lines = 3)
                Boxes("start", fileBoxes(state).take(2) + novaBoxes(state).take(2))
                Spacer(Modifier.height(60.dp))
            }
        },
    ))
}

@Composable
private fun Files(state: TvState) = Sections(listOf(
    Section("bar", 0) { Column { Bar(state, false); Spacer(Modifier.height(36.dp)); Heading("Places"); Boxes("files", fileBoxes(state)); Spacer(Modifier.height(52.dp)) } },
    Section("nova", 400) { Part("Nova", true) { Boxes("nova", novaBoxes(state)) } },
))

// ---- Films, Series, Collections

private val sorts = listOf("Name", "Date added", "Year", "Length", "Rating")

private fun genres(state: TvState, items: List<Item>) {
    val all = listOf("All") + items.flatMap { it.genres }.distinct().sorted()
    state.panel = Panel("Genre", "Show one kind only.", all.map { g -> PanelItem(g, "", null, g == state.genre) { state.panel = null; state.genre = g } })
}

@Composable
private fun Grid(state: TvState, tab: Tab) {
    val lib = state.library!!
    val all = when (tab) { Tab.SERIES -> lib.shows; Tab.COLLECTIONS -> lib.collections; else -> lib.films }
    val plain = tab == Tab.COLLECTIONS
    val shown = remember(all, state.sort, state.genre, state.hideWatched) {
        val by: Comparator<Item> = when (if (plain) "Name" else state.sort) {
            "Date added" -> compareByDescending { it.added }
            "Year" -> compareByDescending { it.year }
            "Length" -> compareBy { it.minutes }
            "Rating" -> compareByDescending { it.rating }
            else -> Comparator { _, _ -> 0 } // already by name, the way Nova sorts names
        }
        all.filter { (plain || state.genre == "All" || state.genre in it.genres) && !(state.hideWatched && it.watched) }
            .sortedWith(compareByDescending<Item> { it.pinned }.then(by))
    }
    val word = when (tab) { Tab.SERIES -> "series"; Tab.COLLECTIONS -> "collection"; else -> "film" }
    Sections(buildList {
        add(Section("bar", 0) {
            Column {
                Bar(state, false)
                Spacer(Modifier.height(36.dp))
                Chips(
                    buildList {
                        if (!plain) {
                            add(ChipItem("chip-sort", "Sort", state.sort) {
                                state.panel = Panel("Sort", "Favourites always come first.", sorts.filter { tab == Tab.FILMS || it != "Length" }.map { s -> PanelItem(s, "", null, s == state.sort) { state.panel = null; state.sort = s } })
                            })
                            add(ChipItem("chip-genre", "Genre", state.genre) { genres(state, all) })
                        }
                        add(ChipItem("chip-watched", "Watched", if (state.hideWatched) "Hidden" else "Shown") { state.hideWatched = !state.hideWatched })
                    },
                    "${if (word == "series") "${shown.size} series" else count(shown.size, word)}, ${shown.count { !it.watched }} not watched",
                )
                Spacer(Modifier.height(36.dp))
                if (shown.isEmpty()) Words(if (all.isEmpty()) "Nothing here yet." else "Nothing fits these choices.", 20, 28, Modifier.padding(41.dp), color = Ink.soft)
            }
        })
        shown.chunked(5).forEachIndexed { i, row ->
            add(Section("row$i", if (i == 0) 210 else 330) {
                Row(Modifier.padding(start = 41.dp, bottom = 48.dp), Arrangement.spacedBy(26.dp)) {
                    row.forEach { Tile(it, "grid-${it.key}", false, { state.more(it) }) { state.open(it) } }
                }
            })
        }
    })
}

// ---- pages

@Composable
private fun <T> produce(vararg keys: Any?, read: suspend () -> T?) = produceState<T?>(null, *keys) { value = null; value = runCatching { read() }.getOrNull() }

private fun MutableList<Section>.cast(d: Details?) {
    val people = d?.cast.orEmpty()
    if (people.isNotEmpty()) add(Section("cast") { Part("Cast", true) { Strip(people, 136, 22, 96, { it.name + it.role }, inset = 10) { Face(it, "cast-${it.name}") } } })
}

private fun MutableList<Section>.about(item: Item, d: Details?, t: Tracks?) {
    add(Section("about", 36) {
        Box(Modifier.fillMaxWidth().background(Ink.card)) {
            Column(Modifier.padding(top = 36.dp, bottom = 90.dp)) {
                Heading("About")
                Row(Modifier.padding(horizontal = 41.dp), Arrangement.spacedBy(26.dp)) {
                    InfoCard("about-1", item.title, listOfNotNull(
                        InfoLine(Icons.CLOCK, line(length(item.minutes), item.genres.joinToString(", ")).ifEmpty { "Story" }, item.note).takeIf { it.b.isNotEmpty() || item.minutes > 0 },
                        d?.directors?.takeIf { it.isNotBlank() }?.let { InfoLine(Icons.PERSON, "Directed by", it) },
                        d?.writers?.takeIf { it.isNotBlank() }?.let { InfoLine(Icons.PERSON, "Written by", it) },
                        d?.studios?.takeIf { it.isNotBlank() }?.let { InfoLine(Icons.HOME, "Studio", it) },
                        item.year.takeIf { it > 0 }?.let { InfoLine(Icons.DATE, "Released", it.toString()) },
                    ), Modifier.weight(1f))
                    if (item.kind != Kind.SHOW) {
                        InfoCard("about-2", "Picture and file", listOfNotNull(
                            t?.takeIf { it.width > 0 }?.let { InfoLine(Icons.SCREEN, "${it.width} × ${it.height}", "") },
                            t?.takeIf { it.codec.isNotEmpty() }?.let { InfoLine(Icons.CHIP, it.codec, it.bitrate) },
                            d?.size?.takeIf { it.isNotEmpty() }?.let { InfoLine(Icons.DISK, it, d.file) },
                            d?.folder?.takeIf { it.isNotEmpty() }?.let { InfoLine(Icons.FOLDER, "Folder", it) },
                        ), Modifier.weight(1f))
                        InfoCard("about-3", "Sound and subtitles", when {
                            t == null -> listOf(InfoLine(Icons.WAVE, "Reading the file", ""))
                            else -> t.sound.take(6).map { InfoLine(if (it.format == "Dolby Atmos") Icons.DOME else Icons.WAVE, it.language, "${it.format} ${it.channels}".trim()) } +
                                InfoLine(Icons.SUBS, "Subtitles", t.subtitles.joinToString(", ").ifEmpty { "None" })
                        }, Modifier.weight(1f))
                    } else Spacer(Modifier.weight(1f))
                }
            }
        }
    })
}

@Composable
private fun FilmPage(state: TvState, start: Item) {
    val item = state.fresh(start)
    val lib = state.library!!
    val details by produce(item.key) { state.repo.details(item) }
    val tracks by produce(item.key) { state.repo.tracks(item) }
    val like = remember(lib, item.key) { alike(lib.films, item) }
    Sections(buildList {
        add(Section("hero", 0) {
            Hero(
                item, when { item.kind == Kind.FILE -> "Not matched"; item.kind == Kind.EPISODE -> "Series"; else -> "" },
                listOf(
                    buildList {
                        add(Button("hero-play", if (item.progress > 0f) "Resume" else "Play", Icons.PLAY, main = true) { state.repo.play(item, false) })
                        if (item.progress > 0f) add(Button("hero-start", "Play from the start", Icons.RESTART, small = true) { state.repo.play(item, true) })
                    },
                    listOf(
                        if (item.kind == Kind.FILE) Button("hero-match", "Find match", Icons.WAND) { state.repo.act(item, Act.MATCH) }
                        else Button("hero-fav", "Favourite", Icons.HEART, on = item.pinned) { state.favourite(item) },
                        Button("hero-seen", "Watched", if (item.watched) Icons.CHECK else Icons.CIRCLE, on = item.watched) { state.watched(item, !item.watched) },
                        Button("hero-more", "More", Icons.DOTS, small = true) { state.more(item) },
                    ),
                ),
                trackFacts(details, tracks), tracks,
            )
        })
        if (item.files > 1) boxes("Files", listOf(BoxItem(count(item.files, "file"), "Choose which one to play", Icons.DISK) { state.repo.act(item, Act.OLD_PAGE) }), line = false)
        tiles(state, "More from your library", like, line = item.files > 1)
        cast(details)
        about(item, details, tracks)
    })
}

/** shares the most genres first, then the closest year */
private fun alike(all: List<Item>, item: Item): List<Item> =
    all.filter { it.key != item.key && it.genres.any { g -> g in item.genres } }
        .sortedWith(compareByDescending<Item> { it.genres.count { g -> g in item.genres } }.thenBy { kotlin.math.abs(it.year - item.year) }).take(20)

@Composable
private fun SeriesPage(state: TvState, show: Item, start: Item?) {
    val lib = state.library!!
    val details by produce(show.key) { state.repo.details(show) }
    // kept while it reloads, so the row does not blink after an episode is marked
    var episodes by remember(show.key) { mutableStateOf<List<Item>?>(null) }
    LaunchedEffect(show.key, lib) { runCatching { state.repo.episodes(show) }.onSuccess { episodes = it } }
    val all = episodes.orEmpty()
    val next = all.firstOrNull { it.key == start?.key && !it.watched } ?: all.firstOrNull { it.progress > 0f } ?: all.firstOrNull { !it.watched && it.season > 0 } ?: all.firstOrNull { it.season > 0 } ?: all.firstOrNull()
    val seasons = all.map { it.season }.distinct().sorted()
    var picked by remember(show.key) { mutableStateOf<Int?>(null) }
    val season = picked ?: next?.season
    Sections(buildList {
        add(Section("hero", 0) {
            Hero(
                show.copy(sub = line(show.year.toString(), show.genres.firstOrNull(), show.left), tags = next?.tags.orEmpty()), "Series",
                listOf(
                    listOf(Button("hero-play", when { next == null -> "Play"; next.progress > 0f -> "Resume S${next.season}, E${next.episode}"; else -> "Play S${next.season}, E${next.episode}" }, Icons.PLAY, main = true) { next?.let { state.repo.play(it, false) } }),
                    listOf(
                        Button("hero-fav", "Favourite", Icons.HEART, on = show.pinned) { state.favourite(show) },
                        Button("hero-seen", "Watched", if (show.watched) Icons.CHECK else Icons.CIRCLE, on = show.watched) { state.watched(show, !show.watched) },
                        Button("hero-more", "More", Icons.DOTS, small = true) { state.more(show) },
                    ),
                ),
                listOf(Fact("Starring", details?.cast?.take(3)?.joinToString(", ") { it.name }.orEmpty()), Fact("Studio", details?.studios.orEmpty()), Fact("Watched", if (all.isEmpty()) "" else "${all.count { it.watched }} of ${all.size}")),
            )
        })
        if (all.isNotEmpty()) add(Section("episodes") {
            Column {
                Spacer(Modifier.height(36.dp))
                Names(seasons.map { s -> Button("season-$s", if (s == 0) "Specials" else "Season $s", "", on = s == season) { picked = s } } + Button("season-options", "Season options", "") {
                    val eps = all.filter { it.season == season }
                    val seen = eps.all { it.watched }
                    state.panel = Panel(if (season == 0) "Specials" else "Season $season", "${show.title}, ${count(eps.size, "episode")}", listOf(
                        PanelItem(if (seen) "Mark season as not watched" else "Mark season as watched", "", Icons.CHECK) {
                            state.panel = null
                            state.scope.launch { eps.filter { it.watched == seen }.forEach { state.repo.setWatched(it, !seen) }; delay(400); state.refresh() }
                        },
                        PanelItem("Everything else", "Nova's current page for this series", Icons.DOTS) { state.panel = null; state.repo.act(show, Act.OLD_PAGE) },
                    ))
                })
                Spacer(Modifier.height(34.dp))
                val row = all.filter { it.season == season }.map { e -> e.copy(title = "${e.episode}. " + e.sub.split(" · ").getOrElse(1) { e.title }, sub = line(length(e.minutes), e.left), backdrop = e.still ?: e.backdrop) }
                key(season) {
                    // playing needs the original, not the copy with the shorter title; both carry the same source
                    Tiles(state, "episodes", row) { state.repo.play(it, false) }
                }
                Spacer(Modifier.height(52.dp))
            }
        })
        tiles(state, "More from your library", remember(lib, show.key) { alike(lib.shows, show) })
        cast(details)
        about(show, details, null)
    })
}

@Composable
private fun CollectionPage(state: TvState, start: Item) {
    val lib = state.library!!
    val item = state.fresh(start)
    var films by remember(item.key) { mutableStateOf<List<Item>?>(null) }
    LaunchedEffect(item.key, lib) { runCatching { state.repo.inCollection(item) }.onSuccess { films = it } }
    val all = films.orEmpty()
    val next = all.firstOrNull { it.progress > 0f } ?: all.firstOrNull { !it.watched } ?: all.firstOrNull()
    Sections(buildList {
        add(Section("hero", 0) {
            Hero(
                item, "Collection",
                listOf(
                    listOf(Button("hero-play", if ((next?.progress ?: 0f) > 0f) "Resume" else "Play", Icons.PLAY, main = true) { next?.let { state.repo.play(it, false) } }),
                    listOf(
                        Button("hero-seen", "Watched", if (item.watched) Icons.CHECK else Icons.CIRCLE, on = item.watched) { state.watched(item, !item.watched) },
                        Button("hero-more", "More", Icons.DOTS, small = true) { state.more(item) },
                    ),
                ),
                listOf(Fact("Films", if (all.isEmpty()) "" else all.size.toString()), Fact("Watched", if (all.isEmpty()) "" else "${all.count { it.watched }} of ${all.size}"), Fact("Next", next?.title.orEmpty())),
            )
        })
        tiles(state, "In this collection", all, line = false)
        tiles(state, "Other collections", lib.collections.filter { it.key != item.key })
    })
}

// ---- the panel on the right. A window of its own, so the remote cannot wander out of it.

@Composable
private fun SidePanel(panel: Panel, shut: () -> Unit) {
    val density = LocalDensity.current
    Dialog(shut, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        (LocalView.current.parent as? DialogWindowProvider)?.window?.let {
            it.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            it.setDimAmount(.55f)
        }
        val focus = remember(panel) { FocusMemory("panel-${panel.items.indexOfFirst { it.on }.coerceAtLeast(0)}") }
        CompositionLocalProvider(LocalDensity provides density, LocalFocus provides focus) { PanelBody(panel) }
    }
}

@Composable
fun PanelBody(panel: Panel) {
    val state = rememberLazyListState((panel.items.indexOfFirst { it.on } - 4).coerceAtLeast(0))
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(640.dp).background(Ink.card).padding(start = 36.dp, end = 36.dp, top = 64.dp)) {
            Words(panel.title, 28, 36, Modifier.padding(horizontal = 22.dp), weight = 700, lines = 2)
            Words(panel.sub, 16, 23, Modifier.padding(start = 22.dp, end = 22.dp, bottom = 22.dp), color = Ink.soft, lines = 2)
            LazyColumn(Modifier.fillMaxWidth(), state, PaddingValues(bottom = 36.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsIndexed(panel.items) { i, b ->
                    Press("panel-$i", b.name, b.act, Modifier.fillMaxWidth()) { on ->
                        val ink = if (on) Ink.dark else Ink.text
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) Color.White else Color.Transparent).heightIn(min = 72.dp).padding(horizontal = 22.dp),
                            Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
                        ) {
                            if (b.icon != null) Mark(b.icon, 26, ink, if (b.icon == Icons.DOTS) 3f else 1.8f, b.icon == Icons.PLAY)
                            Column(Modifier.weight(1f)) {
                                Words(b.name, 19, 25, weight = 600, color = ink)
                                if (b.sub.isNotEmpty()) Words(b.sub, 14, 20, color = if (on) Color(0xFF55555A) else Ink.soft)
                            }
                            if (b.on) Mark(Icons.CHECK, 24, ink, 2.6f)
                        }
                    }
                }
            }
        }
    }
}

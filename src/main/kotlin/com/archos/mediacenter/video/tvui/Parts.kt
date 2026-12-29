@file:OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)

package com.archos.mediacenter.video.tvui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.archos.mediacenter.video.R

// Every size here is in the design's own pixels: the screen is always 1920 wide (see TvHomeActivity).

object Ink {
    val page = Color(0xFF2D2D2D)
    val line = Color(0xFF424242)
    val card = Color(0xFF1A161A)
    val soft = Color(0xFFA0A0A0)
    val text = Color(0xFFF4F4F5)
    val dark = Color(0xFF141416)
}

object Icons {
    const val PLAY = "M7 4.5v15l12-7.5Z"
    const val INFO = "M12 10.5v8.5M12 5.6v.1"
    const val RESTART = "M5 12a7 7 0 1 0 2.2-5.1M5 4v4.5h4.5"
    const val CHECK = "M5 12.5l4.6 4.6L19 7.5"
    const val CIRCLE = "M12 4.5a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15Z"
    const val HEART = "M12 20.2C12 20.2 3.8 15.4 3.8 9.5A4.4 4.4 0 0 1 12 7.3A4.4 4.4 0 0 1 20.2 9.5C20.2 15.4 12 20.2 12 20.2Z"
    const val SCREEN = "M3 5h18v12H3ZM8.5 20.5h7"
    const val HDR = "M12 8a4 4 0 1 0 0 8a4 4 0 1 0 0-8ZM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
    const val CHIP = "M7 7h10v10H7ZM10 3v4M14 3v4M10 17v4M14 17v4M3 10h4M3 14h4M17 10h4M17 14h4"
    const val WAVE = "M3 10v4M7.5 6v12M12 3v18M16.5 7v10M21 10v4"
    const val DOME = "M4 18a8 8 0 0 1 16 0M8 18a4 4 0 0 1 8 0M12 4v2.5M4.8 7.2l1.8 1.8M19.2 7.2l-1.8 1.8"
    const val SUBS = "M3 5h18v14H3ZM6.5 12h4M13 12h4.5M6.5 15.5h7M16 15.5h1.5"
    const val DISK = "M4 6h16v12H4ZM4 14h16M16.5 16h.5"
    const val FOLDER = "M3 6h6l2 2.5h10V19H3Z"
    const val CLOCK = "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17ZM12 7.5V12l3 2"
    const val PERSON = "M12 4a4 4 0 1 0 0 8a4 4 0 1 0 0-8ZM4.5 20a7.5 6 0 0 1 15 0"
    const val DATE = "M4 6h16v14H4ZM4 10.5h16M8.5 3.5V7M15.5 3.5V7"
    const val SEARCH = "M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 1 0 0-13ZM15.3 15.3L20.5 20.5"
    const val COG = "M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6ZM12 3v2.6M12 18.4V21M3 12h2.6M18.4 12H21M5.6 5.6l1.9 1.9M16.5 16.5l1.9 1.9M5.6 18.4l1.9-1.9M16.5 7.5l1.9-1.9"
    const val DOTS = "M5 12h.1M12 12h.1M19 12h.1"
    const val FILM = "M3 5h18v14H3ZM7.5 5v14M16.5 5v14M3 9.7h4.5M3 14.3h4.5M16.5 9.7H21M16.5 14.3H21"
    const val MASK = "M4 5c5 2 11 2 16 0v6c0 5-3.5 8-8 9c-4.5-1-8-4-8-9ZM8 11h2.5M13.5 11H16M9 15c2 1.2 4 1.2 6 0"
    const val STAR = "M12 3.4l2.7 5.6 6.1.8-4.5 4.3 1.1 6.1L12 17.3l-5.4 2.9 1.1-6.1L3.2 9.8l6.1-.8Z"
    const val SCORE = "M12 2.6l2.9 6 6.6.9-4.8 4.6 1.2 6.5-5.9-3.1-5.9 3.1 1.2-6.5L2.5 9.5l6.6-.9Z"
    const val STACK = "M4 9h16v11H4ZM6 5.7h12M8 2.7h8"
    const val LIST = "M8.5 6H20M8.5 12H20M8.5 18H20M4 6h.1M4 12h.1M4 18h.1"
    const val NET = "M9 3.5h6v5H9ZM3 15.5h6v5H3ZM15 15.5h6v5h-6ZM12 8.5V12M6 15.5V12h12v3.5"
    const val HOME = "M4 11l8-7 8 7v9H4ZM10 20v-5h4v5"
    const val LOCK = "M5.5 11h13v9h-13ZM8.5 11V7.5a3.5 3.5 0 0 1 7 0V11"
    const val HELP = "M12 3.5a8.5 8.5 0 1 0 0 17a8.5 8.5 0 1 0 0-17ZM9.6 9.5a2.4 2.4 0 1 1 3.5 2.2c-.8.4-1.1.9-1.1 1.8M12 16.7v.1"
    const val WAND = "M5 19L15 9M17 3.5v4M15 5.5h4M20 11v2.5M18.7 12.3h2.6M9.5 3.5v2.5M8.2 4.7h2.6"
    const val SYNC = "M20 12a8 8 0 1 1-2.4-5.7M20 3.5V8h-4.5"
    const val TEXT = "M4 18L9 6l5 12M5.8 14h6.4M15.5 18l2.7-7 2.8 7M16.4 15.8h3.7"
    const val DOWN = "M6 9.5l6 6 6-6"
}

@OptIn(ExperimentalTextApi::class)
private fun weight(w: Int) = Font(R.font.figtree, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
private val figtree = FontFamily(weight(400), weight(500), weight(600), weight(700))

@Composable
fun Words(
    text: String, size: Int, line: Int, modifier: Modifier = Modifier, weight: Int = 400, color: Color = Ink.text,
    lines: Int = 1, align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text, modifier,
        TextStyle(
            color = color, fontSize = size.sp, lineHeight = line.sp, fontWeight = FontWeight(weight), fontFamily = figtree, textAlign = align,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
        overflow = TextOverflow.Ellipsis, maxLines = lines,
    )
}

private val shapes = HashMap<String, Path>()

@Composable
fun Mark(path: String, size: Int, color: Color = Ink.text, stroke: Float = 1.8f, fill: Boolean = false, modifier: Modifier = Modifier) {
    val shape = remember(path) { shapes.getOrPut(path) { PathParser().parsePathString(path).toPath() } }
    Canvas(modifier.size(size.dp)) {
        scale(this.size.width / 24f, Offset.Zero) {
            if (fill) drawPath(shape, color, style = Fill)
            drawPath(shape, color, style = Stroke(if (fill) stroke.coerceAtMost(1.5f) else stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

// ---- focus. Each screen remembers the last thing the remote was on and returns to it.

@Stable
class FocusMemory(first: String) {
    var last: String = first
    var want by mutableStateOf<String?>(first)
    /** goes up when the page should jump back to its top */
    var top by mutableIntStateOf(0)
}

val LocalFocus = staticCompositionLocalOf { FocusMemory("") }

/** Anything the remote can land on. Hold OK for the second action. */
@Composable
fun Press(
    id: String, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, onHold: (() -> Unit)? = null,
    onFocus: () -> Unit = {}, content: @Composable BoxScope.(Boolean) -> Unit,
) {
    val memory = LocalFocus.current
    val request = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(memory.want, id) {
        if (memory.want == id) {
            // the page may need a few frames before it can take the remote
            repeat(20) {
                withFrameNanos { }
                if (runCatching { request.requestFocus() }.getOrDefault(false)) { memory.want = null; return@LaunchedEffect }
            }
        }
    }
    Box(
        modifier
            .focusRequester(request)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) { memory.last = id; onFocus() }
            }
            .semantics { contentDescription = label }
            // without this nothing can be reached after a mouse or touch, only after an arrow key
            .focusProperties { canFocus = true }
            .combinedClickable(remember { MutableInteractionSource() }, null, onClick = onClick, onLongClick = onHold),
    ) { content(focused) }
}

/** the white outline, 4 px away from the picture */
@Composable
fun Modifier.ring(on: Boolean, radius: Int): Modifier {
    val a by animateFloatAsState(if (on) 1f else 0f, tween(160), label = "ring")
    return drawBehind {
        if (a > 0f) {
            val out = 5.5.dp.toPx(); val r = radius.dp.toPx() + out
            drawRoundRect(Color.White.copy(alpha = a), Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out), CornerRadius(r, r), Stroke(3.dp.toPx()))
        }
    }
}

object StayPut : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** Whole thumbnails only, and always one more in sight past the one you are on. */
class Snap(private val start: Float, private val step: Float, private val gap: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val fit = ((containerSize - 2 * start + gap + 1) / step).toInt().coerceAtLeast(1)
        val peek = if (fit > 2) step else 0f
        val end = start + fit * step - gap
        return when {
            offset + size + peek > end + 1 -> offset + size + peek - end
            offset - peek < start - 1 -> offset - peek - start
            else -> 0f
        }
    }
}

/** A row that scrolls sideways, with the arrows at its edges. */
@Composable
fun <T> Strip(items: List<T>, width: Int, gap: Int, arrow: Int, key: (T) -> Any, inset: Int = 30, content: @Composable (T) -> Unit) {
    val state = rememberLazyListState()
    val d = LocalDensity.current
    val spec = remember(d) { with(d) { Snap(11.dp.toPx(), (width + gap).dp.toPx(), gap.dp.toPx()) } }
    val before by remember { derivedStateOf { state.canScrollBackward } }
    val after by remember { derivedStateOf { state.canScrollForward } }
    Box(Modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides spec) {
            LazyRow(
                Modifier.padding(horizontal = inset.dp).focusRestorer(), state,
                PaddingValues(horizontal = 11.dp), horizontalArrangement = Arrangement.spacedBy(gap.dp),
            ) { items(items, key) { content(it) } }
        }
        if (before) SideArrow(true, Modifier.align(Alignment.TopStart).padding(start = 3.dp).height(arrow.dp))
        if (after) SideArrow(false, Modifier.align(Alignment.TopEnd).padding(end = 3.dp).height(arrow.dp))
    }
}

@Composable
fun SideArrow(left: Boolean, modifier: Modifier) {
    val shape = remember(left) { PathParser().parsePathString(if (left) "M12 4L4 22l8 18" else "M4 4l8 18-8 18").toPath() }
    Box(modifier.width(24.dp), Alignment.Center) {
        Canvas(Modifier.size(16.dp, 44.dp)) {
            scale(size.width / 16f, Offset.Zero) { drawPath(shape, Color.White.copy(alpha = .75f), style = Stroke(3.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        }
    }
}

// ---- thumbnails

@Composable
fun Tile(item: Item, id: String, resume: Boolean, onHold: (() -> Unit)?, onFocus: () -> Unit = {}, onClick: () -> Unit) {
    Press(id, item.title, onClick, Modifier.width(346.dp), onHold, onFocus) { on ->
        Column {
            Box(Modifier.size(346.dp, 195.dp).ring(on, 16)) {
                Box(Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)).background(Brush.linearGradient(listOf(Color(0xFF46464A), Color(0xFF2F2F33))))) {
                    val icon = if (item.kind == Kind.COLLECTION) Icons.STACK else Icons.FILM
                    when {
                        // the icon stays underneath in case the picture cannot be read
                        item.backdrop != null -> { Mark(icon, 62, Color(0x40A9A9AD), 1.3f, modifier = Modifier.align(Alignment.Center)); Picture(item.backdrop, 346, 195, Modifier.fillMaxSize()) }
                        // no wide picture yet: a slice of the poster, or a plain icon
                        item.poster != null -> Picture(item.poster, 346, 195, Modifier.fillMaxSize(), Alignment.TopCenter)
                        else -> Mark(icon, 62, Color(0xFFA9A9AD), 1.3f, modifier = Modifier.align(Alignment.Center))
                    }
                    if (item.progress > 0f) {
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(60.dp).background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x99080810)))))
                        Box(Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = 13.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(Color.White.copy(alpha = .4f))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(item.progress).clip(CircleShape).background(Color.White))
                        }
                    }
                    if (item.watched && !resume) Box(Modifier.align(Alignment.TopEnd).padding(12.dp).size(30.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Mark(Icons.CHECK, 19, Color(0xFF1C1C1F), 2.8f) }
                    if (item.pinned) Mark(Icons.HEART, 24, Color.White, 1f, true, Modifier.padding(13.dp))
                }
            }
            Column(Modifier.padding(start = 2.dp, end = 2.dp, top = 10.dp)) {
                Words(item.title, 19, 25, weight = 500)
                Words(if (resume && item.left.isNotEmpty()) line(item.sub.substringBefore(" · ").takeIf { item.kind == Kind.EPISODE }, item.left) else item.sub, 13, 19, Modifier.padding(top = 2.dp), color = Ink.soft)
                if (!resume && item.note.isNotEmpty()) Words(item.note, 16, 21, Modifier.padding(top = 7.dp), color = Ink.soft, lines = 2)
                if (item.tags.isNotEmpty()) Row(Modifier.padding(top = 11.dp), Arrangement.spacedBy(14.dp)) {
                    item.tags.take(4).forEach { SmallTag(it, 12, 15, Ink.soft) }
                }
            }
        }
    }
}

@Composable
fun SmallTag(tag: Tag, text: Int, icon: Int, color: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        Mark(tag.icon, icon, color, 1.9f)
        Words(tag.text, text, text + 5, weight = 600, color = color)
    }
}

data class BoxItem(val name: String, val sub: String, val icon: String, val selected: Boolean = false, val act: () -> Unit)

@Composable
fun FactBox(b: BoxItem, id: String) {
    Press(id, b.name, b.act, Modifier.size(346.dp, 104.dp)) { on ->
        Row(
            Modifier.fillMaxSize().ring(on, 16).clip(RoundedCornerShape(16.dp)).background(Ink.card).padding(horizontal = 20.dp),
            Arrangement.spacedBy(18.dp), Alignment.CenterVertically,
        ) {
            Box(Modifier.size(64.dp).clip(RoundedCornerShape(14.dp)).background(Brush.verticalGradient(listOf(Color(0xFF3B3A3D), Color(0xFF262428)))), Alignment.Center) { Mark(b.icon, 30, stroke = 1.7f) }
            Column(Modifier.weight(1f)) {
                Words(b.name, 19, 25, weight = 600)
                if (b.sub.isNotEmpty()) Words(b.sub, 14, 19, Modifier.padding(top = 3.dp), color = Ink.soft)
            }
        }
    }
}

private val tints = listOf(0xFF4A5568, 0xFF5B4A63, 0xFF3F5E5A, 0xFF66533F, 0xFF4B5A75, 0xFF62474A, 0xFF4D5C45, 0xFF55506B).map { Color(it) }

@Composable
fun Face(p: Person, id: String) {
    Press(id, p.name, {}, Modifier.width(136.dp)) { on ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(96.dp).ring(on, 48).clip(CircleShape).background(tints[(p.name.hashCode() and 0x7fffffff) % tints.size]), Alignment.Center) {
                val words = p.name.split(' ').filter { it.isNotEmpty() }
                Words(listOfNotNull(words.firstOrNull(), words.lastOrNull().takeIf { words.size > 1 }).joinToString("") { it.take(1) }, 26, 32, weight = 600, color = Color(0xFFE9E9EC))
            }
            Words(p.name, 15, 20, Modifier.padding(top = 12.dp).fillMaxWidth(), weight = 500, align = TextAlign.Center)
            Words(p.role, 13, 18, Modifier.fillMaxWidth(), color = Ink.soft, align = TextAlign.Center)
        }
    }
}

// ---- buttons, chips, season names

data class Button(val id: String, val label: String, val icon: String, val main: Boolean = false, val small: Boolean = false, val on: Boolean = false, val act: () -> Unit)

@Composable
fun Buttons(groups: List<List<Button>>, modifier: Modifier = Modifier) {
    Column(modifier.width(349.dp), Arrangement.spacedBy(14.dp)) {
        groups.forEach { g ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                g.forEach { b ->
                    Press(b.id, b.label, b.act, (if (b.small) Modifier.width(62.dp) else Modifier.weight(1f)).height(62.dp)) { on ->
                        val ink = if (on) Ink.dark else Color.White
                        Row(
                            Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(if (on) Color.White else Color.White.copy(alpha = .2f)),
                            Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
                        ) {
                            Mark(b.icon, 23, ink, if (b.main) 1.5f else if (b.icon == Icons.DOTS) 3.2f else 2.2f, b.main || (b.on && b.icon == Icons.HEART))
                            if (!b.small) Words(b.label, if (b.main) 21 else 16, 26, weight = 600, color = ink)
                        }
                    }
                }
            }
        }
    }
}

data class ChipItem(val id: String, val label: String, val value: String = "", val act: () -> Unit)

@Composable
fun Chips(items: List<ChipItem>, right: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 41.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        items.forEach { c ->
            Press(c.id, line(c.label, c.value), c.act, Modifier.height(44.dp)) { on ->
                val ink = if (on) Ink.dark else Color.White
                Row(
                    Modifier.fillMaxHeight().clip(CircleShape).background(if (on) Color.White else Color.White.copy(alpha = .1f)).padding(horizontal = 20.dp),
                    Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
                ) {
                    Words(c.label, 17, 22, weight = 500, color = if (c.value.isEmpty()) ink else if (on) Color(0xFF55555A) else Ink.soft)
                    if (c.value.isNotEmpty()) { Words(c.value, 17, 22, weight = 600, color = ink); Mark(Icons.DOWN, 16, ink, 2.4f) }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Words(right, 16, 24, color = Ink.soft)
    }
}

@Composable
fun Names(items: List<Button>) {
    LazyRow(
        Modifier.fillMaxWidth().focusRestorer(), contentPadding = PaddingValues(horizontal = 23.dp), horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(items, { it.id }) { n ->
            Press(n.id, n.label, n.act, Modifier.height(44.dp)) { on ->
                Box(Modifier.fillMaxHeight().clip(RoundedCornerShape(11.dp)).background(if (on) Color.White else Color.Transparent).padding(horizontal = 18.dp), Alignment.Center) {
                    Words(n.label, 20, 26, weight = 700, color = if (on) Ink.dark else if (n.on) Color.White else Color(0xFFB9BAC0))
                }
            }
        }
    }
}

// ---- top bar

data class TabItem(val id: String, val label: String, val icon: String? = null, val on: Boolean = false, val act: () -> Unit)

@Composable
fun TopBar(tabs: List<TabItem>, clock: String, note: String?, overPicture: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 23.dp, end = 41.dp, top = 40.dp).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.focusRestorer().focusGroup(), Arrangement.spacedBy(4.dp)) {
            tabs.forEach { t ->
                Press(t.id, t.label, t.act, Modifier.height(48.dp)) { on ->
                    val ink = if (on) Ink.dark else if (t.on) Color.White else if (overPicture) Color(0xFFDCDCE0) else Color(0xFFB9BAC0)
                    Box(Modifier.fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(if (on) Color.White else Color.Transparent).padding(horizontal = 18.dp), Alignment.Center) {
                        if (t.icon != null) Mark(t.icon, 25, ink, 2.1f) else Words(t.label, 24, 30, weight = 700, color = ink)
                        // the bar under the page you are on, so it is clear without the remote on it
                        if (t.on && !on) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp).size(22.dp, 3.dp).clip(CircleShape).background(Color.White))
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
        if (note != null) {
            Mark(Icons.SYNC, 18, Color(0xFFD3D3D7), 2f)
            Words(note, 16, 22, Modifier.padding(start = 10.dp, end = 26.dp), color = Color(0xFFD3D3D7))
        }
        Words(clock, 22, 28, weight = 600, color = Color.White)
        Image(painterResource(R.drawable.nova_word), "Nova", Modifier.padding(start = 30.dp).size(101.dp, 24.dp))
    }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Words(text, 22, 28, modifier.padding(start = 41.dp, bottom = 32.dp), weight = 700)

@Composable
fun Outlined(text: String) {
    Box(Modifier.border(1.5.dp, Color.White.copy(alpha = .55f), RoundedCornerShape(5.dp)).padding(horizontal = 7.dp, vertical = 1.dp)) { Words(text, 11, 16, weight = 700, color = Color(0xFFEBEBED)) }
}

@Composable
fun Solid(text: String) {
    Box(Modifier.clip(RoundedCornerShape(5.dp)).background(Color.White.copy(alpha = .72f)).padding(horizontal = 9.dp, vertical = 1.dp)) { Words(text, 11, 17, weight = 700, color = Color(0xFF1C1C1F)) }
}

data class InfoLine(val icon: String, val a: String, val b: String)

@Composable
fun InfoCard(id: String, head: String, lines: List<InfoLine>, modifier: Modifier) {
    Press(id, head, {}, modifier) { on ->
        Column(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 340.dp).ring(on, 18).clip(RoundedCornerShape(18.dp)).background(Ink.page).padding(horizontal = 28.dp, vertical = 26.dp),
            Arrangement.spacedBy(18.dp),
        ) {
            Words(head, 20, 26, weight = 700, lines = 2)
            lines.forEach { l ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Mark(l.icon, 22, Color(0xFFC6C6C6))
                    Column {
                        Words(l.a, 17, 23, weight = 500, lines = 2)
                        if (l.b.isNotEmpty()) Words(l.b, 16, 22, color = Ink.soft, lines = 7)
                    }
                }
            }
        }
    }
}

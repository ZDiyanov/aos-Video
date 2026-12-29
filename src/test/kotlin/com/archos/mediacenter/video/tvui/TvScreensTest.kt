package com.archos.mediacenter.video.tvui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/** Walks the new screens with a remote, on made-up films, and keeps a picture of each step in build/tvui. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [34], qualifiers = "w960dp-h540dp-land-television-xhdpi-keyshidden-dpad")
class TvScreensTest {
    // a TV with a remote, not a touch screen
    @get:Rule(order = 0) val remote = TestRule { base, _ ->
        object : Statement() { override fun evaluate() { InstrumentationRegistry.getInstrumentation().setInTouchMode(false); base.evaluate() } }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var state: TvState
    private val done = ArrayList<String>()

    private val names = listOf("The Salt Road", "Meridian Station", "Night Ferry", "Seven Moons", "Overcast", "A Very Long Film Title That Goes On For A While", "Харбър Лайтс", "North Signal", "Paper Harbour", "Low Tide", "Orchard", "Glass Weather")
    private val art by lazy {
        val dir = File("build/tvui-art").apply { mkdirs() }
        names.indices.map { i ->
            val b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = Paint().apply { shader = LinearGradient(0f, 0f, 1280f, 720f, android.graphics.Color.HSVToColor(floatArrayOf(i * 31f, .55f, .85f)), android.graphics.Color.HSVToColor(floatArrayOf(i * 31f + 60, .6f, .35f)), Shader.TileMode.CLAMP) }
            c.drawRect(0f, 0f, 1280f, 720f, p)
            p.shader = null; p.color = 0x55FFFFFF
            repeat(9) { k -> c.drawCircle(120f + k * 140, 200f + (k * 97 + i * 53) % 400, 60f + (k * 31) % 70, p) }
            File(dir, "$i.jpg").also { f -> f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) } }.path
        }
    }

    private fun film(i: Int, kind: Kind = Kind.FILM) = Item(
        "$kind$i", kind, names[i % names.size], "${2001 + i} · Drama · 1 h ${10 + i} min", "Somebody walks a long way to find something, and the way back turns out to be the harder part of the trip.",
        if (i % 7 == 6) null else art[i % names.size], tags = listOf(Tag(Icons.SCREEN, if (i % 2 == 0) "4K" else "HD"), Tag(Icons.CHIP, "AV1"), Tag(if (i % 3 == 0) Icons.DOME else Icons.WAVE, if (i % 3 == 0) "Dolby Atmos" else "Opus")),
        progress = if (i % 5 == 1) .4f else 0f, left = if (i % 5 == 1) "52 min left" else "", watched = i % 4 == 3, pinned = i == 2 || i == 3,
        year = 2001 + i, genres = listOf(listOf("Drama", "Comedy", "Adventure")[i % 3]), minutes = 70 + i, rating = 6.2f + i % 4, age = "12", showId = i.toLong(),
    )

    private inner class Fake : TvRepo {
        val films = (0 until 23).map { film(it) }
        val shows = (0 until 7).map { film(it, Kind.SHOW).copy(sub = "2020 · Drama · 8 episodes", left = "2 seasons · 8 episodes", tags = emptyList(), progress = 0f) }
        fun eps(s: Item) = (1..2).flatMap { n -> (1..4).map { e -> film(e + n, Kind.EPISODE).copy(key = "e${s.key}$n$e", title = s.title, sub = "S$n, E$e · The ${listOf("Arrival", "Tide", "Letter", "Return")[e - 1]} · 48 min", season = n, episode = e, showId = s.showId, minutes = 48, watched = n == 1 && e < 3, progress = if (n == 1 && e == 3) .3f else 0f, left = if (n == 1 && e == 3) "31 min left" else "") } }
        override suspend fun library() = Library(listOf(films[1], eps(shows[2])[2], films[6]) + films.filter { it.progress > 0 }.drop(1), films.drop(7).take(8), films.take(6), films, shows, listOf(0, 1, 2).map { film(it, Kind.COLLECTION).copy(title = "Collection $it", sub = "4 films, 1 watched", tags = emptyList()) }, 12)
        override suspend fun details(item: Item) = Details((1..14).map { Person("Actor Number$it", "Role $it") }, "Noor Haddad", "Ann Writer", "Blue Studio", "smb://nas/Films/${item.title}", "file.mkv", "14.2 GB")
        override suspend fun tracks(item: Item) = Tracks(3840, 1600, "AV1", "9.1 Mbps", listOf(Sound("Bulgarian", "BUL", "Opus", "5.1"), Sound("English", "ENG", "Dolby Atmos", "7.1")), listOf("Bulgarian", "English"))
        override suspend fun episodes(show: Item) = eps(show)
        override suspend fun inCollection(collection: Item) = films.take(4)
        override fun play(item: Item, fromStart: Boolean) { done += "play ${item.key} $fromStart" }
        override fun setWatched(item: Item, watched: Boolean) { done += "watched ${item.key} $watched" }
        override fun setPinned(item: Item, pinned: Boolean) { done += "pin ${item.key} $pinned" }
        override fun open(place: Place) { done += "open $place" }
        override fun act(item: Item, act: Act) { done += "act ${item.key} $act" }
        override fun clock() = "21:40"
        override fun scanning() = "Matching films, 34 left"
        override val privateMode = false
    }

    @Before fun start() {
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread {
            state = TvState(Fake(), CoroutineScope(Dispatchers.Main.immediate))
            rule.activity.setContent { Canvas1920(state.textSize) { TvApp(state) } }
            state.refresh()
        }
        settle()
    }

    private fun settle(ms: Long = 900) {
        repeat(3) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(20, java.util.concurrent.TimeUnit.MILLISECONDS)
            rule.mainClock.advanceTimeBy(ms / 3)
            Thread.sleep(60)
        }
        rule.mainClock.advanceTimeBy(300)
    }

    private fun press(vararg keys: Int) = keys.forEach { k ->
        rule.runOnUiThread {
            val to = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing && state.panel != null }?.window?.decorView ?: rule.activity.window.decorView
            val t = android.os.SystemClock.uptimeMillis()
            to.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, k, 0))
            to.dispatchKeyEvent(KeyEvent(t, t + 10, KeyEvent.ACTION_UP, k, 0))
        }
        settle(450)
    }

    private fun shot(name: String) {
        settle()
        rule.runOnUiThread {
            val b = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            rule.activity.window.decorView.draw(c)
            ShadowDialog.getLatestDialog()?.takeIf { it.isShowing && state.panel != null }?.window?.decorView?.let { c.drawColor(0x8C000000.toInt()); it.draw(c) }
            File("build/tvui").apply { mkdirs() }.resolve("$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private val here get() = state.pages.last().focus.last
    private val up = KeyEvent.KEYCODE_DPAD_UP
    private val down = KeyEvent.KEYCODE_DPAD_DOWN
    private val left = KeyEvent.KEYCODE_DPAD_LEFT
    private val right = KeyEvent.KEYCODE_DPAD_RIGHT
    private val ok = KeyEvent.KEYCODE_DPAD_CENTER

    @Test fun home() {
        shot("home-1-top"); assertEquals("hero-play", here)
        press(right); shot("home-2-next-picture"); assertEquals("hero-play", here)
        press(down); assertEquals("hero-fav", here)
        press(down); shot("home-3-continue"); assertTrue(here, here.startsWith("Continue watching"))
        press(right, right); val was = here
        press(down); shot("home-4-favourites"); assertTrue(here, here.startsWith("Favourites"))
        press(up); assertEquals(was, here)
        press(down, down, down, down, down); shot("home-5-series"); assertTrue(here, here.startsWith("Series"))
        press(down); shot("home-6-browse")
        press(down, down); shot("home-7-nova"); assertTrue(here, here.startsWith("Nova"))
        rule.runOnUiThread { state.back() }; shot("home-8-back-to-top"); assertEquals("hero-play", here)
        press(up); assertTrue(here, here.startsWith("tab-"))
    }

    @Test fun films() {
        rule.runOnUiThread { state.tab(Tab.FILMS) }; settle()
        assertEquals("tab-FILMS", here)
        press(down); assertTrue(here, here.startsWith("chip"))
        press(down); shot("films-1"); assertTrue(here, here.startsWith("grid"))
        press(right, down, down); shot("films-2-third-row")
        val was = here
        press(ok); shot("film-1-top"); assertEquals("hero-play", here)
        press(ok); assertTrue(done.toString(), done.last().startsWith("play"))
        press(down); press(down); shot("film-2-more")
        press(down); shot("film-3-cast"); assertTrue(here, here.startsWith("cast"))
        press(down); shot("film-4-about"); assertEquals("about-1", here)
        rule.runOnUiThread { state.back() }; shot("films-3-back"); assertEquals(was, here)
    }

    @Test fun sortPanel() {
        rule.runOnUiThread { state.tab(Tab.FILMS) }; settle()
        press(down, left, ok); shot("films-sort"); assertTrue(state.panel != null)
        press(down, down, ok); settle(); assertNull(state.panel); assertEquals("Year", state.sort)
    }

    @Test fun series() {
        rule.runOnUiThread { state.open(state.library!!.shows[2]) }; shot("series-1-top")
        press(down, down); shot("series-2-seasons"); assertTrue(here, here.startsWith("season"))
        press(down); shot("series-3-episodes"); assertTrue(here, here.startsWith("episodes"))
        press(ok); assertTrue(done.toString(), done.last().startsWith("play e"))
        rule.runOnUiThread { state.more(state.library!!.shows[2]) }; shot("series-4-panel")
    }

    @Test fun others() {
        rule.runOnUiThread { state.tab(Tab.COLLECTIONS) }; shot("collections")
        rule.runOnUiThread { state.open(state.library!!.collections[1]) }; shot("collection")
        rule.runOnUiThread { state.tab(Tab.FILES) }; shot("files")
        rule.runOnUiThread { state.library = Library(); state.tab(Tab.HOME) }; shot("empty"); assertTrue(here, here.startsWith("start"))
        rule.runOnUiThread { state.textSize = 1.25f; state.refresh() }; shot("home-larger-text"); assertEquals("hero-play", here)
    }
}

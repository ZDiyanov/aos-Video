package com.archos.mediacenter.video.tvui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pictures at the size they are shown, kept in memory while there is room. */
object Pictures {
    private val memory = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 6).toInt()) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun ready(key: String): Bitmap? = memory.get(key)

    /** Fetches a picture the library knows about but that is not on the disk yet; false if it could not. */
    var fetch: ((String) -> Boolean)? = null
    private val missing = ConcurrentHashMap.newKeySet<String>()
    private val few = Semaphore(3)

    private suspend fun here(path: String): Boolean {
        if (File(path).exists()) return true
        if (path in missing) return false
        val got = few.withPermit { File(path).exists() || runCatching { fetch?.invoke(path) }.getOrNull() == true }
        if (!got) missing.add(path) // not asked for again until the app is opened anew
        return got
    }

    /** smallest copy that still covers w x h */
    fun decode(path: String, w: Int, h: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= w && o.outHeight / (sample * 2) >= h) sample *= 2
        val full = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = max(w.toFloat() / full.width, h.toFloat() / full.height)
        if (scale >= 1f) return full
        return Bitmap.createScaledBitmap(full, (full.width * scale).roundToInt(), (full.height * scale).roundToInt(), true)
    }

    suspend fun tile(path: String, w: Int, h: Int): Bitmap? = ready("$path@$w") ?: withContext(Dispatchers.IO) {
        if (!here(path)) return@withContext null
        runCatching { decode(path, w, h) }.getOrNull()?.also { memory.put("$path@$w", it) }
    }

    /** The big picture with its soft bottom (and top) already painted in, so the TV never blurs live. */
    suspend fun splash(context: Context, path: String, bar: Boolean): Bitmap? {
        val key = "$path#$bar"
        return ready(key) ?: withContext(Dispatchers.IO) {
            if (!here(path)) return@withContext null
            runCatching {
                val dir = File(context.cacheDir, "tvui-splash").apply { mkdirs() }
                val f = File(dir, "3-${path.hashCode().toUInt()}-${File(path).lastModified()}-${if (bar) 1 else 0}.jpg")
                val made = if (f.exists()) BitmapFactory.decodeFile(f.path) else null
                made ?: decode(path, Splash.W, Splash.H)?.let { Splash.bake(it, bar) }?.also { b ->
                    val tmp = File(dir, f.name + ".tmp")
                    tmp.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                    tmp.renameTo(f)
                }
            }.getOrNull()?.also { memory.put(key, it) }
        }
    }
}

object Splash {
    const val W = 1280
    const val H = 573 // 860 of the design's 1920 x 1080

    private fun ease(a: Float, b: Float, y: Float): Float { val t = ((y - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    fun bake(src: Bitmap, bar: Boolean): Bitmap {
        val fit = max(W.toFloat() / src.width, H.toFloat() / src.height)
        val wide = Bitmap.createScaledBitmap(src, max(W, (src.width * fit).roundToInt()), max(H, (src.height * fit).roundToInt()), true)
        val a = Bitmap.createBitmap(wide, (wide.width - W) / 2, min(wide.height - H, ((wide.height - H) * 0.25f).roundToInt()), W, H)
        val small = Bitmap.createScaledBitmap(a, W / 8, H / 8, true)
        val out = pixels(a)
        val b1 = pixels(Bitmap.createScaledBitmap(blur(small, 1), W, H, true))
        val b2 = pixels(Bitmap.createScaledBitmap(blur(small, 3), W, H, true))
        val b3 = pixels(Bitmap.createScaledBitmap(blur(small, 8), W, H, true))
        // the brighter the picture is behind the text, the more it is darkened
        var sum = 0.0; var n = 0
        for (y in H * 3 / 4 until H step 6) for (x in 0 until W step 8) { sum += light(b3[y * W + x]); n++ }
        val keep = min(0.72f, (0.20 / max(sum / n / 255.0, 0.01)).toFloat())
        for (y in 0 until H) {
            val d = y * 860f / H // in the design's units
            val m1 = ease(490f, 600f, d); val m2 = ease(550f, 670f, d); val m3 = ease(610f, 760f, d)
            val dark = ease(470f, 700f, d); val dim = 1 - (1 - keep) * dark; val lively = 1 + 0.18f * dark
            val t = if (bar) 1 - ease(77f, 172f, d) else 0f
            val shade = (if (bar) 1 - 0.55f * t else 1f) * (1 - 0.42f * (1 - ease(0f, 155f, d)))
            for (x in 0 until W) {
                val i = y * W + x; val p = out[i]
                if (m1 == 0f && t == 0f && dark == 0f && shade == 1f) continue
                var r = (p shr 16 and 255).toFloat(); var g = (p shr 8 and 255).toFloat(); var b = (p and 255).toFloat()
                fun mix(q: Int, m: Float) { r += ((q shr 16 and 255) - r) * m; g += ((q shr 8 and 255) - g) * m; b += ((q and 255) - b) * m }
                if (t > 0f) mix(b2[i], t)
                if (m1 > 0f) { mix(b1[i], m1); mix(b2[i], m2); mix(b3[i], m3) }
                val l = 0.3f * r + 0.59f * g + 0.11f * b
                r = (l + (r - l) * lively) * dim * shade; g = (l + (g - l) * lively) * dim * shade; b = (l + (b - l) * lively) * dim * shade
                out[i] = (255 shl 24) or (r.coerceIn(0f, 255f).toInt() shl 16) or (g.coerceIn(0f, 255f).toInt() shl 8) or b.coerceIn(0f, 255f).toInt()
            }
        }
        return Bitmap.createBitmap(out, W, H, Bitmap.Config.ARGB_8888)
    }

    private fun light(p: Int) = 0.3 * (p shr 16 and 255) + 0.59 * (p shr 8 and 255) + 0.11 * (p and 255)
    private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

    /** three box blurs in a row look like a soft lens */
    private fun blur(b: Bitmap, radius: Int): Bitmap {
        val w = b.width; val h = b.height
        var from = pixels(b); var to = IntArray(from.size)
        fun pass(lines: Int, count: Int, at: (Int, Int) -> Int) {
            for (l in 0 until lines) for (i in 0 until count) {
                var r = 0; var g = 0; var bl = 0
                for (k in -radius..radius) { val p = from[at(l, (i + k).coerceIn(0, count - 1))]; r += p shr 16 and 255; g += p shr 8 and 255; bl += p and 255 }
                val n = 2 * radius + 1
                to[at(l, i)] = (255 shl 24) or (r / n shl 16) or (g / n shl 8) or (bl / n)
            }
            val s = from; from = to; to = s
        }
        repeat(3) { pass(h, w) { l, i -> l * w + i }; pass(w, h) { l, i -> i * w + l } }
        return Bitmap.createBitmap(from, w, h, Bitmap.Config.ARGB_8888)
    }
}

@Composable
fun Picture(path: String, w: Int, h: Int, modifier: Modifier = Modifier, align: Alignment = Alignment.Center) {
    val image by produceState<ImageBitmap?>(Pictures.ready("$path@$w")?.asImageBitmap(), path, w) {
        if (value == null) value = Pictures.tile(path, w, h)?.asImageBitmap()
    }
    image?.let { Image(it, null, modifier, alignment = align, contentScale = ContentScale.Crop) }
}

@Composable
fun BigPicture(path: String, bar: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current.applicationContext
    val image by produceState<ImageBitmap?>(Pictures.ready("$path#$bar")?.asImageBitmap(), path, bar) {
        if (value == null) value = Pictures.splash(context, path, bar)?.asImageBitmap()
    }
    image?.let { Image(it, null, modifier, contentScale = ContentScale.FillBounds) }
}

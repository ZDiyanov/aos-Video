package com.archos.mediacenter.video.tvui

import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.preference.PreferenceManager
import com.archos.filecorelibrary.FileUtils
import com.archos.mediacenter.video.CustomApplication
import com.archos.mediacenter.video.UiChoiceDialog
import com.archos.mediacenter.video.browser.PermissionChecker
import com.archos.mediacenter.video.leanback.channels.ChannelManager
import com.archos.mediacenter.video.leanback.channels.WatchNextManager
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.AutoScrapeService

/** The new home for TVs. Nova's own home stays as it was and is one box away. */
class TvHomeActivity : FragmentActivity() {
    private lateinit var state: TvState
    private lateinit var permissions: PermissionChecker
    private val handler = Handler(Looper.getMainLooper())
    private val reload = Runnable { state.refresh() }

    private val watcher = object : ContentObserver(handler) {
        // a scan changes the library many times a second
        override fun onChange(selfChange: Boolean) { handler.removeCallbacks(reload); handler.postDelayed(reload, 1500) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        (application as CustomApplication).loadLocale()
        // every list is read again anyway, so nothing old needs to be brought back
        super.onCreate(null)
        val prefs = PreferenceManager.getDefaultSharedPreferences(this)
        prefs.edit().apply {
            UiChoiceDialog.updateUiModePreferencesInEditor(this@TvHomeActivity, this)
            if (savedInstanceState == null) putBoolean("user_paused_video", false)
        }.apply()
        LoaderUtils.mMustHideWatchedVideo = prefs.getBoolean("hide_watched", false)
        LoaderUtils.mSmartRecentlyRows = prefs.getBoolean("smart_recently_rows", false)
        permissions = PermissionChecker(FileUtils.hasManageExternalStoragePermission(applicationContext))
        AutoScrapeService.registerObserver(this)

        val own = getSharedPreferences("tvui", Context.MODE_PRIVATE)
        state = TvState(NovaRepo(this), lifecycleScope).apply {
            textSize = own.getFloat("text", 1f)
            onLeave = { finish() }
            onTextSize = { own.edit().putFloat("text", it).apply() }
        }
        setContent { Canvas1920(state.textSize) { TvApp(state) } }
        contentResolver.registerContentObserver(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, true, watcher)
        handler.post {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ChannelManager.refreshChannels(this)
                WatchNextManager.refreshWatchNext(this)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        CustomApplication.loadLocale(resources)
        permissions.checkAndRequestPermission(this)
        state.refresh()
    }

    @Deprecated("Nova's permission helper still uses it")
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        @Suppress("UNCHECKED_CAST")
        this.permissions.onRequestPermissionsResult(requestCode, permissions as Array<String>, grantResults, this)
    }

    override fun onDestroy() {
        contentResolver.unregisterContentObserver(watcher)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

/** One unit is one pixel of the 1920 x 1080 design on any TV. Text can be larger on its own. */
@Composable
fun Canvas1920(textSize: Float, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalDensity provides Density(constraints.maxWidth / 1920f, textSize), content = content)
    }
}

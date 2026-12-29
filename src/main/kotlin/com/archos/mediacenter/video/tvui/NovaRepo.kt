package com.archos.mediacenter.video.tvui

import android.app.Activity
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import android.util.Log
import com.archos.filecorelibrary.NetworkInitialization
import com.archos.mediacenter.utils.ISO639codes
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.browser.adapters.mappers.CollectionCursorMapper
import com.archos.mediacenter.video.browser.adapters.mappers.TvshowCursorMapper
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper
import com.archos.mediacenter.video.browser.adapters.`object`.Base
import com.archos.mediacenter.video.browser.adapters.`object`.Collection
import com.archos.mediacenter.video.browser.adapters.`object`.Episode
import com.archos.mediacenter.video.browser.adapters.`object`.Movie
import com.archos.mediacenter.video.browser.adapters.`object`.Tvshow
import com.archos.mediacenter.video.browser.adapters.`object`.Video
import com.archos.mediacenter.video.browser.loader.AllCollectionsLoader
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader
import com.archos.mediacenter.video.browser.loader.EpisodesLoader
import com.archos.mediacenter.video.browser.loader.LastAddedLoader
import com.archos.mediacenter.video.browser.loader.LastPlayedLoader
import com.archos.mediacenter.video.browser.loader.MovieCollectionLoader
import com.archos.mediacenter.video.browser.loader.MoviesLoader
import com.archos.mediacenter.video.browser.loader.NonScrapedVideosLoader
import com.archos.mediacenter.video.browser.loader.VideoLoader
import com.archos.mediacenter.video.browser.loader.WatchingUpNextLoader
import com.archos.mediacenter.video.info.VideoInfoCommonClass
import com.archos.mediacenter.video.leanback.MainActivityLeanback
import com.archos.mediacenter.video.leanback.VideosByListActivity
import com.archos.mediacenter.video.leanback.animes.AllAnimesGridActivity
import com.archos.mediacenter.video.leanback.collections.CollectionActivity
import com.archos.mediacenter.video.leanback.collections.CollectionFragment
import com.archos.mediacenter.video.leanback.details.VideoDetailsActivity
import com.archos.mediacenter.video.leanback.details.VideoDetailsFragment
import com.archos.mediacenter.video.leanback.filebrowsing.LocalListingActivity
import com.archos.mediacenter.video.leanback.network.NetworkRootActivity
import com.archos.mediacenter.video.leanback.nonscraped.NonScrapedVideosActivity
import com.archos.mediacenter.video.leanback.scrapping.ManualShowScrappingActivity
import com.archos.mediacenter.video.leanback.scrapping.ManualVideoScrappingActivity
import com.archos.mediacenter.video.leanback.search.VideoSearchActivity
import com.archos.mediacenter.video.leanback.settings.VideoSettingsActivity
import com.archos.mediacenter.video.leanback.tvshow.EpisodesByDateActivity
import com.archos.mediacenter.video.leanback.tvshow.TvshowActivity
import com.archos.mediacenter.video.leanback.tvshow.TvshowFragment
import com.archos.mediacenter.video.player.PlayerActivity
import com.archos.mediacenter.video.player.PrivateMode
import com.archos.mediacenter.video.utils.DbUtils
import com.archos.mediacenter.video.utils.ExternalPlayerWithResultStarter
import com.archos.mediacenter.video.utils.PlayUtils
import com.archos.mediacenter.video.utils.SubtitlesDownloaderActivity2
import com.archos.mediacenter.video.utils.WebUtils
import com.archos.mediaprovider.ImportState
import com.archos.mediaprovider.video.LoaderUtils
import com.archos.mediaprovider.video.NetworkAutoRefresh
import com.archos.mediaprovider.video.NetworkScannerReceiver
import com.archos.mediaprovider.video.VideoStore
import com.archos.mediascraper.AutoScrapeService
import com.archos.mediascraper.EpisodeTags
import com.archos.mediascraper.ScraperImage
import com.archos.mediascraper.VideoTags
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/** Feeds the new screens from the lists, player and actions Nova already has. Nothing is stored here. */
class NovaRepo(private val activity: Activity) : TvRepo {

    private val extra = arrayOf(
        "genres", "date_added", "width", "height", "bd_large_url",
        VideoStore.Video.VideoColumns.ARCHOS_VIDEO_FOURCC_CODEC,
        VideoStore.Video.VideoColumns.ARCHOS_AUDIO_WAVE_CODEC,
        VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_VIDEO_FORMAT,
        VideoStore.Video.VideoColumns.ARCHOS_CALCULATED_BEST_AUDIOTRACK_FORMAT,
        VideoStore.Video.VideoColumns.ARCHOS_GUESSED_VIDEO_FORMAT,
        VideoStore.Video.VideoColumns.ARCHOS_GUESSED_AUDIO_FORMAT,
    )

    // Nova only keeps the address of some wide pictures and gets the file when a page is opened.
    // The new screens show them everywhere, so the ones that are missing are fetched with Nova's own downloader.
    private val addresses = ConcurrentHashMap<String, Pair<String, ScraperImage.Type>>()

    init {
        val app = activity.applicationContext
        Pictures.fetch = { file ->
            addresses[file]?.let { (url, type) ->
                ScraperImage(type, null).run { largeFile = file; largeUrl = url; download(app) }
            } == true
        }
    }

    private fun remember(file: String, url: String?, type: ScraperImage.Type) { if (url != null) addresses[file] = url to type }

    private fun Cursor.backdrop(type: ScraperImage.Type): String? = text("bd_large_file")?.also { remember(it, text("bd_large_url"), type) }

    /** Loaders must be made on the main thread, but their query runs off it. */
    private suspend fun <T> read(more: Array<String>, make: () -> VideoLoader, bind: (Cursor) -> T): List<T> {
        val loader = withContext(Dispatchers.Main) { make() }
        return withContext(Dispatchers.IO) {
            val base = loader.projection?.toList().orEmpty()
            val columns = (base + more.filter { m -> base.none { it.equals(m, true) } }).toTypedArray()
            val out = ArrayList<T>()
            activity.contentResolver.query(loader.uri, columns, loader.selection, loader.selectionArgs, loader.sortOrder)?.use { c ->
                while (c.moveToNext()) out.add(bind(c))
            }
            out
        }
    }

    private suspend fun videos(make: () -> VideoLoader): List<Item> {
        val mapper = VideoCursorMapper()
        var bound = false
        return read(extra, make) { c ->
            if (!bound) { mapper.publicBindColumns(c); bound = true }
            film(mapper.publicBind(c) as Video, c)
        }
    }

    override suspend fun library(): Library = Library(
        watching = safe("watching") { videos { WatchingUpNextLoader(activity) } },
        added = safe("added") { videos { LastAddedLoader(activity) } },
        played = safe("played") { videos { LastPlayedLoader(activity) } },
        films = safe("films") { videos { MoviesLoader(activity, true) } },
        shows = safe("series") { shows() },
        collections = safe("collections") { collections() },
        unmatched = safe("not matched") { read(emptyArray(), { NonScrapedVideosLoader(activity) }) { 1 } }.size,
    )

    /** one list that cannot be read must not take the others with it */
    private suspend fun <T> safe(name: String, read: suspend () -> List<T>): List<T> = try {
        read()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("NovaTvUi", "could not read $name", e)
        emptyList()
    }

    private suspend fun shows(): List<Item> {
        val mapper = TvshowCursorMapper()
        var bound = false
        return read(arrayOf("genres", "bd_large_file", "bd_large_url", "date_added"), { AllTvshowsLoader(activity) }) { c ->
            if (!bound) { mapper.bindColumns(c); bound = true }
            val s = mapper.bind(c) as Tvshow
            val genres = split(c.text("genres"))
            val year = premiered(c.number(VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED))
            Item(
                key = "s${s.tvshowId}", kind = Kind.SHOW, title = s.name.orEmpty(),
                sub = line(year.toString(), genres.firstOrNull(), count(s.episodeCount, "episode")),
                note = s.plot.orEmpty(), backdrop = c.backdrop(ScraperImage.Type.SHOW_BACKDROP), poster = path(s.posterUri),
                watched = s.episodeCount > 0 && s.episodeWatchedCount >= s.episodeCount, pinned = s.isPinned,
                left = line(count(s.seasonCount, "season"), count(s.episodeCount, "episode")),
                year = year, genres = genres, rating = s.rating, age = s.contentRating.orEmpty(),
                added = c.number("date_added"), showId = s.tvshowId, source = s,
            )
        }
    }

    private suspend fun collections(): List<Item> {
        val mapper = CollectionCursorMapper()
        var bound = false
        return read(arrayOf(VideoStore.Video.VideoColumns.SCRAPER_C_BACKDROP_LARGE_URL), { AllCollectionsLoader(activity) }) { c ->
            if (!bound) { mapper.bindColumns(c); bound = true }
            val s = mapper.bind(c) as Collection
            Item(
                key = "c${s.collectionId}", kind = Kind.COLLECTION, title = s.name.orEmpty(),
                sub = "${count(s.movieCollectionCount, "film")}, ${s.movieCollectionWatchedCount} watched",
                note = s.plot.orEmpty(), backdrop = path(s.backdropUri)?.also { remember(it, c.text(VideoStore.Video.VideoColumns.SCRAPER_C_BACKDROP_LARGE_URL), ScraperImage.Type.COLLECTION_BACKDROP) }, poster = path(s.posterUri),
                watched = s.movieCollectionCount > 0 && s.movieCollectionWatchedCount >= s.movieCollectionCount,
                source = s,
            )
        }
    }

    override suspend fun episodes(show: Item): List<Item> = videos { EpisodesLoader(activity, show.showId, -1, true) }

    override suspend fun inCollection(collection: Item): List<Item> =
        videos { MovieCollectionLoader(activity, (collection.source as Collection).collectionId) }

    private fun film(v: Video, c: Cursor): Item {
        val end = v.resumeMs == PlayerActivity.LAST_POSITION_END
        val duration = v.durationMs
        val part = if (v.resumeMs > 0 && duration > 0) (v.resumeMs.toFloat() / duration).coerceIn(0.01f, 1f) else 0f
        val minutes = duration / 60000
        val genres = split(c.text("genres"))
        val base = Item(
            key = "v${v.id}", kind = Kind.FILE, title = v.name.orEmpty().ifEmpty { v.filenameNonCryptic.orEmpty() },
            sub = line(length(minutes), if (v.size > 0) Formatter.formatFileSize(activity, v.size) else null),
            backdrop = c.backdrop(if (v is Episode) ScraperImage.Type.SHOW_BACKDROP else ScraperImage.Type.MOVIE_BACKDROP), poster = path(v.posterUri), tags = tags(v, c),
            progress = part, left = if (part > 0f) length(((duration - v.resumeMs) / 60000).coerceAtLeast(1)) + " left" else "",
            watched = v.isWatched || end, genres = genres, minutes = minutes, added = c.number("date_added"),
            files = v.occurencies.coerceAtLeast(1), source = v,
        )
        return when (v) {
            is Movie -> base.copy(
                kind = Kind.FILM, sub = line(v.year.toString(), genres.firstOrNull(), length(minutes)),
                note = v.descriptionBody.orEmpty(), year = v.year, rating = v.rating, age = v.contentRating.orEmpty(), pinned = v.isPinned,
            )
            is Episode -> base.copy(
                kind = Kind.EPISODE, title = v.showName.orEmpty(),
                sub = line("S${v.seasonNumber}, E${v.episodeNumber}", v.episodeName, length(minutes)),
                note = v.descriptionBody.orEmpty(), season = v.seasonNumber, episode = v.episodeNumber,
                rating = v.episodeRating, age = v.contentRating.orEmpty(),
                still = path(v.pictureUri)?.takeIf { File(it).exists() },
                showId = c.number(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID),
            )
            else -> base
        }
    }

    // ---- small marks. The scan already stores codec numbers for every file, so tiles need no extra reading.

    private fun tags(v: Video, c: Cursor): List<Tag> {
        val out = ArrayList<Tag>()
        when (v.normalizedDefinition) {
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_4K -> out.add(Tag(Icons.SCREEN, "4K"))
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_1080P, VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_720P -> out.add(Tag(Icons.SCREEN, "HD"))
            VideoStore.Video.VideoColumns.ARCHOS_DEFINITION_SD -> out.add(Tag(Icons.SCREEN, "SD"))
        }
        if (v.is3D) out.add(Tag(Icons.SCREEN, "3D"))
        val codec = codecName(fourcc(c.number(VideoStore.Video.VideoColumns.ARCHOS_VIDEO_FOURCC_CODEC)))
            .ifEmpty { codecName(v.calculatedVideoFormat.orEmpty().ifEmpty { v.guessedVideoFormat.orEmpty() }) }
        if (codec == "Dolby Vision") out.add(Tag(Icons.HDR, codec)) else if (codec.isNotEmpty()) out.add(Tag(Icons.CHIP, codec))
        val sound = waveName(c.number(VideoStore.Video.VideoColumns.ARCHOS_AUDIO_WAVE_CODEC).toInt()).ifEmpty { soundName(v.guessedAudioFormat.orEmpty()) }
        if (sound.isNotEmpty()) out.add(Tag(if (sound == "Dolby Atmos") Icons.DOME else Icons.WAVE, sound))
        return out
    }

    private fun fourcc(n: Long): String = if (n <= 0) "" else String(CharArray(4) { ((n shr (8 * it)) and 0xff).toInt().toChar() })

    private fun codecName(s: String): String {
        val t = s.uppercase(Locale.ROOT)
        return when {
            t.isBlank() -> ""
            "DVVC" in t || "DOLBY VISION" in t -> "Dolby Vision"
            "AV01" in t || t == "AV1" -> "AV1"
            "HEVC" in t || "265" in t -> "HEVC"
            "264" in t || "AVC" in t -> "H.264"
            "VP9" in t || "VP90" in t -> "VP9"
            "MPG2" in t || "MPEG2" in t || "MPEG-2" in t -> "MPEG-2"
            "XVID" in t || "DIVX" in t || "MP4V" in t || "MPEG4" in t || "MPEG-4" in t -> "MPEG-4"
            else -> ""
        }
    }

    private fun waveName(n: Int): String = when (n) {
        0x2000 -> "Dolby Digital"; 0x4747 -> "Dolby Digital+"; 0x4748 -> "Dolby Atmos"; 0x4646 -> "TrueHD"
        0x2001 -> "DTS"; 0x4848 -> "DTS-HD"; 0x4949 -> "DTS-HD MA"; 0x6780 -> "Opus"; 0xF1AC -> "FLAC"
        0x00FF, 0x1602, 0x706D -> "AAC"; 0x0055 -> "MP3"; else -> ""
    }

    private fun soundName(s: String): String {
        val t = s.uppercase(Locale.ROOT)
        return when {
            t.isBlank() -> ""
            "ATMOS" in t -> "Dolby Atmos"; "TRUEHD" in t -> "TrueHD"
            "EAC3" in t || "E-AC" in t || "DDP" in t -> "Dolby Digital+"; "AC3" in t || "AC-3" in t -> "Dolby Digital"
            // Nova's engine calls DTS "Digital"
            "HD MA" in t -> "DTS-HD MA"; "HD HR" in t -> "DTS-HD"; "DTS" in t || t == "DIGITAL" -> "DTS"
            "OPUS" in t -> "Opus"; "FLAC" in t -> "FLAC"; "AAC" in t -> "AAC"; "MP3" in t -> "MP3"
            else -> s.trim()
        }
    }

    // ---- a film's page

    override suspend fun details(item: Item): Details = withContext(Dispatchers.IO) {
        val tags = runCatching { (item.source as? Base)?.getFullScraperTags(activity) }.getOrNull()
        var actors = tags?.actors.orEmpty()
        if (actors.isEmpty() && tags is EpisodeTags) actors = tags.showTags?.actors.orEmpty()
        val v = item.source as? Video
        Details(
            cast = actors.entries.map { Person(it.key.orEmpty(), it.value.orEmpty()) }.filter { it.name.isNotBlank() },
            directors = tags?.directorsFormatted.orEmpty(),
            writers = tags?.writersFormatted.orEmpty(),
            // for a series the tags can name another title's studio; the library list has the right one
            studios = ((item.source as? Tvshow)?.studio ?: (tags as? VideoTags)?.studiosFormatted).orEmpty(),
            folder = v?.friendlyPath.orEmpty().substringBeforeLast('/', "").let { Uri.decode(it) },
            file = v?.fileNameWithExtension.orEmpty(),
            size = v?.size?.takeIf { it > 0 }?.let { Formatter.formatFileSize(activity, it) }.orEmpty(),
        )
    }

    override suspend fun tracks(item: Item): Tracks? = withContext(Dispatchers.IO) {
        val v = item.source as? Video ?: return@withContext null
        runCatching {
            NetworkInitialization.awaitReadyForSmb(v.fileUri, activity.applicationContext)
            val m = VideoInfoCommonClass.retrieveMetadata(v, activity.applicationContext) ?: return@runCatching null
            // the same thing Nova's own page does: keep it, so the marks are there next time
            if (v.isIndexed && m.videoTrack != null) m.save(activity.applicationContext, v.filePath)
            Tracks(
                width = m.videoWidth, height = m.videoHeight,
                codec = codecName(m.videoTrack?.format.orEmpty()).ifEmpty { m.videoTrack?.format.orEmpty() },
                bitrate = m.videoTrack?.bitRate?.takeIf { it > 0 }?.let { String.format(Locale.getDefault(), "%.1f Mbps", it / 1000f) }.orEmpty(),
                sound = (0 until m.audioTrackNb).mapNotNull { m.getAudioTrack(it) }.map {
                    Sound(language(it.language), it.language.orEmpty().take(3).uppercase(Locale.ROOT), soundName(it.format.orEmpty()), it.channels.orEmpty())
                },
                subtitles = (0 until m.subtitleTrackNb).mapNotNull { m.getSubtitleTrack(it) }.map { language(it.language) }.distinct(),
            )
        }.getOrNull()
    }

    private fun language(code: String?): String =
        if (code.isNullOrBlank() || code == "und") "Unknown language"
        else ISO639codes.getLanguageNameForLetterCode(code).orEmpty().replaceFirstChar { it.uppercase() }.ifEmpty { code }

    // ---- actions, all of them Nova's own

    private val starter = object : ExternalPlayerWithResultStarter {
        override fun startActivityWithResultListener(intent: Intent) = activity.startActivity(intent)
    }

    override fun play(item: Item, fromStart: Boolean) {
        val v = item.source as? Video ?: return
        val resume = !fromStart && v.resumeMs > 0
        PlayUtils.startVideo(activity, v, if (resume) PlayerActivity.RESUME_FROM_LAST_POS else PlayerActivity.RESUME_NO, false, if (resume) v.resumeMs else -1, starter, -1L)
    }

    override fun setWatched(item: Item, watched: Boolean) {
        when (val s = item.source) {
            is Video -> if (watched) DbUtils.markAsRead(activity, s) else DbUtils.markAsNotRead(activity, s)
            is Collection -> if (watched) DbUtils.markAsRead(activity, s) else DbUtils.markAsNotRead(activity, s)
        }
    }

    override fun setPinned(item: Item, pinned: Boolean) {
        val s = item.source as? Base ?: return
        if (pinned) DbUtils.markAsPinned(activity, s) else DbUtils.markAsNotPinned(activity, s)
    }

    private fun go(c: Class<*>, fill: Intent.() -> Unit = {}) = activity.startActivity(Intent(activity, c).apply(fill))

    override fun open(place: Place) {
        when (place) {
            Place.SEARCH -> go(VideoSearchActivity::class.java)
            Place.SETTINGS -> go(VideoSettingsActivity::class.java)
            Place.NETWORK -> go(NetworkRootActivity::class.java)
            Place.STORAGE -> go(LocalListingActivity::class.java)
            Place.LISTS -> go(VideosByListActivity::class.java)
            Place.UNMATCHED -> go(NonScrapedVideosActivity::class.java)
            Place.EPISODES_BY_DATE -> go(EpisodesByDateActivity::class.java)
            Place.ANIME -> go(AllAnimesGridActivity::class.java)
            Place.RESCAN -> NetworkAutoRefresh.forceRescan(activity)
            Place.PRIVATE_MODE -> {
                if (!PrivateMode.isActive() && PrivateMode.canShowDialog(activity)) PrivateMode.showDialog(activity)
                PrivateMode.toggle(activity)
            }
            Place.HELP -> WebUtils.openWebLink(activity, activity.getString(R.string.faq_url))
            Place.OLD_SCREENS -> go(MainActivityLeanback::class.java)
        }
    }

    override fun act(item: Item, act: Act) {
        val s = item.source
        when (act) {
            Act.SUBTITLES -> if (s is Video) go(SubtitlesDownloaderActivity2::class.java) {
                action = Intent.ACTION_MAIN
                putExtra(SubtitlesDownloaderActivity2.FILE_URL, s.filePath)
                if (s.name != null) putExtra(SubtitlesDownloaderActivity2.FILE_NAME, s.name)
            }
            Act.MATCH -> when (s) {
                is Video -> go(ManualVideoScrappingActivity::class.java) { putExtra(ManualVideoScrappingActivity.EXTRA_VIDEO, s) }
                is Tvshow -> go(ManualShowScrappingActivity::class.java) {
                    putExtra(ManualShowScrappingActivity.EXTRA_TVSHOW_NAME, s.name)
                    putExtra(ManualShowScrappingActivity.EXTRA_TVSHOW_ID, s.tvshowId)
                }
            }
            Act.OLD_PAGE -> when (s) {
                is Video -> go(VideoDetailsActivity::class.java) {
                    putExtra(VideoDetailsFragment.EXTRA_VIDEO, s)
                    putExtra(VideoDetailsFragment.EXTRA_LIST_ID, -1L)
                    putExtra(VideoDetailsFragment.EXTRA_FORCE_VIDEO_SELECTION, false)
                    putExtra(VideoDetailsFragment.EXTRA_SHOULD_LOAD_BACKDROP, true)
                }
                is Tvshow -> go(TvshowActivity::class.java) { putExtra(TvshowFragment.EXTRA_TVSHOW, s) }
                is Collection -> go(CollectionActivity::class.java) { putExtra(CollectionFragment.EXTRA_COLLECTION, s) }
            }
        }
    }

    override fun clock(): String = DateFormat.getTimeFormat(activity).format(Date())

    override fun scanning(): String? = when {
        NetworkScannerReceiver.isScannerWorking() || ImportState.VIDEO.isInitialImport || ImportState.VIDEO.isRegularImport -> "Looking for new files"
        AutoScrapeService.getNumberOfFilesRemainingToProcess() > 0 -> "Matching films, ${AutoScrapeService.getNumberOfFilesRemainingToProcess()} left"
        LoaderUtils.getScrapeInProgress() -> "Matching films"
        else -> null
    }

    override val privateMode: Boolean get() = PrivateMode.isActive()

    private fun Cursor.text(column: String): String? = getColumnIndex(column).let { if (it < 0) null else getString(it) }?.takeIf { it.isNotBlank() }
    private fun Cursor.number(column: String): Long = getColumnIndex(column).let { if (it < 0) 0L else runCatching { getLong(it) }.getOrDefault(0L) }
    /** Nova stores a whole date here, in milliseconds; some old entries hold just the year */
    private fun premiered(n: Long): Int = if (n in 0..3000) n.toInt() else Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = n }.get(Calendar.YEAR)
    private fun split(s: String?): List<String> = s.orEmpty().split(',', '|').map { it.trim() }.filter { it.isNotEmpty() }
    private fun path(u: Uri?): String? = u?.path?.takeIf { it.isNotBlank() }
    private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"
}

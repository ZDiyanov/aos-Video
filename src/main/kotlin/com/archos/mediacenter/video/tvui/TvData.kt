package com.archos.mediacenter.video.tvui

// What the new TV screens show. They only know these types and TvRepo, never Nova's
// database directly, so they can also be drawn in a test with made-up films.

enum class Kind { FILM, EPISODE, SHOW, COLLECTION, FILE }

data class Tag(val icon: String, val text: String)

data class Item(
    val key: String,
    val kind: Kind,
    val title: String,
    val sub: String,
    val note: String = "",
    val backdrop: String? = null,
    val poster: String? = null,
    /** an episode's own picture */
    val still: String? = null,
    val tags: List<Tag> = emptyList(),
    val progress: Float = 0f,
    val left: String = "",
    val watched: Boolean = false,
    val pinned: Boolean = false,
    val year: Int = 0,
    val genres: List<String> = emptyList(),
    val minutes: Int = 0,
    val rating: Float = 0f,
    val age: String = "",
    val added: Long = 0,
    val files: Int = 1,
    val season: Int = 0,
    val episode: Int = 0,
    val showId: Long = -1,
    /** the Nova object behind this item: Video, Tvshow or Collection */
    val source: Any? = null,
)

data class Library(
    val watching: List<Item> = emptyList(),
    val added: List<Item> = emptyList(),
    val played: List<Item> = emptyList(),
    val films: List<Item> = emptyList(),
    val shows: List<Item> = emptyList(),
    val collections: List<Item> = emptyList(),
    val unmatched: Int = 0,
) {
    val pinned: List<Item> get() = (films + shows).filter { it.pinned }
    val empty: Boolean get() = films.isEmpty() && shows.isEmpty() && added.isEmpty() && watching.isEmpty()

    /** the big pictures on Home: what you are watching, then what is new */
    val featured: List<Item>
        get() = (watching.take(3) + added.take(6) + films.take(6)).filter { it.backdrop != null }
            .distinctBy { if (it.kind == Kind.EPISODE) "s${it.showId}" else it.key }.take(5)
}

data class Person(val name: String, val role: String)

data class Details(
    val cast: List<Person> = emptyList(),
    val directors: String = "",
    val writers: String = "",
    val studios: String = "",
    val folder: String = "",
    val file: String = "",
    val size: String = "",
)

data class Sound(val language: String, val code: String, val format: String, val channels: String)

/** Read from the file itself, so it arrives a moment after the page does. */
data class Tracks(
    val width: Int = 0,
    val height: Int = 0,
    val codec: String = "",
    val bitrate: String = "",
    val sound: List<Sound> = emptyList(),
    val subtitles: List<String> = emptyList(),
)

/** Parts of Nova that keep their current screens for now. */
enum class Place { SEARCH, SETTINGS, NETWORK, STORAGE, LISTS, UNMATCHED, RESCAN, EPISODES_BY_DATE, ANIME, PRIVATE_MODE, HELP, OLD_SCREENS }

enum class Act { SUBTITLES, MATCH, OLD_PAGE }

interface TvRepo {
    suspend fun library(): Library
    suspend fun details(item: Item): Details
    suspend fun tracks(item: Item): Tracks?
    suspend fun episodes(show: Item): List<Item>
    suspend fun inCollection(collection: Item): List<Item>
    fun play(item: Item, fromStart: Boolean)
    fun setWatched(item: Item, watched: Boolean)
    fun setPinned(item: Item, pinned: Boolean)
    fun open(place: Place)
    fun act(item: Item, act: Act)
    fun clock(): String
    /** null when Nova is not adding anything */
    fun scanning(): String?
    val privateMode: Boolean
}

fun length(minutes: Int): String = when {
    minutes <= 0 -> ""
    minutes < 60 -> "$minutes min"
    minutes % 60 == 0 -> "${minutes / 60} h"
    else -> "${minutes / 60} h ${minutes % 60} min"
}

fun line(vararg parts: String?): String = parts.filter { !it.isNullOrBlank() && it != "0" }.joinToString(" · ")

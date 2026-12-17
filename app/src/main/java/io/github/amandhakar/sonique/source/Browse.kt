package io.github.amandhakar.sonique.source

/** Something that opens to a list of songs: a playlist, an album or an artist. */
/** [sourceId] for playlists kept on the phone ([io.github.amandhakar.sonique.library.PlaylistStore]). */
const val LOCAL_PLAYLISTS = "local"

data class CollectionRef(
    val sourceId: String,
    val kind: Kind,
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUrl: String? = null,
) {
    enum class Kind { PLAYLIST, ALBUM, ARTIST }
}

/** One card on a shelf. */
sealed interface ShelfItem {
    data class Song(val track: Track) : ShelfItem

    data class Collection(val ref: CollectionRef) : ShelfItem
}

/** A titled row, such as "Quick picks" or "Trending". */
data class Shelf(val title: String?, val items: List<ShelfItem>) {
    val tracks: List<Track> get() = items.mapNotNull { (it as? ShelfItem.Song)?.track }
}

/** A mood or genre filter at the top of the home screen ("Relax", "Workout"). */
data class HomeChip(val title: String, val token: String)

data class HomeFeed(val chips: List<HomeChip>, val shelves: List<Shelf>)

data class CollectionPage(
    val ref: CollectionRef,
    val description: String?,
    val tracks: List<Track>,
    val shelves: List<Shelf>,
)

/** A source with something to show before you search. */
interface BrowsableSource : MusicSource {
    /** The home feed, or the feed for one [chip]. */
    suspend fun home(chip: HomeChip? = null): HomeFeed

    suspend fun open(ref: CollectionRef): CollectionPage
}

package dev.gruebling.navi.core.model

/**
 * Where a song in the queue came from: the screen that started the queue, or "queue" for songs added by hand.
 * Travels with each queue item and is sent with the player events (homelab listen-events), so the server can tell
 * e.g. a skip inside Weekly Discovery from a skip in a shuffled library.
 */
data class PlaySource(val kind: Kind, val id: String? = null) {
    enum class Kind(val wire: String) {
        Album("album"),
        Playlist("playlist"),
        Artist("artist"),
        TopSongs("top_songs"),
        Mix("mix"),
        Search("search"),
        Favorites("favorites"),
        Home("home"),
        Releases("releases"),
        You("you"),
        Queue("queue"),
        Other("other"),
        ;

        companion object {
            fun fromWire(value: String?): Kind? = entries.firstOrNull { it.wire == value }
        }
    }

    companion object {
        val Queue = PlaySource(Kind.Queue)
        val Mix = PlaySource(Kind.Mix)
    }
}

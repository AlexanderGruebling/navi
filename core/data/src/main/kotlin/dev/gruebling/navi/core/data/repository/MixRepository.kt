package dev.gruebling.navi.core.data.repository

import dev.gruebling.navi.core.data.di.DefaultDispatcher
import dev.gruebling.navi.core.data.mapping.toDomain
import dev.gruebling.navi.core.data.mapping.toEntity
import dev.gruebling.navi.core.data.util.suspendRunCatching
import dev.gruebling.navi.core.database.dao.SongDao
import dev.gruebling.navi.core.model.Song
import dev.gruebling.navi.core.network.SubsonicApi
import dev.gruebling.navi.core.network.ok
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Instant mixes: songs similar to a song or artist, from the server's getSimilarSongs (Last.fm via Navidrome). */
@Singleton
class MixRepository @Inject constructor(
    private val api: SubsonicApi,
    private val songDao: SongDao,
    @DefaultDispatcher private val cpu: CoroutineDispatcher,
) {
    /**
     * Songs similar to [seedId] (a song or artist id), without the seed itself. When a song has no similar songs of
     * its own, [fallbackArtistId] (usually the song's artist) is asked instead. Results go into the song cache too.
     */
    suspend fun similarSongs(seedId: String, fallbackArtistId: String? = null, count: Int = 50): Result<List<Song>> =
        suspendRunCatching {
            withContext(cpu) {
                var songs = fetch(seedId, count)
                if (songs.isEmpty() && fallbackArtistId != null && fallbackArtistId != seedId) {
                    songs = fetch(fallbackArtistId, count)
                }
                val entities = songs.filter { it.id != seedId }.distinctBy { it.id }.map { it.toEntity() }
                songDao.upsert(entities)
                entities.map { it.toDomain() }
            }
        }

    private suspend fun fetch(id: String, count: Int) = api.getSimilarSongs(id, count).ok().similarSongs?.song.orEmpty()
}

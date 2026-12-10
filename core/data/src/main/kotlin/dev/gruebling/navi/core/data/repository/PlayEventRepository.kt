package dev.gruebling.navi.core.data.repository

import dev.gruebling.navi.core.data.util.suspendRunCatching
import dev.gruebling.navi.core.database.dao.PlaybackDao
import dev.gruebling.navi.core.database.entity.PendingPlayEventEntity
import dev.gruebling.navi.core.datastore.ListeningStatsStore
import dev.gruebling.navi.core.network.CredentialsSource
import dev.gruebling.navi.core.network.GetItUrls
import dev.gruebling.navi.core.network.PlayEventsApi
import dev.gruebling.navi.core.network.model.PlayEventBatchDto
import dev.gruebling.navi.core.network.model.PlayEventDto
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException

/**
 * Player events (see PlayEventTracker) go to the stats site (homelab listen-events) for skip-aware stats. They are
 * not urgent: they wait in an outbox and go out in batches, every [FLUSH_INTERVAL_MS] or once [BATCH_TRIGGER] are
 * waiting, and whenever playback starts up. Off the home network (no VPN) they simply wait.
 */
@Singleton
class PlayEventRepository @Inject constructor(
    private val api: PlayEventsApi,
    private val dao: PlaybackDao,
    private val store: ListeningStatsStore,
    private val credentials: CredentialsSource,
    private val json: Json,
    private val clock: Clock,
) {
    private val flushLock = Mutex()
    private var lastAttemptMs = 0L

    suspend fun record(event: PlayEventDto) {
        val user = credentials.current()?.username ?: return
        dao.insertPlayEvent(PendingPlayEventEntity(user = user, json = json.encodeToString(event)))
        dao.trimPlayEvents(MAX_PENDING)
        val due = clock.now().toEpochMilliseconds() - lastAttemptMs >= FLUSH_INTERVAL_MS
        if (due || dao.pendingPlayEventCount(user) >= BATCH_TRIGGER) flush()
    }

    /** Sends waiting events of the signed-in user; stops at the first failure and keeps the rest. */
    suspend fun flush() = flushLock.withLock {
        val login = credentials.current() ?: return@withLock
        val base = store.siteUrl.first().trim()
        if (base.isEmpty()) return@withLock // stats site turned off: keep them (bounded) in case it comes back
        lastAttemptMs = clock.now().toEpochMilliseconds()
        val url = suspendRunCatching { GetItUrls.build(base, login, listOf("events")).toString() }.getOrNull()
            ?: return@withLock
        while (true) {
            val batch = dao.pendingPlayEvents(login.username, BATCH_SIZE)
            if (batch.isEmpty()) return@withLock
            val events = batch.mapNotNull { row ->
                try {
                    json.decodeFromString<PlayEventDto>(row.json)
                } catch (_: SerializationException) {
                    null // written by an older build in another shape: not worth keeping
                } catch (_: IllegalArgumentException) {
                    null
                }
            }
            val error = if (events.isEmpty()) null else suspendRunCatching { api.send(url, PlayEventBatchDto(events)) }.exceptionOrNull()
            when {
                error == null -> dao.deletePlayEvents(batch.map { it.id })
                // The server refused the batch itself (malformed, too big): sending it again won't help.
                error is HttpException && error.code() in DROP_CODES -> dao.deletePlayEvents(batch.map { it.id })
                else -> return@withLock // offline, server down, key not accepted right now: retry later
            }
        }
    }

    companion object {
        const val BATCH_SIZE = 200
        const val BATCH_TRIGGER = 20
        const val FLUSH_INTERVAL_MS = 15 * 60 * 1000L
        /** ~2 months of listening; older events go first if the server stays out of reach that long. */
        const val MAX_PENDING = 5_000
        private val DROP_CODES = setOf(400, 404, 413, 422)
    }
}

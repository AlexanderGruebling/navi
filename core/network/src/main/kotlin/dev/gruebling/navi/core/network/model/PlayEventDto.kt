package dev.gruebling.navi.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * One song that played, as homelab `listen-events` takes it (schema in its docstring). Times in ms; `*_at` are Unix
 * epoch. No default values: the shared Json doesn't encode defaults, and the server should see every field.
 */
@Serializable
data class PlayEventDto(
    val id: String,
    @SerialName("song_id") val songId: String,
    @SerialName("started_at") val startedAt: Long,
    @SerialName("ended_at") val endedAt: Long,
    @SerialName("listened_ms") val listenedMs: Long,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("start_pos_ms") val startPosMs: Long,
    @SerialName("end_pos_ms") val endPosMs: Long,
    /** completed | next | previous | jump | new_queue | stopped | error */
    val end: String,
    val source: PlaySourceDto?,
    val shuffle: Boolean,
    /** off | one | all */
    val repeat: String,
    val seeks: Int,
    /** Times the song was started over from the beginning ("previous" early in the song, or a seek to 0). */
    val restarts: Int,
    val scrobbled: Boolean,
    val app: String?,
)

@Serializable
data class PlaySourceDto(val kind: String, val id: String?)

@Serializable
data class PlayEventBatchDto(val events: List<PlayEventDto>)

@Serializable
data class PlayEventResultDto(val accepted: Int = 0, val duplicates: Int = 0, val rejected: Int = 0)

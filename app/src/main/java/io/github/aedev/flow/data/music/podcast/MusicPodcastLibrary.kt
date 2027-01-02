package io.github.aedev.flow.data.music.podcast

import io.github.aedev.flow.data.local.PlayerPreferences
import io.github.aedev.flow.data.local.ViewHistory
import io.github.aedev.flow.data.music.model.MusicTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

/** An episode stopped part way, and how much of it is left. */
data class ContinueEpisode(
    val track: MusicTrack,
    val minutesLeft: Int,
)

/**
 * The viewer's podcasts. Prime Tube has no podcast-show store yet, so this keeps the account
 * layer's calls working without persisting shows; saved podcast playlists still land in the
 * library as ordinary music playlists.
 */
class MusicPodcastLibrary
    @Inject
    constructor(
        @Suppress("UNUSED_PARAMETER") viewHistory: ViewHistory,
        @Suppress("UNUSED_PARAMETER") preferences: PlayerPreferences,
    ) {
        val shows: Flow<Set<String>> = flowOf(emptySet())

        val continueListening: Flow<List<ContinueEpisode>> = flowOf(emptyList())

        suspend fun isShow(@Suppress("UNUSED_PARAMETER") id: String): Boolean = false

        suspend fun keepShow(@Suppress("UNUSED_PARAMETER") id: String) = Unit

        suspend fun dropShow(@Suppress("UNUSED_PARAMETER") id: String) = Unit
    }

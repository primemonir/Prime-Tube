package io.github.aedev.flow.ui.components.music.section

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aedev.flow.R
import io.github.aedev.flow.data.music.model.MusicItemType
import io.github.aedev.flow.data.music.model.MusicTrack
import io.github.aedev.flow.data.recommendation.MusicSection
import io.github.aedev.flow.ui.components.shared.FlowFeedProgress
import io.github.aedev.flow.ui.screens.music.MusicUiState

/**
 * The signed-in account's music home: its first [lead] shelves as YouTube Music sent them, then the four shelves
 * Prime Tube's music brain builds from the viewer's own plays, then every later shelf. The next page is asked for
 * each time the end comes into view with a new cursor, so a page that adds little never stalls the walk. A shelf
 * with a page of its own behind YouTube Music's "More" grows from that page once it is scrolled to its end.
 */
@Suppress("LongParameterList")
internal fun LazyListScope.musicAccountHomeFeed(
    uiState: MusicUiState,
    lead: Int,
    shown: (MusicHomeShelf) -> Boolean,
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
    onCollectionMenu: (MusicTrack) -> Unit,
    onLoadMore: () -> Unit,
    onShelfEnd: (MusicSection) -> Unit,
) {
    val downloaded = uiState.downloadedTrackIds
    val sections = uiState.dynamicSections
    val split = lead.coerceIn(0, sections.size)
    dynamicShelves(sections, 0 until split, downloaded, onSongClick, onAlbumClick, onTrackMenu, onCollectionMenu, onArtistClick, onShelfEnd)

    if (shown(MusicHomeShelf.ON_REPEAT)) {
        brainShelf("on_repeat", { stringResource(R.string.section_on_repeat) }, uiState.onRepeatTracks, onSongClick, onTrackMenu)
    }
    if (shown(MusicHomeShelf.REDISCOVER)) {
        brainShelf("rediscover", { stringResource(R.string.section_rediscover) }, uiState.rediscoverTracks, onSongClick, onTrackMenu)
    }
    if (shown(MusicHomeShelf.DEEP_CUTS)) {
        brainShelf("deep_cuts", { stringResource(R.string.section_deep_cuts) }, uiState.deepCutTracks, onSongClick, onTrackMenu)
    }
    if (shown(MusicHomeShelf.of(HomeSectionType.DAILY_DISCOVER))) {
        dailyDiscover(uiState.dailyDiscover, downloaded, onSongClick, onTrackMenu)
    }

    dynamicShelves(
        sections,
        split until sections.size,
        downloaded,
        onSongClick,
        onAlbumClick,
        onTrackMenu,
        onCollectionMenu,
        onArtistClick,
        onShelfEnd,
    )

    val cursor = uiState.homeContinuation ?: return
    item(key = "home_continuation") {
        LaunchedEffect(cursor) { onLoadMore() }
        if (uiState.isMoreLoading) FlowFeedProgress() else Box(modifier = Modifier.height(0.dp))
    }
}

/** One of the music brain's own shelves, played from under its [key]. */
internal fun LazyListScope.brainShelf(
    key: String,
    title: @Composable () -> String,
    tracks: List<MusicTrack>,
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
) {
    if (tracks.isEmpty()) return
    item(key = key) {
        BrainShelf(
            title = title(),
            tracks = tracks,
            playFrom = key,
            onSongClick = onSongClick,
            onTrackMenu = onTrackMenu,
        )
    }
}

/** The account home's own shelves in [range], keyed so a repeated title never collides in the lazy list. */
@Suppress("LongParameterList")
private fun LazyListScope.dynamicShelves(
    sections: List<MusicSection>,
    range: IntRange,
    downloaded: Set<String>,
    onSongClick: (MusicTrack, List<MusicTrack>, String?) -> Unit,
    onAlbumClick: (String) -> Unit,
    onTrackMenu: (MusicTrack) -> Unit,
    onCollectionMenu: (MusicTrack) -> Unit,
    onArtistClick: (String) -> Unit,
    onShelfEnd: ((MusicSection) -> Unit)? = null,
) {
    for (index in range) {
        val section = sections[index]
        item(key = "dynamic:$index:${section.title}") {
            MusicTrackCardShelf(
                title = section.title,
                tracks = section.tracks,
                keyNamespace = "dynamic_${index}_${section.title}",
                subtitle = section.label,
                leading = section.thumbnailUrl?.let { url -> { MusicSeedThumbnail(url = url, isArtist = false) } },
                downloadedTrackIds = downloaded,
                onTrackClick = { onSongClick(it, section.tracks, section.title) },
                onTrackMenu = onTrackMenu,
                onCollectionClick = { if (it.itemType == MusicItemType.ARTIST) onArtistClick(it.videoId) else onAlbumClick(it.videoId) },
                onCollectionMenu = { if (it.itemType != MusicItemType.ARTIST) onCollectionMenu(it) },
                trackSubtitle = { if (it.itemType == MusicItemType.ARTIST) stringResource(R.string.artist) else it.artist },
                onNearEnd = onShelfEnd?.takeIf { section.moreBrowseId != null }?.let { grow -> { grow(section) } },
            )
        }
    }
}

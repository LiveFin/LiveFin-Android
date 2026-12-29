package com.livefin.android.player

import com.livefin.android.data.model.BaseItemDto
import com.livefin.android.data.model.LiveTvChannelDto
import com.livefin.android.data.sports.LiveGameScore

sealed interface PlaybackRequest {
    data class LiveChannel(
        val channel: LiveTvChannelDto,
        val initialProgram: BaseItemDto? = channel.currentProgram,
        val isRecording: Boolean = false
    ) : PlaybackRequest

    data class VodItem(
        val item: BaseItemDto,
        val localFilePath: String? = null,
        val isDemoLibrary: Boolean = false,
        val episodeQueue: List<BaseItemDto> = emptyList(),
        val isShuffled: Boolean = false
    ) : PlaybackRequest
}

enum class MultiViewLayout(val label: String) {
    GRID("Grid"),
    SIDE_RAIL("Side Rail"),
    CINEMA_DOCK("Cinema Dock"),
    PIP_STACK("PiP Stack")
}

data class MultiViewSlot(
    val id: String,
    val channel: LiveTvChannelDto,
    val program: BaseItemDto? = channel.currentProgram,
    val streamUrl: String? = null,
    val liveStreamId: String? = null,
    val playSessionId: String? = null,
    val liveScore: LiveGameScore? = null,
    val isLoading: Boolean = true,
    val error: String? = null
)

data class PlayerTrackOption(
    val id: String,
    val label: String,
    val language: String?,
    val groupIndex: Int,
    val trackIndex: Int,
    val isSelected: Boolean,
    val jellyfinStreamIndex: Int? = null
)

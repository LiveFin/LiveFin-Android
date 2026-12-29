package com.livefin.android.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import okhttp3.OkHttpClient
import java.io.File

object LiveFinExoPlayerFactory {

    @OptIn(UnstableApi::class)
    fun create(
        context: Context,
        okHttpClient: OkHttpClient,
        handleAudioFocus: Boolean = true,
        isLive: Boolean = true
    ): ExoPlayer {
        val httpFactory = OkHttpDataSource.Factory(okHttpClient)
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaSourceFactory = DefaultMediaSourceFactory(dataSourceFactory)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                if (isLive) 4_000 else 15_000,
                if (isLive) 25_000 else 50_000,
                if (isLive) 1_500 else 2_500,
                if (isLive) 3_000 else 5_000
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, handleAudioFocus)
            .setHandleAudioBecomingNoisy(handleAudioFocus)
            .build()
    }

    fun buildMediaItem(url: String, localFilePath: String? = null): MediaItem {
        val uri = if (!localFilePath.isNullOrBlank()) {
            Uri.fromFile(File(localFilePath))
        } else {
            Uri.parse(url)
        }
        val builder = MediaItem.Builder().setUri(uri)
        val lower = url.lowercase()
        when {
            lower.contains(".m3u8") || lower.contains("live.m3u8") || lower.contains("/hls/") ->
                builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            lower.contains(".mpd") ->
                builder.setMimeType(MimeTypes.APPLICATION_MPD)
        }
        return builder.build()
    }

    fun extractTracks(player: ExoPlayer, trackType: Int): List<PlayerTrackOption> {
        val result = mutableListOf<PlayerTrackOption>()
        val groups = player.currentTracks.groups
        groups.forEachIndexed { gIdx, group ->
            if (group.type == trackType) {
                for (tIdx in 0 until group.length) {
                    val format = group.getTrackFormat(tIdx)
                    val lang = format.language?.uppercase()
                    val label = format.label
                        ?: listOfNotNull(lang, format.codecs?.substringBefore(".")).joinToString(" • ")
                            .ifBlank { "Track ${result.size + 1}" }
                    result.add(
                        PlayerTrackOption(
                            id = "$trackType-$gIdx-$tIdx",
                            label = label,
                            language = lang,
                            groupIndex = gIdx,
                            trackIndex = tIdx,
                            isSelected = group.isTrackSelected(tIdx)
                        )
                    )
                }
            }
        }
        return result
    }

    fun selectTrack(player: ExoPlayer, trackType: Int, option: PlayerTrackOption?) {
        val paramsBuilder = player.trackSelectionParameters.buildUpon()
        if (option == null) {
            paramsBuilder.setTrackTypeDisabled(trackType, true)
            paramsBuilder.clearOverridesOfType(trackType)
        } else {
            paramsBuilder.setTrackTypeDisabled(trackType, false)
            val group = player.currentTracks.groups.getOrNull(option.groupIndex)
            if (group != null) {
                paramsBuilder.setOverrideForType(
                    TrackSelectionOverride(group.mediaTrackGroup, listOf(option.trackIndex))
                )
            }
        }
        player.trackSelectionParameters = paramsBuilder.build()
    }
}

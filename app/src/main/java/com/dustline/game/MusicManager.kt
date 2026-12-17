package com.dustline.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build

/**
 * Background music controller for Sigmex India:
 *  - LOADING -> R.raw.sigmex_loading_music (looping on boot, ID screen, and match loading)
 *  - LOBBY   -> R.raw.sigmex_music_loop (looping in Lobby, Store, Vault, Roster, Profile, Missions, Rank, Settings)
 *  - WIN     -> R.raw.sigmex_win (once on Victory result)
 *  - DEFEAT  -> R.raw.sigmex_defeat (once on Defeat result)
 *  - NONE    -> silent during live 3D gameplay
 */
class MusicManager(private val ctx: Context) {
    enum class Track { NONE, LOADING, LOBBY, WIN, DEFEAT }

    private var player: MediaPlayer? = null
    private var current = Track.NONE
    private var pausedForLifecycle = false
    private val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusReq: AudioFocusRequest? = null

    private fun requestFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                val req = focusReq ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setOnAudioFocusChangeListener { change ->
                        when (change) {
                            AudioManager.AUDIOFOCUS_GAIN -> {
                                val mp = player
                                if (mp != null && Prefs.music) {
                                    val v = volumeFloat()
                                    try {
                                        mp.setVolume(v, v)
                                        if (!mp.isPlaying && !pausedForLifecycle) mp.start()
                                    } catch (_: Throwable) {}
                                }
                            }
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                                val v = volumeFloat() * 0.3f
                                try { player?.setVolume(v, v) } catch (_: Throwable) {}
                            }
                            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                                try { if (player?.isPlaying == true) player?.pause() } catch (_: Throwable) {}
                            }
                            AudioManager.AUDIOFOCUS_LOSS -> {
                                try { if (player?.isPlaying == true) player?.pause() } catch (_: Throwable) {}
                            }
                        }
                    }
                    .build().also { focusReq = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        } catch (_: Throwable) {}
    }

    private fun abandonFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                focusReq?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Throwable) {}
    }

    fun play(track: Track) {
        if (track == Track.NONE) {
            stop()
            return
        }
        val isOneShot = track == Track.WIN || track == Track.DEFEAT
        if (!Prefs.music) {
            val prev = current
            releasePlayerOnly()
            current = if (isOneShot) Track.NONE else track
            pausedForLifecycle = false
            if (prev == Track.NONE) abandonFocus()
            return
        }
        if (!isOneShot && current == track && player?.isPlaying == true) {
            refreshVolume()
            return
        }
        releasePlayerOnly()
        val resId = when (track) {
            Track.LOADING -> R.raw.sigmex_loading_music
            Track.LOBBY -> R.raw.sigmex_music_loop
            Track.WIN -> R.raw.sigmex_win
            Track.DEFEAT -> R.raw.sigmex_defeat
            Track.NONE -> return
        }
        try {
            requestFocus()
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            ctx.resources.openRawResourceFd(resId)?.use { afd ->
                mp.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
            } ?: run {
                mp.release()
                return
            }
            mp.isLooping = !isOneShot
            val vol = volumeFloat()
            mp.setVolume(vol, vol)
            if (isOneShot) {
                mp.setOnCompletionListener {
                    if (player === mp) {
                        try { mp.release() } catch (_: Throwable) {}
                        player = null
                    }
                }
            }
            mp.setOnErrorListener { failed, _, _ ->
                if (player === failed) {
                    try { failed.release() } catch (_: Throwable) {}
                    player = null
                }
                true
            }
            mp.prepare()
            mp.start()
            player = mp
            current = track
            pausedForLifecycle = false
        } catch (_: Throwable) {
            releasePlayerOnly()
            current = if (isOneShot) Track.NONE else track
        }
    }

    private fun volumeFloat(): Float =
        if (!Prefs.music) 0f else (Prefs.vol / 100f).coerceIn(0f, 1f) * 0.88f

    fun refreshVolume() {
        val v = volumeFloat()
        if (!Prefs.music) {
            try { if (player?.isPlaying == true) player?.pause() } catch (_: Throwable) {}
            return
        }
        val mp = player
        if (mp != null) {
            try {
                mp.setVolume(v, v)
                if (!mp.isPlaying && !pausedForLifecycle && (current == Track.LOADING || current == Track.LOBBY)) {
                    requestFocus()
                    mp.start()
                }
            } catch (_: Throwable) {
                if (current == Track.LOADING || current == Track.LOBBY) play(current)
            }
        } else if (!pausedForLifecycle && (current == Track.LOADING || current == Track.LOBBY)) {
            play(current)
        }
    }

    private fun releasePlayerOnly() {
        val mp = player ?: return
        player = null
        try {
            if (mp.isPlaying) mp.stop()
        } catch (_: Throwable) {}
        try { mp.release() } catch (_: Throwable) {}
    }

    fun stop() {
        current = Track.NONE
        pausedForLifecycle = false
        releasePlayerOnly()
        abandonFocus()
    }

    fun pause() {
        val mp = player ?: return
        try {
            if (mp.isPlaying) {
                mp.pause()
                pausedForLifecycle = true
            }
        } catch (_: Throwable) {}
    }

    fun resume() {
        if (!Prefs.music) return
        val wasPaused = pausedForLifecycle
        pausedForLifecycle = false
        val mp = player
        if (mp == null) {
            if (current == Track.LOADING || current == Track.LOBBY) play(current)
            return
        }
        try {
            val v = volumeFloat()
            mp.setVolume(v, v)
            if (wasPaused || ((current == Track.LOADING || current == Track.LOBBY) && !mp.isPlaying)) {
                requestFocus()
                mp.start()
            }
        } catch (_: Throwable) {
            if (current == Track.LOADING || current == Track.LOBBY) play(current)
        }
    }

    fun release() = stop()
}

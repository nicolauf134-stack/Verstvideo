package de.nico.versteckvideo

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer

/**
 * Ein einziger Player für Handy, Android-Auto-Medien-App und Auto-Bildschirm.
 *
 * Verhalten:
 * - Jedes Video startet immer von vorne.
 * - Ist ein Video zu Ende, wiederholt es sich (Dauerschleife).
 * - Erst "Weiter" (Lenkrad, Android Auto, Wischen) wechselt zum nächsten Video.
 *   Nach dem letzten Video geht es wieder mit dem ersten los.
 */
object PlayerHolder {
    private var player: ExoPlayer? = null
    private var internalSeek = false

    var currentList: String = Library.LIST_ALL
        private set

    fun get(context: Context): ExoPlayer {
        player?.let { return it }
        val app = context.applicationContext
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val p = ExoPlayer.Builder(app)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .setSeekBackIncrementMs(30_000)
            .setSeekForwardIncrementMs(30_000)
            // "Zurück" am Lenkrad = vorheriges Video (nicht nur an den Anfang springen)
            .setMaxSeekToPreviousPositionMs(Long.MAX_VALUE)
            .build()
        // Liste im Kreis: "Weiter" ist auch beim letzten Video möglich
        p.repeatMode = Player.REPEAT_MODE_ALL
        p.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                mediaItem?.mediaId?.let { Library.setLast(app, it) }
                // Video ist von selbst zu Ende gelaufen -> dasselbe Video nochmal statt des nächsten
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && !internalSeek && p.mediaItemCount > 1) {
                    val count = p.mediaItemCount
                    val previous = (p.currentMediaItemIndex - 1 + count) % count
                    internalSeek = true
                    try {
                        p.seekTo(previous, 0L)
                    } finally {
                        internalSeek = false
                    }
                }
            }
        })
        player = p
        return p
    }

    /** Merkt sich, aus welcher Liste gerade gespielt wird (z. B. wenn Android Auto eine Liste lädt). */
    fun markList(list: String) {
        currentList = list
    }

    /**
     * Spielt Video [index] aus [list] von vorne. Ist die Liste schon geladen,
     * wird nur gesprungen (flüssiger beim Wischen).
     */
    fun play(context: Context, list: String, index: Int) {
        val p = get(context)
        val items = Library.mediaItems(context, list)
        if (index !in items.indices) return
        currentList = list
        internalSeek = true
        try {
            if (sameItems(p, items)) {
                p.seekTo(index, 0L)
            } else {
                p.setMediaItems(items, index, 0L)
            }
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
        } finally {
            internalSeek = false
        }
        p.play()
    }

    private fun sameItems(p: Player, items: List<MediaItem>): Boolean {
        if (p.mediaItemCount != items.size) return false
        for (i in items.indices) if (p.getMediaItemAt(i).mediaId != items[i].mediaId) return false
        return true
    }

    fun resumeLast(context: Context) {
        val last = Library.lastVideo(context)
        if (last == null) {
            if (Library.all(context).isNotEmpty()) play(context, Library.LIST_ALL, 0)
            return
        }
        val list = Library.listOf(context, last.uri)
        val idx = Library.videos(context, list).indexOfFirst { it.uri == last.uri }.coerceAtLeast(0)
        play(context, list, idx)
    }

    fun togglePlay(context: Context) {
        val p = get(context)
        if (p.isPlaying) {
            p.pause()
            return
        }
        if (p.mediaItemCount == 0) {
            resumeLast(context)
            return
        }
        if (p.playbackState == Player.STATE_IDLE) p.prepare()
        p.play()
    }
}

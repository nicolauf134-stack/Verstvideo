package de.nico.versteckvideo

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Medien-App für Android Auto: zwei Reiter (Alle Videos / Favoriten) mit Vorschaubildern.
 * Über diesen Weg läuft der Ton, deshalb funktioniert sie auch während der Fahrt.
 * Lenkradtasten Vor/Zurück = nächstes/vorheriges Video, dazu Tasten für ±30 Sekunden.
 */
@OptIn(UnstableApi::class)
@Suppress("DEPRECATION")
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null

    private val cmdBack = SessionCommand(CMD_BACK, Bundle.EMPTY)
    private val cmdForward = SessionCommand(CMD_FORWARD, Bundle.EMPTY)

    override fun onCreate() {
        super.onCreate()
        val player = PlayerHolder.get(this)
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val buttons = ImmutableList.of(
            CommandButton.Builder()
                .setDisplayName("30 s zurück")
                .setIconResId(R.drawable.ic_replay_30)
                .setSessionCommand(cmdBack)
                .build(),
            CommandButton.Builder()
                .setDisplayName("30 s vor")
                .setIconResId(R.drawable.ic_forward_30)
                .setSessionCommand(cmdForward)
                .build()
        )
        session = MediaLibrarySession.Builder(this, player, Callback())
            .setSessionActivity(openApp)
            .setCustomLayout(buttons)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
        session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        PlayerHolder.savePosition()
        session?.player?.pause()
        session?.release()
        session = null
        super.onDestroy()
    }

    private fun folderItem(id: String, title: String): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(title)
            .setIsBrowsable(true)
            .setIsPlayable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_VIDEOS)
            .build()
        return MediaItem.Builder().setMediaId(id).setMediaMetadata(meta).build()
    }

    private inner class Callback : MediaLibrarySession.Callback {

        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo
        ): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                .buildUpon()
                .add(cmdBack)
                .add(cmdForward)
                .build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                .setAvailableSessionCommands(commands)
                .build()
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle
        ): ListenableFuture<SessionResult> {
            when (customCommand.customAction) {
                CMD_BACK -> session.player.seekBack()
                CMD_FORWARD -> session.player.seekForward()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folderItem(ROOT, "VersteckVideo"), params))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val ctx = this@PlaybackService
            val all: List<MediaItem> = when (parentId) {
                // Android Auto zeigt diese beiden Ordner als Reiter oben an
                ROOT -> listOf(
                    folderItem(Library.LIST_ALL, "Alle Videos"),
                    folderItem(Library.LIST_FAV, "Favoriten")
                )
                Library.LIST_ALL -> Library.mediaItems(ctx, Library.LIST_ALL)
                Library.LIST_FAV -> Library.mediaItems(ctx, Library.LIST_FAV)
                else -> emptyList()
            }
            // Große Ordner seitenweise liefern
            val items = if (pageSize in 1 until Int.MAX_VALUE && page >= 0) {
                val from = (page.toLong() * pageSize).coerceAtMost(all.size.toLong()).toInt()
                val to = (from + pageSize).coerceAtMost(all.size)
                all.subList(from, to)
            } else all
            return Futures.immediateFuture(LibraryResult.ofItemList(items, params))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val item = Library.find(this@PlaybackService, mediaId)
            return Futures.immediateFuture(
                if (item != null) LibraryResult.ofItem(item, null)
                else LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            val resolved = mediaItems.map {
                Library.find(this@PlaybackService, it.mediaId) ?: it
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val ctx = this@PlaybackService
            // Ein Video in Android Auto angetippt: passende Liste laden, ab der letzten Stelle
            if (mediaItems.size == 1) {
                val id = mediaItems[0].mediaId
                val list = Library.listOf(ctx, id)
                val all = Library.mediaItems(ctx, list)
                val idx = all.indexOfFirst { it.mediaId == id }
                if (idx >= 0) {
                    PlayerHolder.markList(list)
                    return Futures.immediateFuture(
                        MediaItemsWithStartPosition(all, idx, Library.position(ctx, id))
                    )
                }
            }
            val resolved = mediaItems.map { Library.find(ctx, it.mediaId) ?: it }
            return Futures.immediateFuture(
                MediaItemsWithStartPosition(resolved, startIndex, startPositionMs)
            )
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaItemsWithStartPosition> {
            val ctx = this@PlaybackService
            val last = Library.lastVideo(ctx)
            val list = if (last != null) Library.listOf(ctx, last.uri) else Library.LIST_ALL
            val all = Library.mediaItems(ctx, list)
            if (all.isEmpty()) {
                return Futures.immediateFuture(MediaItemsWithStartPosition(all, 0, 0L))
            }
            val idx = all.indexOfFirst { it.mediaId == last?.uri }.coerceAtLeast(0)
            PlayerHolder.markList(list)
            return Futures.immediateFuture(
                MediaItemsWithStartPosition(all, idx, Library.position(ctx, all[idx].mediaId))
            )
        }
    }

    companion object {
        const val ROOT = "root"
        const val CMD_BACK = "de.nico.versteckvideo.BACK30"
        const val CMD_FORWARD = "de.nico.versteckvideo.FWD30"
    }
}

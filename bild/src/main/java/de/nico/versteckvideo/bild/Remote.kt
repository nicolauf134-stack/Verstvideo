package de.nico.versteckvideo.bild

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.session.MediaBrowser
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture

/**
 * Verbindung zur Haupt-App "VersteckVideo". Deren Player spielt das Video,
 * diese Zusatz-App leiht sich nur das Bild und die Steuerung.
 */
object Remote {
    const val MAIN_PKG = "de.nico.versteckvideo"
    private const val MAIN_SERVICE = "de.nico.versteckvideo.PlaybackService"
    const val LIST_ALL = "all"
    const val LIST_FAV = "fav"

    var browser: MediaBrowser? = null
        private set
    private var future: ListenableFuture<MediaBrowser>? = null
    private val waiting = mutableListOf<(MediaBrowser?) -> Unit>()

    fun connect(context: Context, done: (MediaBrowser?) -> Unit) {
        browser?.let {
            if (it.isConnected) {
                done(it)
                return
            }
        }
        waiting.add(done)
        if (future != null) return
        val app = context.applicationContext
        val token = SessionToken(app, ComponentName(MAIN_PKG, MAIN_SERVICE))
        val f = MediaBrowser.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            val b = try {
                f.get()
            } catch (e: Exception) {
                null
            }
            browser = b
            if (b == null) future = null
            val callbacks = waiting.toList()
            waiting.clear()
            callbacks.forEach { it(b) }
        }, ContextCompat.getMainExecutor(app))
    }

    fun release() {
        future?.let { MediaBrowser.releaseFuture(it) }
        future = null
        browser = null
        waiting.clear()
    }
}

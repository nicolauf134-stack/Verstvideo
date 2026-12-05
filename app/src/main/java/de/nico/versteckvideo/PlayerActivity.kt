package de.nico.versteckvideo

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.car.app.connection.CarConnection
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2

/**
 * Vollbild-Player zum Durchwischen (hoch/runter = nächstes/vorheriges Video).
 * Jedes Video läuft in Dauerschleife. Herz = Favorit (Kopie in ".Favoriten").
 */
@OptIn(UnstableApi::class)
class PlayerActivity : ComponentActivity() {

    private lateinit var pager: ViewPager2
    private lateinit var list: String
    private var videos: List<Library.Video> = emptyList()
    private var attached: PlayerView? = null
    private var projecting = false
    private var syncing = false
    private val player by lazy { PlayerHolder.get(this) }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            // Automatisches Ende = Dauerschleife, Seite bleibt stehen
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) return
            // Wechsel per Lenkrad/Benachrichtigung: Seite mitziehen (ohne neu zu starten)
            val id = mediaItem?.mediaId ?: return
            val idx = videos.indexOfFirst { it.uri == id }
            if (idx >= 0 && idx != pager.currentItem) {
                syncing = true
                pager.setCurrentItem(idx, false)
                syncing = false
                pager.post { attachToCurrent() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_player)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        list = intent.getStringExtra(EXTRA_LIST) ?: Library.LIST_ALL
        videos = Library.videos(this, list)
        val start = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, maxOf(0, videos.size - 1))

        pager = findViewById(R.id.pager)
        pager.offscreenPageLimit = 1
        pager.adapter = PageAdapter()
        pager.setCurrentItem(start, false)
        pager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                findViewById<View>(R.id.hint).visibility = View.GONE
                if (!syncing) startAt(position)
            }
        })

        findViewById<ImageButton>(R.id.back).setOnClickListener { finish() }

        CarConnection(this).type.observe(this) { type ->
            projecting = type == CarConnection.CONNECTION_TYPE_PROJECTION
            attachToCurrent()
        }

        if (videos.isNotEmpty()) startAt(start)
        // Hinweis nach ein paar Sekunden ausblenden
        pager.postDelayed({ findViewById<View>(R.id.hint)?.visibility = View.GONE }, 3500)
    }

    override fun onStart() {
        super.onStart()
        player.addListener(playerListener)
        pager.post { attachToCurrent() }
    }

    override fun onStop() {
        player.removeListener(playerListener)
        attached?.player = null
        attached = null
        super.onStop()
    }

    private fun startAt(position: Int) {
        if (position !in videos.indices) return
        PlayerHolder.play(this, list, position)
        pager.post { attachToCurrent() }
    }

    /** Hängt den Player an die sichtbare Seite (flüssiger Wechsel ohne neuen Player). */
    private fun attachToCurrent() {
        val rv = pager.getChildAt(0) as? RecyclerView ?: return
        val holder = rv.findViewHolderForAdapterPosition(pager.currentItem) as? PageHolder ?: return
        if (projecting) {
            // Bild gehört dem Auto-Display
            attached?.player = null
            attached = null
            holder.autoNote.visibility = View.VISIBLE
            return
        }
        holder.autoNote.visibility = View.GONE
        if (attached === holder.playerView) return
        PlayerView.switchTargetView(player, attached, holder.playerView)
        attached = holder.playerView
    }

    private inner class PageAdapter : RecyclerView.Adapter<PageHolder>() {
        override fun getItemCount(): Int = videos.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): PageHolder =
            PageHolder(LayoutInflater.from(parent.context).inflate(R.layout.page_video, parent, false))

        override fun onBindViewHolder(h: PageHolder, position: Int) {
            val v = videos[position]
            h.path = v.path
            h.title.text = v.title
            h.counter.text = "${position + 1} / ${videos.size}" +
                if (list == Library.LIST_FAV) "  ·  Favoriten" else ""
            h.thumb.setImageBitmap(Thumbs.cached(v.path))
            val expected = v.path
            Thumbs.load(this@PlayerActivity, v.path) { if (h.path == expected) h.thumb.setImageBitmap(it) }
            updateFav(h, v)
            h.fav.setOnClickListener {
                FavActions.toggle(this@PlayerActivity, v) { updateFav(h, v) }
            }
            h.autoNote.visibility = if (projecting) View.VISIBLE else View.GONE
        }

        override fun onViewRecycled(holder: PageHolder) {
            if (attached === holder.playerView) {
                holder.playerView.player = null
                attached = null
            }
        }
    }

    private fun updateFav(h: PageHolder, v: Library.Video) {
        val fav = Library.isFavorite(this, v)
        h.fav.setImageResource(if (fav) R.drawable.ic_heart else R.drawable.ic_heart_outline)
        h.favLabel.text = if (fav) "Favorit ✓" else "Favorit"
    }

    private class PageHolder(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val playerView: PlayerView = v.findViewById<PlayerView>(R.id.playerView).apply {
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShowNextButton(false)
            setShowPreviousButton(false)
        }
        val title: TextView = v.findViewById(R.id.title)
        val counter: TextView = v.findViewById(R.id.counter)
        val fav: ImageButton = v.findViewById(R.id.fav)
        val favLabel: TextView = v.findViewById(R.id.favLabel)
        val autoNote: TextView = v.findViewById(R.id.autoNote)
        var path: String? = null
    }

    companion object {
        const val EXTRA_LIST = "list"
        const val EXTRA_INDEX = "index"
    }
}

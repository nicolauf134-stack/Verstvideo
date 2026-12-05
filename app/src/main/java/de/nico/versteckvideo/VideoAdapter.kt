package de.nico.versteckvideo

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView

/** Kacheln mit Vorschaubild, Länge, Fortschritt und Herz. */
class VideoAdapter(
    private val onOpen: (Int) -> Unit,
    private val onLongPress: (Int) -> Unit,
    private val onFavorite: (Int) -> Unit
) : RecyclerView.Adapter<VideoAdapter.Holder>() {

    var items: List<Library.Video> = emptyList()
        private set

    var spanCount = 2

    init {
        setHasStableIds(true)
    }

    fun submit(list: List<Library.Video>) {
        items = list
        notifyDataSetChanged()
    }

    override fun getItemId(position: Int): Long = items[position].uri.hashCode().toLong()

    override fun getItemCount(): Int = items.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
        val v = LayoutInflater.from(parent.context).inflate(R.layout.item_video, parent, false)
        // Vorschaubild im 16:9-Format
        val margin = (12 * parent.resources.displayMetrics.density).toInt()
        val colW = (parent.width - parent.paddingLeft - parent.paddingRight) / spanCount - margin
        if (colW > 0) v.findViewById<View>(R.id.thumbBox).layoutParams.height = colW * 9 / 16
        return Holder(v)
    }

    override fun onBindViewHolder(h: Holder, position: Int) {
        val video = items[position]
        val ctx = h.itemView.context
        h.title.text = video.title
        h.path = video.path

        // Vorschaubild: erst aus dem Speicher, sonst im Hintergrund laden
        val cached = Thumbs.cached(video.path)
        h.thumb.setImageBitmap(cached)
        if (cached == null) {
            val expected = video.path
            Thumbs.load(ctx, video.path) { bmp ->
                if (h.path == expected) {
                    h.thumb.setImageBitmap(bmp)
                    bindMeta(h, video)
                }
            }
        }
        bindMeta(h, video)

        h.fav.setImageResource(
            if (Library.isFavorite(ctx, video)) R.drawable.ic_heart else R.drawable.ic_heart_outline
        )
        h.itemView.setOnClickListener { h.bindingAdapterPosition.takeIf { it >= 0 }?.let(onOpen) }
        h.itemView.setOnLongClickListener {
            h.bindingAdapterPosition.takeIf { it >= 0 }?.let(onLongPress)
            true
        }
        h.fav.setOnClickListener { h.bindingAdapterPosition.takeIf { it >= 0 }?.let(onFavorite) }
    }

    private fun bindMeta(h: Holder, video: Library.Video) {
        val ctx = h.itemView.context
        val dur = Thumbs.duration(ctx, video.path)
        if (dur > 0) {
            h.duration.text = formatTime(dur)
            h.duration.visibility = View.VISIBLE
            val pos = Library.position(ctx, video.uri)
            if (pos > 0) {
                h.progress.progress = (pos * 1000 / dur).toInt().coerceIn(0, 1000)
                h.progress.visibility = View.VISIBLE
            } else {
                h.progress.visibility = View.GONE
            }
        } else {
            h.duration.visibility = View.GONE
            h.progress.visibility = View.GONE
        }
    }

    class Holder(v: View) : RecyclerView.ViewHolder(v) {
        val thumb: ImageView = v.findViewById(R.id.thumb)
        val fav: ImageButton = v.findViewById(R.id.fav)
        val duration: TextView = v.findViewById(R.id.duration)
        val progress: ProgressBar = v.findViewById(R.id.progress)
        val title: TextView = v.findViewById(R.id.title)
        var path: String? = null
    }

    companion object {
        fun formatTime(ms: Long): String {
            val s = ms / 1000
            val h = s / 3600
            val m = (s % 3600) / 60
            val sec = s % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%d:%02d".format(m, sec)
        }
    }
}

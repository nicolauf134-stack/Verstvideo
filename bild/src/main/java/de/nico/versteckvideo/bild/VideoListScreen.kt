package de.nico.versteckvideo.bild

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.media3.common.MediaItem
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** Videoliste der Haupt-App im Auto, mit Vorschaubildern und Umschalter Alle/Favoriten. */
class VideoListScreen(carContext: CarContext) : Screen(carContext) {

    private var list = Remote.LIST_ALL
    private var items: List<MediaItem>? = null // null = lädt noch
    private val icons = ConcurrentHashMap<String, Bitmap>()
    private val io = Executors.newSingleThreadExecutor()
    private var iconsRequested = false

    init {
        load()
    }

    private fun load() {
        items = null
        iconsRequested = false
        val b = Remote.browser
        if (b == null) {
            items = emptyList()
            return
        }
        val f = b.getChildren(list, 0, 1000, null)
        f.addListener({
            val result = try {
                f.get()
            } catch (e: Exception) {
                null
            }
            items = result?.value ?: emptyList()
            invalidate()
        }, ContextCompat.getMainExecutor(carContext))
    }

    /** Vorschaubilder klein laden (Übertragungsgrenze zum Auto beachten). */
    private fun loadIcons(window: List<MediaItem>) {
        val app = carContext.applicationContext
        io.execute {
            var changed = false
            for (m in window) {
                if (icons.containsKey(m.mediaId)) continue
                val uri = m.mediaMetadata.artworkUri ?: continue
                val bmp = try {
                    app.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply {
                            inSampleSize = 3
                            inPreferredConfig = Bitmap.Config.RGB_565
                        })
                    }
                } catch (e: Exception) {
                    null
                }
                if (bmp != null) {
                    icons[m.mediaId] = bmp
                    changed = true
                }
            }
            if (changed) ContextCompat.getMainExecutor(app).execute { invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val title = if (list == Remote.LIST_FAV) "Favoriten" else "Alle Videos"
        val toggle = Action.Builder()
            .setTitle(if (list == Remote.LIST_FAV) "Alle" else "♥ Favoriten")
            .setOnClickListener {
                list = if (list == Remote.LIST_FAV) Remote.LIST_ALL else Remote.LIST_FAV
                load()
                invalidate()
            }
            .build()
        @Suppress("DEPRECATION")
        val builder = ListTemplate.Builder()
            .setTitle(title)
            .setHeaderAction(Action.BACK)
            .setActionStrip(ActionStrip.Builder().addAction(toggle).build())

        val all = items ?: return builder.setLoading(true).build()

        val limit = try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) {
            6
        }
        // Ausschnitt rund um das gerade laufende Video
        val currentId = Remote.browser?.currentMediaItem?.mediaId
        val currentIdx = all.indexOfFirst { it.mediaId == currentId }.coerceAtLeast(0)
        val start = (currentIdx - 1).coerceAtMost(all.size - limit).coerceAtLeast(0)
        val window = all.drop(start).take(limit)
        if (!iconsRequested) {
            iconsRequested = true
            loadIcons(window)
        }

        val itemList = ItemList.Builder()
        for (m in window) {
            val row = Row.Builder()
                .setTitle(m.mediaMetadata.title?.toString() ?: "Video")
                .setOnClickListener {
                    Remote.browser?.let { p ->
                        p.setMediaItem(MediaItem.Builder().setMediaId(m.mediaId).build())
                        p.prepare()
                        p.play()
                    }
                    screenManager.pop()
                }
            icons[m.mediaId]?.let { bmp ->
                row.setImage(CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build(), Row.IMAGE_TYPE_LARGE)
            }
            itemList.addItem(row.build())
        }
        itemList.setNoItemsMessage(
            if (list == Remote.LIST_FAV) "Noch keine Favoriten. Markiere Videos am Handy mit dem Herz."
            else "Noch keine Videos. Wähle in der Haupt-App am Handy einen Ordner."
        )
        return builder.setSingleList(itemList.build()).build()
    }
}

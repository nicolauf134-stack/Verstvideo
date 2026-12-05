package de.nico.versteckvideo.car

import android.graphics.Bitmap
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
import androidx.core.graphics.drawable.IconCompat
import de.nico.versteckvideo.Library
import de.nico.versteckvideo.PlayerHolder
import de.nico.versteckvideo.Thumbs
import de.nico.versteckvideo.VideoAdapter

/** Videoliste auf dem Auto-Display, mit Vorschaubildern und Umschalter Alle/Favoriten. */
class VideoListScreen(carContext: CarContext) : Screen(carContext) {

    private var list = PlayerHolder.currentList

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val ctx = carContext
        val videos = Library.videos(ctx, list)
        val limit = try {
            ctx.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) {
            6
        }
        // Ausschnitt rund um das zuletzt gespielte Video
        val lastIdx = videos.indexOfFirst { it.uri == Library.last(ctx) }.coerceAtLeast(0)
        val start = (lastIdx - 1).coerceAtMost(videos.size - limit).coerceAtLeast(0)

        val items = ItemList.Builder()
        videos.drop(start).take(limit).forEachIndexed { offset, video ->
            val index = start + offset
            val row = Row.Builder()
                .setTitle(video.title)
                .setOnClickListener {
                    PlayerHolder.play(ctx, list, index)
                    screenManager.pop()
                }
            val dur = Thumbs.duration(ctx, video.path)
            if (dur > 0) row.addText(VideoAdapter.formatTime(dur))
            Thumbs.smallForCar(ctx, video.path)?.let { bmp: Bitmap ->
                row.setImage(
                    CarIcon.Builder(IconCompat.createWithBitmap(bmp)).build(),
                    Row.IMAGE_TYPE_LARGE
                )
            }
            items.addItem(row.build())
        }
        items.setNoItemsMessage(
            if (list == Library.LIST_FAV) "Noch keine Favoriten. Markiere Videos am Handy mit dem Herz."
            else "Noch keine Videos. Wähle in der App am Handy einen Ordner."
        )

        val toggle = Action.Builder()
            .setTitle(if (list == Library.LIST_FAV) "Alle" else "♥ Favoriten")
            .setOnClickListener {
                list = if (list == Library.LIST_FAV) Library.LIST_ALL else Library.LIST_FAV
                invalidate()
            }
            .build()

        return ListTemplate.Builder()
            .setTitle(if (list == Library.LIST_FAV) "Favoriten" else "Alle Videos")
            .setHeaderAction(Action.BACK)
            .setActionStrip(ActionStrip.Builder().addAction(toggle).build())
            .setSingleList(items.build())
            .build()
    }
}

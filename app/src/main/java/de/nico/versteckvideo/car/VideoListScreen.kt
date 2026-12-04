package de.nico.versteckvideo.car

import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import de.nico.versteckvideo.Library
import de.nico.versteckvideo.PlayerHolder

/** Videoliste auf dem Auto-Display. */
class VideoListScreen(carContext: CarContext) : Screen(carContext) {

    @Suppress("DEPRECATION")
    override fun onGetTemplate(): Template {
        val videos = Library.videos(carContext)
        val limit = try {
            carContext.getCarService(ConstraintManager::class.java)
                .getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) {
            6
        }
        val list = ItemList.Builder()
        // Bei vielen Videos: Ausschnitt rund um das zuletzt gespielte Video zeigen
        val start = (Library.lastIndex(carContext) - 1)
            .coerceAtMost(videos.size - limit).coerceAtLeast(0)
        videos.drop(start).take(limit).forEachIndexed { offset, video ->
            val index = start + offset
            list.addItem(
                Row.Builder()
                    .setTitle(video.title)
                    .setOnClickListener {
                        PlayerHolder.playIndex(carContext, index)
                        screenManager.pop()
                    }
                    .build()
            )
        }
        list.setNoItemsMessage("Noch keine Videos. Wähle in der App am Handy einen Ordner.")
        return ListTemplate.Builder()
            .setTitle("Videos")
            .setHeaderAction(Action.BACK)
            .setSingleList(list.build())
            .build()
    }
}

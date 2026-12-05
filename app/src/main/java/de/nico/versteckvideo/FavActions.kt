package de.nico.versteckvideo

import android.app.Activity
import android.app.AlertDialog
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import java.util.concurrent.Executors

/** Favorit setzen (= Kopie in ".Favoriten") oder entfernen (= nur die Kopie löschen). */
object FavActions {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun toggle(activity: Activity, v: Library.Video, done: () -> Unit) {
        val app = activity.applicationContext
        if (Library.isFavorite(app, v)) {
            AlertDialog.Builder(activity)
                .setTitle("Aus Favoriten entfernen?")
                .setMessage("Die Kopie im Favoriten-Ordner wird gelöscht. Das Original bleibt erhalten.")
                .setPositiveButton("Entfernen") { _, _ ->
                    io.execute {
                        val ok = Library.removeFavorite(app, v)
                        main.post {
                            Toast.makeText(
                                app, if (ok) "Aus Favoriten entfernt" else "Konnte nicht entfernt werden",
                                Toast.LENGTH_SHORT
                            ).show()
                            done()
                        }
                    }
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        } else {
            Toast.makeText(app, "♥ Wird als Favorit gespeichert …", Toast.LENGTH_SHORT).show()
            io.execute {
                val ok = Library.addFavorite(app, v)
                if (ok) {
                    // Vorschaubild für die Kopie gleich mit anlegen
                    Library.favorites(app).firstOrNull()?.let { Thumbs.ensure(app, it.path) }
                }
                main.post {
                    Toast.makeText(
                        app,
                        if (ok) "♥ Favorit gespeichert" else "Speichern fehlgeschlagen (Speicher voll?)",
                        Toast.LENGTH_SHORT
                    ).show()
                    done()
                }
            }
        }
    }
}

package de.nico.versteckvideo

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.FileNotFoundException

/**
 * Liefert Vorschaubilder an Android Auto (Liste + Player im Auto).
 * Nur Android Auto, Google-Dienste, die System-UI und die App selbst dürfen lesen.
 */
class ThumbProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: throw FileNotFoundException()
        val caller = callingPackage
        if (caller != null && caller != ctx.packageName && caller !in ALLOWED) {
            throw SecurityException("Kein Zugriff")
        }
        val key = uri.lastPathSegment ?: throw FileNotFoundException()
        if (!KEY.matches(key)) throw FileNotFoundException()
        val f = Thumbs.file(ctx, key)
        if (!f.exists()) {
            val v = (Library.all(ctx) + Library.favorites(ctx)).firstOrNull { Thumbs.key(it.path) == key }
            if (v != null) Thumbs.ensure(ctx, v.path)
        }
        if (!f.exists()) throw FileNotFoundException()
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        private val KEY = Regex("[0-9a-f]{32}")
        private val ALLOWED = setOf(
            "com.google.android.projection.gearhead", // Android Auto
            "de.nico.versteckvideo.bild", // Zusatz-App fürs Bild im Auto
            "com.google.android.gms",
            "com.google.android.apps.automotive.templates.host",
            "com.android.systemui"
        )
    }
}

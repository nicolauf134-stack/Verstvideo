package de.nico.versteckvideo

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Videoliste aus einem (auch versteckten) Ordner plus Favoriten.
 *
 * - Videos werden an der Endung erkannt oder, ohne Endung, am Dateiinhalt.
 * - Originale werden nie verändert. Favoriten sind KOPIEN im Unterordner ".Favoriten".
 * - Listen werden im Speicher gehalten, damit App und Android Auto flüssig bleiben.
 */
object Library {
    data class Video(val uri: String, val title: String) {
        val path: String get() = Uri.parse(uri).path ?: ""
    }

    const val LIST_ALL = "all"
    const val LIST_FAV = "fav"
    const val FAV_DIR_NAME = ".Favoriten"

    private val VIDEO_EXT = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "3gp", "3g2", "ts", "m2ts", "mts",
        "mpg", "mpeg", "flv", "ogv"
    )
    private val IMAGE_BRANDS = listOf("hei", "mif1", "msf1", "avif", "avis")
    private const val MAX_DEPTH = 8

    @Volatile private var cacheAll: List<Video>? = null
    @Volatile private var cacheFav: List<Video>? = null

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences("library", Context.MODE_PRIVATE)

    private fun favPrefs(c: Context) =
        c.applicationContext.getSharedPreferences("favorites", Context.MODE_PRIVATE)

    // ---------- Einstellungen ----------

    fun folder(c: Context): String? = prefs(c).getString("folder", null)

    fun setFolder(c: Context, path: String) {
        prefs(c).edit().putString("folder", path).apply()
        cacheFav = null
    }

    fun includeSubfolders(c: Context): Boolean = prefs(c).getBoolean("subfolders", true)

    fun setIncludeSubfolders(c: Context, value: Boolean) {
        prefs(c).edit().putBoolean("subfolders", value).apply()
    }

    fun favDir(c: Context): File? = folder(c)?.let { File(it, FAV_DIR_NAME) }

    // ---------- Listen ----------

    fun videos(c: Context, list: String = LIST_ALL): List<Video> =
        if (list == LIST_FAV) favorites(c) else all(c)

    fun all(c: Context): List<Video> {
        cacheAll?.let { return it }
        val arr = try {
            JSONArray(prefs(c).getString("videos", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<Video>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Video(o.optString("uri"), o.optString("title", "Video")))
        }
        cacheAll = out
        return out
    }

    /** Favoriten = Dateien im Ordner ".Favoriten", neueste zuerst. */
    fun favorites(c: Context): List<Video> {
        cacheFav?.let { return it }
        val dir = favDir(c)
        val files = (try {
            dir?.listFiles()
        } catch (e: Exception) {
            null
        } ?: emptyArray()).filter { it.isFile && it.name != ".nomedia" && it.length() > 0 }
            .sortedByDescending { it.lastModified() }
        val out = files.map { Video(Uri.fromFile(it).toString(), displayName(it.name)) }
        cacheFav = out
        return out
    }

    fun invalidate() {
        cacheAll = null
        cacheFav = null
    }

    private fun displayName(name: String): String =
        if (name.substringAfterLast('.', "").lowercase() in VIDEO_EXT) name.substringBeforeLast('.')
        else name

    private fun store(c: Context, list: List<Video>) {
        val arr = JSONArray()
        for (v in list) arr.put(JSONObject().put("uri", v.uri).put("title", v.title))
        prefs(c).edit().putString("videos", arr.toString()).apply()
        cacheAll = list
    }

    /** Liest den Ordner neu ein. Läuft im Hintergrund-Thread. */
    fun rescan(c: Context): List<Video> {
        cacheFav = null
        val path = folder(c) ?: return emptyList<Video>().also { store(c, it) }
        val root = File(path)
        val found = ArrayList<File>()
        scan(root, if (includeSubfolders(c)) MAX_DEPTH else 0, found)
        found.sortWith(compareBy({ it.parentFile?.absolutePath?.lowercase() ?: "" }, { it.name.lowercase() }))
        val list = found.map { f ->
            val relDir = (f.parentFile?.absolutePath ?: "")
                .removePrefix(root.absolutePath).trimStart('/')
            val name = displayName(f.name)
            Video(Uri.fromFile(f).toString(), if (relDir.isEmpty()) name else "$relDir/$name")
        }
        store(c, list)
        return list
    }

    private fun scan(dir: File, depth: Int, out: MutableList<File>) {
        val children = try {
            dir.listFiles()
        } catch (e: Exception) {
            null
        } ?: return
        for (f in children) {
            if (f.isDirectory) {
                // Favoriten-Kopien nicht doppelt aufnehmen
                if (f.name != FAV_DIR_NAME && depth > 0) scan(f, depth - 1, out)
            } else if (isVideo(f)) {
                out.add(f)
            }
        }
    }

    private fun isVideo(f: File): Boolean {
        val ext = f.name.substringAfterLast('.', "").lowercase()
        if (ext in VIDEO_EXT) return true
        if (f.length() < 64 * 1024) return false
        // Bekannte Nicht-Video-Endungen gar nicht erst öffnen
        if (ext.isNotEmpty() && ext.length <= 4 && ext !in setOf("bin", "dat", "tmp", "file")) return false
        return sniff(f)
    }

    /** Erkennt Videos am Dateianfang (für Dateien ohne oder mit falscher Endung). */
    private fun sniff(f: File): Boolean {
        val b = ByteArray(16)
        val n = try {
            FileInputStream(f).use { it.read(b) }
        } catch (e: Exception) {
            -1
        }
        if (n < 12) return false
        val box = String(b, 4, 4, Charsets.ISO_8859_1)
        if (box == "ftyp") {
            val brand = String(b, 8, 4, Charsets.ISO_8859_1).lowercase()
            return IMAGE_BRANDS.none { brand.startsWith(it) }
        }
        if (box == "moov" || box == "mdat" || box == "wide" || box == "free") return true
        if (b[0] == 0x1A.toByte() && b[1] == 0x45.toByte() && b[2] == 0xDF.toByte() && b[3] == 0xA3.toByte()) return true
        val head = String(b, 0, 4, Charsets.ISO_8859_1)
        if (head == "RIFF" && String(b, 8, 4, Charsets.ISO_8859_1) == "AVI ") return true
        if (head.startsWith("FLV")) return true
        if (head == "OggS") return true
        if (b[0] == 0.toByte() && b[1] == 0.toByte() && b[2] == 1.toByte() && b[3] == 0xBA.toByte()) return true
        if (b[0] == 0x47.toByte()) {
            return try {
                FileInputStream(f).use { s ->
                    val buf = ByteArray(189)
                    s.read(buf) == 189 && buf[188] == 0x47.toByte()
                }
            } catch (e: Exception) {
                false
            }
        }
        return false
    }

    // ---------- Favoriten ----------

    fun isInFavDir(c: Context, v: Video): Boolean {
        val dir = favDir(c) ?: return false
        return v.path.startsWith(dir.absolutePath + "/")
    }

    fun isFavorite(c: Context, v: Video): Boolean {
        if (isInFavDir(c, v)) return true
        val copy = favPrefs(c).getString(v.uri, null) ?: return false
        return File(copy).exists()
    }

    /** Kopiert das Video in den Favoriten-Ordner. Blockiert, im Hintergrund aufrufen. */
    fun addFavorite(c: Context, v: Video): Boolean {
        if (isFavorite(c, v)) return true
        val dir = favDir(c) ?: return false
        if (!dir.exists() && !dir.mkdirs()) return false
        // Galerie soll den Ordner nicht anzeigen
        try {
            File(dir, ".nomedia").createNewFile()
        } catch (e: Exception) {
        }
        val src = File(v.path)
        if (!src.isFile) return false
        var target = File(dir, src.name)
        var n = 2
        while (target.exists()) {
            val base = src.name.substringBeforeLast('.', src.name)
            val ext = src.name.substringAfterLast('.', "")
            target = File(dir, if (ext.isEmpty()) "${base}_$n" else "${base}_$n.$ext")
            n++
        }
        val tmp = File(dir, ".${target.name}.part")
        return try {
            FileInputStream(src).channel.use { input ->
                FileOutputStream(tmp).channel.use { output ->
                    var pos = 0L
                    val size = input.size()
                    while (pos < size) pos += input.transferTo(pos, size - pos, output)
                }
            }
            if (!tmp.renameTo(target)) {
                tmp.delete()
                return false
            }
            favPrefs(c).edit().putString(v.uri, target.absolutePath).apply()
            // Abspielstelle mitnehmen
            Library.savePosition(c, Uri.fromFile(target).toString(), position(c, v.uri))
            cacheFav = null
            true
        } catch (e: Exception) {
            tmp.delete()
            false
        }
    }

    /** Löscht nur die KOPIE im Favoriten-Ordner, nie das Original. */
    fun removeFavorite(c: Context, v: Video): Boolean {
        val dir = favDir(c) ?: return false
        val copyPath = if (isInFavDir(c, v)) v.path else favPrefs(c).getString(v.uri, null) ?: return false
        val copy = File(copyPath)
        val safe = try {
            copy.canonicalPath.startsWith(dir.canonicalPath + File.separator)
        } catch (e: Exception) {
            false
        }
        if (!safe) return false
        val ok = !copy.exists() || copy.delete()
        if (ok) {
            val fp = favPrefs(c)
            val edit = fp.edit()
            for ((k, value) in fp.all) if (value == copyPath) edit.remove(k)
            edit.apply()
            cacheFav = null
        }
        return ok
    }

    // ---------- Abspielstellen ----------

    fun position(c: Context, id: String): Long = prefs(c).getLong("pos_$id", 0L)

    fun savePosition(c: Context, id: String, pos: Long) {
        prefs(c).edit().putLong("pos_$id", pos).apply()
    }

    fun last(c: Context): String? = prefs(c).getString("last", null)

    fun setLast(c: Context, id: String) {
        prefs(c).edit().putString("last", id).apply()
    }

    /** Liste, in der ein Video steckt (Favoriten-Kopien gehören zur Favoritenliste). */
    fun listOf(c: Context, id: String): String =
        if (favorites(c).any { it.uri == id }) LIST_FAV else LIST_ALL

    fun lastVideo(c: Context): Video? {
        val last = last(c) ?: return null
        return all(c).firstOrNull { it.uri == last } ?: favorites(c).firstOrNull { it.uri == last }
    }

    // ---------- Media3 ----------

    fun toMediaItem(c: Context, v: Video): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(v.title)
            .setDisplayTitle(v.title)
            .setArtworkUri(Thumbs.uri(c, v.path))
            .setIsBrowsable(false)
            .setIsPlayable(true)
            .setMediaType(MediaMetadata.MEDIA_TYPE_VIDEO)
            .build()
        return MediaItem.Builder()
            .setMediaId(v.uri)
            .setUri(Uri.parse(v.uri))
            .setMediaMetadata(meta)
            .build()
    }

    fun mediaItems(c: Context, list: String = LIST_ALL): List<MediaItem> =
        videos(c, list).map { toMediaItem(c, it) }

    fun find(c: Context, id: String): MediaItem? =
        (all(c).firstOrNull { it.uri == id } ?: favorites(c).firstOrNull { it.uri == id })
            ?.let { toMediaItem(c, it) }
}

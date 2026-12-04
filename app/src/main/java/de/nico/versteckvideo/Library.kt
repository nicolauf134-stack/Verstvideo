package de.nico.versteckvideo

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream

/**
 * Videoliste aus einem (auch versteckten) Ordner.
 * Erkennt Videos an der Endung oder, bei Dateien ohne Endung, am Dateiinhalt.
 * Die Dateien werden nur gelesen, nie verändert.
 */
object Library {
    data class Video(val uri: String, val title: String)

    private val VIDEO_EXT = setOf(
        "mp4", "m4v", "mkv", "webm", "avi", "mov", "3gp", "3g2", "ts", "m2ts", "mts",
        "mpg", "mpeg", "flv", "ogv"
    )
    private val IMAGE_BRANDS = listOf("hei", "mif1", "msf1", "avif", "avis")
    private const val MAX_DEPTH = 8

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences("library", Context.MODE_PRIVATE)

    fun folder(c: Context): String? = prefs(c).getString("folder", null)

    fun setFolder(c: Context, path: String) {
        prefs(c).edit().putString("folder", path).apply()
    }

    fun includeSubfolders(c: Context): Boolean = prefs(c).getBoolean("subfolders", true)

    fun setIncludeSubfolders(c: Context, value: Boolean) {
        prefs(c).edit().putBoolean("subfolders", value).apply()
    }

    /** Zuletzt gescannte Liste (schnell, ohne erneut den Ordner zu lesen). */
    fun videos(c: Context): List<Video> {
        val arr = try {
            JSONArray(prefs(c).getString("videos", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<Video>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(Video(o.optString("uri"), o.optString("title", "Video")))
        }
        return out
    }

    private fun store(c: Context, list: List<Video>) {
        val arr = JSONArray()
        for (v in list) arr.put(JSONObject().put("uri", v.uri).put("title", v.title))
        prefs(c).edit().putString("videos", arr.toString()).apply()
    }

    /** Liest den Ordner neu ein. Läuft im Hintergrund-Thread. */
    fun rescan(c: Context): List<Video> {
        val path = folder(c) ?: return emptyList<Video>().also { store(c, it) }
        val root = File(path)
        val found = ArrayList<File>()
        scan(root, if (includeSubfolders(c)) MAX_DEPTH else 0, found)
        found.sortWith(compareBy({ it.parentFile?.absolutePath?.lowercase() ?: "" }, { it.name.lowercase() }))
        val list = found.map { f ->
            val name = if (f.name.substringAfterLast('.', "").lowercase() in VIDEO_EXT)
                f.name.substringBeforeLast('.') else f.name
            val relDir = (f.parentFile?.absolutePath ?: "")
                .removePrefix(root.absolutePath).trimStart('/')
            val title = if (relDir.isEmpty()) name else "$relDir/$name"
            Video(Uri.fromFile(f).toString(), title)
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
                if (depth > 0) scan(f, depth - 1, out)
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
        // Matroska / WebM
        if (b[0] == 0x1A.toByte() && b[1] == 0x45.toByte() && b[2] == 0xDF.toByte() && b[3] == 0xA3.toByte()) return true
        val head = String(b, 0, 4, Charsets.ISO_8859_1)
        if (head == "RIFF" && String(b, 8, 4, Charsets.ISO_8859_1) == "AVI ") return true
        if (head.startsWith("FLV")) return true
        if (head == "OggS") return true
        // MPEG-PS
        if (b[0] == 0.toByte() && b[1] == 0.toByte() && b[2] == 1.toByte() && b[3] == 0xBA.toByte()) return true
        // MPEG-TS: Sync-Byte alle 188 Bytes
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

    fun position(c: Context, id: String): Long = prefs(c).getLong("pos_$id", 0L)

    fun savePosition(c: Context, id: String, pos: Long) {
        prefs(c).edit().putLong("pos_$id", pos).apply()
    }

    fun last(c: Context): String? = prefs(c).getString("last", null)

    fun setLast(c: Context, id: String) {
        prefs(c).edit().putString("last", id).apply()
    }

    fun lastIndex(c: Context): Int {
        val last = last(c) ?: return 0
        return videos(c).indexOfFirst { it.uri == last }.coerceAtLeast(0)
    }

    fun toMediaItem(v: Video): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(v.title)
            .setDisplayTitle(v.title)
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

    fun mediaItems(c: Context): List<MediaItem> = videos(c).map { toMediaItem(it) }

    fun find(c: Context, id: String): MediaItem? =
        videos(c).firstOrNull { it.uri == id }?.let { toMediaItem(it) }
}

package de.nico.versteckvideo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Video-Vorschaubilder: einmal erzeugt, dann auf der Platte und im Speicher zwischengespeichert.
 * Läuft im Hintergrund, damit die Liste flüssig scrollt.
 */
object Thumbs {
    private const val WIDTH = 360

    private val mem = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8 / 1024).toInt()
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }
    private val pool = Executors.newFixedThreadPool(2)
    private val prefetcher = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val locks = ConcurrentHashMap<String, Any>()
    private val failed: MutableSet<String> = ConcurrentHashMap.newKeySet()

    fun key(path: String): String {
        val f = File(path)
        val raw = path + ":" + f.lastModified() + ":" + f.length()
        val md = MessageDigest.getInstance("MD5").digest(raw.toByteArray())
        return md.joinToString("") { "%02x".format(it) }
    }

    private fun dir(c: Context): File = File(c.applicationContext.cacheDir, "thumbs").apply { mkdirs() }

    fun file(c: Context, key: String): File = File(dir(c), "$key.jpg")

    /** content://-Adresse, über die Android Auto das Vorschaubild laden kann. */
    fun uri(c: Context, path: String): Uri =
        Uri.parse("content://${c.packageName}.thumbs/${key(path)}")

    private fun meta(c: Context) =
        c.applicationContext.getSharedPreferences("thumbmeta", Context.MODE_PRIVATE)

    /** Videolänge in ms (0 = noch unbekannt). */
    fun duration(c: Context, path: String): Long = meta(c).getLong(key(path), 0L)

    fun cached(path: String): Bitmap? = mem.get(key(path))

    /** Erzeugt das Vorschaubild, falls nötig. Blockiert – nur im Hintergrund aufrufen. */
    fun ensure(c: Context, path: String): File? {
        val k = key(path)
        val lock = locks.computeIfAbsent(k) { Any() }
        synchronized(lock) {
            return ensureLocked(c, path, k)
        }
    }

    private fun ensureLocked(c: Context, path: String, k: String): File? {
        val f = file(c, k)
        if (f.exists() && f.length() > 0) return f
        if (k in failed) return null // nicht lesbare Datei nicht immer wieder versuchen
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(path)
            val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            meta(c).edit().putLong(k, dur).apply()
            val atUs = if (dur > 0) minOf(dur * 100L, 15_000_000L) else 1_000_000L // 10 % oder max. 15 s
            val frame = r.getFrameAtTime(atUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: r.frameAtTime
            if (frame == null) {
                failed.add(k)
                return null
            }
            val scaled = if (frame.width > WIDTH) {
                val h = (frame.height * WIDTH / frame.width.toFloat()).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(frame, WIDTH, h, true).also { if (it !== frame) frame.recycle() }
            } else frame
            val tmp = File(f.path + ".tmp")
            FileOutputStream(tmp).use { scaled.compress(Bitmap.CompressFormat.JPEG, 82, it) }
            tmp.renameTo(f)
            mem.put(k, scaled)
            return f
        } catch (e: Throwable) {
            failed.add(k)
            return null
        } finally {
            try {
                r.release()
            } catch (e: Exception) {
            }
        }
    }

    /** Lädt das Vorschaubild asynchron und ruft [done] im UI-Thread auf. */
    fun load(c: Context, path: String, done: (Bitmap?) -> Unit) {
        val k = key(path)
        mem.get(k)?.let {
            done(it)
            return
        }
        val app = c.applicationContext
        pool.execute {
            var bmp = mem.get(k)
            if (bmp == null) {
                val f = ensure(app, path)
                bmp = mem.get(k) ?: f?.let { BitmapFactory.decodeFile(it.path) }?.also { mem.put(k, it) }
            }
            main.post { done(bmp) }
        }
    }

    /** Kleines Bild für Android-Auto-Listen (nur wenn schon erzeugt; klein wegen Übertragungsgrenze). */
    fun smallForCar(c: Context, path: String): Bitmap? {
        val f = file(c, key(path))
        if (!f.exists()) return null
        return try {
            val opts = BitmapFactory.Options().apply {
                inSampleSize = 3
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(f.path, opts)
        } catch (e: Throwable) {
            null
        }
    }

    /** Erzeugt alle Vorschaubilder nacheinander im Hintergrund (für Android Auto). */
    fun prefetch(c: Context, paths: List<String>, progress: (() -> Unit)? = null) {
        val app = c.applicationContext
        prefetcher.execute {
            var count = 0
            for (p in paths) {
                if (ensure(app, p) != null) count++
                if (count > 0 && count % 8 == 0 && progress != null) main.post(progress)
            }
            if (progress != null) main.post(progress)
        }
    }
}

package de.nico.versteckvideo

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.View
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.util.concurrent.ListenableFuture
import java.io.File

class MainActivity : ComponentActivity() {

    private lateinit var grid: RecyclerView
    private lateinit var empty: TextView
    private lateinit var folderText: TextView
    private lateinit var status: TextView
    private lateinit var subfolders: CheckBox
    private lateinit var tabAll: TextView
    private lateinit var tabFav: TextView
    private lateinit var autoBanner: TextView
    private lateinit var continueCard: View
    private lateinit var bildBanner: TextView
    private lateinit var adapter: VideoAdapter

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var currentTab = Library.LIST_ALL
    private var scanning = false
    private var openBrowserWhenAllowed = false

    private val askPermissions =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            MotionState.retryGps(this)
        }

    private val askStorage =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            if (hasFileAccess() && openBrowserWhenAllowed) {
                openBrowserWhenAllowed = false
                openBrowser()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        grid = findViewById(R.id.grid)
        empty = findViewById(R.id.empty)
        folderText = findViewById(R.id.folderText)
        status = findViewById(R.id.status)
        subfolders = findViewById(R.id.subfolders)
        tabAll = findViewById(R.id.tabAll)
        tabFav = findViewById(R.id.tabFav)
        autoBanner = findViewById(R.id.autoBanner)
        continueCard = findViewById(R.id.continueCard)
        bildBanner = findViewById(R.id.bildBanner)
        bildBanner.setOnClickListener { installBild() }

        // Raster: 2 Spalten am Handy, mehr bei breiten Bildschirmen
        val widthDp = resources.displayMetrics.widthPixels / resources.displayMetrics.density
        val span = maxOf(2, (widthDp / 180).toInt())
        adapter = VideoAdapter(
            onOpen = { pos -> openPlayer(currentTab, pos) },
            onLongPress = { pos ->
                adapter.items.getOrNull(pos)?.let { v -> FavActions.toggle(this, v) { refresh() } }
            },
            onFavorite = { pos ->
                adapter.items.getOrNull(pos)?.let { v -> FavActions.toggle(this, v) { refresh() } }
            }
        )
        adapter.spanCount = span
        grid.layoutManager = GridLayoutManager(this, span)
        grid.setHasFixedSize(true)
        grid.setItemViewCacheSize(24)
        grid.adapter = adapter

        findViewById<ImageButton>(R.id.pickButton).setOnClickListener {
            if (hasFileAccess()) openBrowser() else requestFileAccess()
        }
        findViewById<ImageButton>(R.id.rescanButton).setOnClickListener { startRescan() }

        tabAll.setOnClickListener { selectTab(Library.LIST_ALL) }
        tabFav.setOnClickListener { selectTab(Library.LIST_FAV) }

        subfolders.isChecked = Library.includeSubfolders(this)
        subfolders.setOnCheckedChangeListener { _, checked ->
            Library.setIncludeSubfolders(this, checked)
            startRescan()
        }

        continueCard.setOnClickListener {
            val last = Library.lastVideo(this) ?: return@setOnClickListener
            val list = Library.listOf(this, last.uri)
            val idx = Library.videos(this, list).indexOfFirst { it.uri == last.uri }
            if (idx >= 0) openPlayer(list, idx)
        }

        CarConnection(this).type.observe(this) { type ->
            autoBanner.visibility =
                if (type == CarConnection.CONNECTION_TYPE_PROJECTION) View.VISIBLE else View.GONE
        }

        requestOtherPermissions()
        refresh()
        // Vorschaubilder im Hintergrund vorbereiten (auch für Android Auto)
        if (hasFileAccess()) prefetchThumbs()
    }

    override fun onStart() {
        super.onStart()
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
    }

    override fun onResume() {
        super.onResume()
        if (openBrowserWhenAllowed && hasFileAccess()) {
            openBrowserWhenAllowed = false
            openBrowser()
        }
        refresh()
    }

    override fun onStop() {
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    // ---------- Anzeige ----------

    private fun selectTab(tab: String) {
        if (currentTab == tab) return
        currentTab = tab
        refresh()
        grid.scrollToPosition(0)
    }

    private fun refresh() {
        val all = Library.all(this)
        val favs = Library.favorites(this)
        tabAll.text = "Alle  ${all.size}"
        tabFav.text = "♥ Favoriten  ${favs.size}"
        tabAll.setBackgroundResource(if (currentTab == Library.LIST_ALL) R.drawable.chip_selected else R.drawable.chip_normal)
        tabFav.setBackgroundResource(if (currentTab == Library.LIST_FAV) R.drawable.chip_selected else R.drawable.chip_normal)

        val folder = Library.folder(this)
        folderText.text = if (folder == null) "Noch kein Ordner gewählt"
        else "📂 " + folder.removePrefix(storageRoot().absolutePath).ifEmpty { "/" }

        val list = if (currentTab == Library.LIST_FAV) favs else all
        adapter.submit(list)
        empty.visibility = if (list.isEmpty()) View.VISIBLE else View.GONE
        empty.text = when {
            folder == null -> "Tippe oben rechts auf den Ordner, um deinen (versteckten) Video-Ordner auszuwählen."
            currentTab == Library.LIST_FAV -> "Noch keine Favoriten.\n\nÖffne ein Video und tippe auf das Herz – es wird dann in den Ordner „.Favoriten“ kopiert."
            else -> "Keine Videos gefunden.\n\nTippe auf ↻ zum Neu-Einlesen. Von einer Tresor-App verschlüsselte Dateien kann keine App abspielen."
        }
        updateContinueCard()
        bildBanner.visibility = if (isBildInstalled()) View.GONE else View.VISIBLE
    }

    // ---------- Zusatz-App "VersteckVideo Bild" ----------

    private fun isBildInstalled(): Boolean = try {
        @Suppress("DEPRECATION")
        packageManager.getPackageInfo(BILD_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Packt die mitgelieferte Zusatz-App aus und öffnet den Installations-Dialog. */
    private fun installBild() {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(
                this, "Bitte „Apps installieren“ für VersteckVideo erlauben und danach nochmal tippen.",
                Toast.LENGTH_LONG
            ).show()
            startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
            )
            return
        }
        val app = applicationContext
        Thread {
            val dir = File(cacheDir, "apk").apply { mkdirs() }
            val out = File(dir, "bild.apk")
            val ok = try {
                assets.open("bild.apk").use { input -> out.outputStream().use { input.copyTo(it) } }
                true
            } catch (e: Exception) {
                false
            }
            runOnUiThread {
                if (!ok) {
                    Toast.makeText(app, "Zusatz-App ist in diesem Build nicht enthalten.", Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val uri = FileProvider.getUriForFile(this, "$packageName.files", out)
                startActivity(
                    Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }.start()
    }

    private fun updateContinueCard() {
        val last = Library.lastVideo(this)
        if (last == null) {
            continueCard.visibility = View.GONE
            return
        }
        continueCard.visibility = View.VISIBLE
        findViewById<TextView>(R.id.continueTitle).text = last.title
        val thumb = findViewById<ImageView>(R.id.continueThumb)
        Thumbs.load(this, last.path) { thumb.setImageBitmap(it) }
    }

    private fun openPlayer(list: String, index: Int) {
        startActivity(
            Intent(this, PlayerActivity::class.java)
                .putExtra(PlayerActivity.EXTRA_LIST, list)
                .putExtra(PlayerActivity.EXTRA_INDEX, index)
        )
    }

    // ---------- Dateizugriff ----------

    private fun hasFileAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(this, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    private fun requestFileAccess() {
        openBrowserWhenAllowed = true
        if (Build.VERSION.SDK_INT >= 30) {
            AlertDialog.Builder(this)
                .setTitle("Zugriff auf Dateien")
                .setMessage(
                    "Damit die App versteckte Ordner und Dateien ohne Endung lesen und Favoriten " +
                        "speichern kann, braucht sie „Zugriff auf alle Dateien“. Originale werden " +
                        "nie verändert oder gelöscht."
                )
                .setPositiveButton("Erlauben") { _, _ ->
                    try {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:$packageName")
                            )
                        )
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }
                .setNegativeButton("Abbrechen") { _, _ -> openBrowserWhenAllowed = false }
                .show()
        } else {
            askStorage.launch(
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
            )
        }
    }

    // ---------- Ordner-Auswahl (zeigt auch versteckte Ordner) ----------

    private fun storageRoot(): File = Environment.getExternalStorageDirectory()

    private fun openBrowser() {
        val saved = Library.folder(this)?.let { File(it) }
        showBrowser(if (saved != null && saved.isDirectory) saved else storageRoot())
    }

    private fun showBrowser(dir: File) {
        val root = storageRoot().absolutePath
        val subs = (try {
            dir.listFiles()
        } catch (e: Exception) {
            null
        } ?: emptyArray()).filter { it.isDirectory && it.name != Library.FAV_DIR_NAME }
            .sortedBy { it.name.lowercase() }

        val labels = ArrayList<String>()
        val targets = ArrayList<File>()
        val parent = dir.parentFile
        if (parent != null && dir.absolutePath != root) {
            labels.add("⬆  Zurück")
            targets.add(parent)
        }
        for (s in subs) {
            labels.add((if (s.name.startsWith(".")) "🔒  " else "📁  ") + s.name)
            targets.add(s)
        }

        AlertDialog.Builder(this)
            .setTitle(dir.absolutePath.removePrefix(root).ifEmpty { "/" })
            .setItems(labels.toTypedArray()) { _, which -> showBrowser(targets[which]) }
            .setPositiveButton("Diesen Ordner nehmen") { _, _ ->
                Library.setFolder(this, dir.absolutePath)
                startRescan()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun startRescan() {
        if (scanning) return
        if (Library.folder(this) == null) {
            status.text = "Bitte zuerst einen Ordner wählen."
            return
        }
        if (!hasFileAccess()) {
            requestFileAccess()
            return
        }
        scanning = true
        status.text = "Lese Ordner ein …"
        val app = applicationContext
        Thread {
            val list = Library.rescan(app)
            Library.favorites(app)
            runOnUiThread {
                scanning = false
                status.text = if (list.isEmpty()) "" else "${list.size} Videos · Vorschaubilder werden erstellt …"
                refresh()
                prefetchThumbs()
            }
        }.start()
    }

    private fun prefetchThumbs() {
        val paths = (Library.all(this) + Library.favorites(this)).map { it.path }
        if (paths.isEmpty()) return
        Thumbs.prefetch(this, paths) {
            if (!isDestroyed) {
                status.text = ""
                adapter.notifyItemRangeChanged(0, adapter.itemCount)
            }
        }
    }

    private fun requestOtherPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            CAR_SPEED
        )
        if (Build.VERSION.SDK_INT >= 33) wanted.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = wanted.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) askPermissions.launch(missing.toTypedArray())
    }

    companion object {
        const val CAR_SPEED = "com.google.android.gms.permission.CAR_SPEED"
        const val BILD_PACKAGE = "de.nico.versteckvideo.bild"
    }
}

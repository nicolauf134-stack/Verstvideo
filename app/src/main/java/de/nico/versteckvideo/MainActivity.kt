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
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.ListView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.car.app.connection.CarConnection
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.media3.ui.PlayerView
import com.google.common.util.concurrent.ListenableFuture
import java.io.File

@OptIn(UnstableApi::class)
class MainActivity : ComponentActivity() {

    private lateinit var playerView: PlayerView
    private lateinit var overlay: TextView
    private lateinit var listView: ListView
    private lateinit var folderText: TextView
    private lateinit var status: TextView
    private lateinit var subfolders: CheckBox
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var projecting = false
    private var started = false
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
        playerView = findViewById(R.id.playerView)
        overlay = findViewById(R.id.overlay)
        listView = findViewById(R.id.list)
        folderText = findViewById(R.id.folderText)
        status = findViewById(R.id.status)
        subfolders = findViewById(R.id.subfolders)

        findViewById<Button>(R.id.pickButton).setOnClickListener {
            if (hasFileAccess()) openBrowser() else requestFileAccess()
        }
        findViewById<Button>(R.id.rescanButton).setOnClickListener { startRescan() }

        subfolders.isChecked = Library.includeSubfolders(this)
        subfolders.setOnCheckedChangeListener { _, checked ->
            Library.setIncludeSubfolders(this, checked)
            startRescan()
        }

        listView.setOnItemClickListener { _, _, position, _ ->
            PlayerHolder.playIndex(this, position)
        }
        listView.setOnItemLongClickListener { _, _, position, _ ->
            val video = Library.videos(this).getOrNull(position)
            if (video != null) {
                AlertDialog.Builder(this)
                    .setTitle(video.title)
                    .setMessage("Von vorne abspielen?")
                    .setPositiveButton("Von vorne") { _, _ ->
                        Library.savePosition(this, video.uri, 0L)
                        PlayerHolder.playIndex(this, position)
                    }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
            true
        }

        // Ist Android Auto verbunden, gehört das Bild dem Auto-Display (nur im Stand).
        CarConnection(this).type.observe(this) { type ->
            projecting = type == CarConnection.CONNECTION_TYPE_PROJECTION
            updatePlayerView()
        }

        requestOtherPermissions()
        refreshList()
    }

    override fun onStart() {
        super.onStart()
        started = true
        val token = SessionToken(this, ComponentName(this, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(this, token).buildAsync()
        updatePlayerView()
    }

    override fun onResume() {
        super.onResume()
        // Zurück aus den Einstellungen "Zugriff auf alle Dateien"
        if (openBrowserWhenAllowed && hasFileAccess()) {
            openBrowserWhenAllowed = false
            openBrowser()
        }
        refreshList()
    }

    override fun onStop() {
        started = false
        playerView.player = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        super.onStop()
    }

    private fun updatePlayerView() {
        if (!started) return
        if (projecting) {
            playerView.player = null
            overlay.visibility = View.VISIBLE
        } else {
            playerView.player = PlayerHolder.get(this)
            overlay.visibility = View.GONE
        }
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
                    "Damit die App auch versteckte Ordner und Dateien ohne Endung lesen kann, " +
                        "braucht sie „Zugriff auf alle Dateien“. Sie liest die Videos nur, " +
                        "sie verändert oder löscht nichts."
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
            askStorage.launch(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE))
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
        } ?: emptyArray()).filter { it.isDirectory }.sortedBy { it.name.lowercase() }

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
            runOnUiThread {
                scanning = false
                refreshList()
                status.text = if (list.isEmpty()) {
                    "Keine Videos gefunden. Falls die Dateien von einer Tresor-App verschlüsselt sind, kann keine App sie abspielen."
                } else {
                    "${list.size} Videos gefunden · Tippen = abspielen · Lange drücken = von vorne"
                }
            }
        }.start()
    }

    private fun refreshList() {
        val folder = Library.folder(this)
        folderText.text = if (folder == null) "Noch kein Ordner gewählt"
        else "Ordner: " + folder.removePrefix(storageRoot().absolutePath).ifEmpty { "/" }
        val titles = Library.videos(this).map { it.title }
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, titles)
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
    }
}

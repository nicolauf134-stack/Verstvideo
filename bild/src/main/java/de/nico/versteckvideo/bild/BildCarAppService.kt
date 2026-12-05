package de.nico.versteckvideo.bild

import android.content.Intent
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.validation.HostValidator

/** Einstieg für "VersteckVideo Bild" in Android Auto. */
class BildCarAppService : CarAppService() {
    // Selbst installierte App (nicht aus dem Play Store), deshalb jeden Host zulassen.
    override fun createHostValidator(): HostValidator = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    @Suppress("DEPRECATION")
    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = VideoScreen(carContext)
    }
}

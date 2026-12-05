import java.util.Base64

plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
}

// Fester Signier-Schlüssel für beide Apps: so lassen sich neue Versionen
// einfach über die alte installieren (statt jedes Mal deinstallieren).
val signingFile: File = layout.buildDirectory.file("signing.p12").get().asFile
if (!signingFile.exists()) {
    signingFile.parentFile.mkdirs()
    signingFile.writeBytes(Base64.getMimeDecoder().decode(file("signing.p12.b64").readText()))
}
extra["signingFile"] = signingFile

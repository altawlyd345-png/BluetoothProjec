import java.net.HttpURLConnection
import java.net.URL

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.typewriterstudio.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.typewriterstudio.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "1.5.2"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}

// Downloads Arabic Google Fonts (SIL OFL) into assets/fonts when the machine has internet; skipped silently otherwise.
// Delete a file to stop using it, or add your own .ttf/.otf files to the same folder.
val downloadFonts by tasks.registering {
    val dir = file("src/main/assets/fonts")
    val base = "https://github.com/google/fonts/raw/main/ofl"
    val urls = mapOf(
        "Amiri-Regular.ttf" to "$base/amiri/Amiri-Regular.ttf",
        "Amiri-Bold.ttf" to "$base/amiri/Amiri-Bold.ttf",
        "Cairo.ttf" to "$base/cairo/Cairo%5Bslnt%2Cwght%5D.ttf",
        "Tajawal-Regular.ttf" to "$base/tajawal/Tajawal-Regular.ttf",
        "Almarai-Regular.ttf" to "$base/almarai/Almarai-Regular.ttf",
        "ArefRuqaa-Regular.ttf" to "$base/arefruqaa/ArefRuqaa-Regular.ttf",
        "Lateef-Regular.ttf" to "$base/lateef/Lateef-Regular.ttf",
        "Harmattan-Regular.ttf" to "$base/harmattan/Harmattan-Regular.ttf",
        "Katibeh-Regular.ttf" to "$base/katibeh/Katibeh-Regular.ttf",
        "ReemKufi.ttf" to "$base/reemkufi/ReemKufi%5Bwght%5D.ttf",
        "NotoKufiArabic.ttf" to "$base/notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf",
        "AmiriQuran.ttf" to "$base/amiriquran/AmiriQuran-Regular.ttf",
        "ScheherazadeNew.ttf" to "$base/scheherazadenew/ScheherazadeNew-Regular.ttf"
    )
    doLast {
        dir.mkdirs()
        urls.forEach { (name, url) ->
            val target = File(dir, name)
            if (target.exists()) return@forEach
            try {
                val conn = URL(url).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 20000
                conn.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
                if (target.length() < 20000) target.delete() else println("fonts: downloaded $name")
            } catch (e: Exception) {
                target.delete(); println("fonts: skipped $name (${e.message})")
            }
        }
    }
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(downloadFonts) }

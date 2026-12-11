package com.typewriterstudio.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.CharacterStyle
import android.text.style.MetricAffectingSpan
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.pow
import kotlin.math.tan
import kotlin.random.Random

data class Note(val id: Long, val title: String, val body: String, val date: Long, val paper: Int, val font: Int = 0, val ink: Int = 0, val sign: Boolean = false)

/** intensity 0.1..1 | spread = cone angle in degrees | reach = cone length in % of page height */
data class Lamp(val on: Boolean = true, val intensity: Float = .8f, val spread: Float = 140f, val reach: Float = 220f)

private const val MAX_CHARS = 3000
private const val BELL_AT = 34

private class FontStyle(val ar: String, val en: String, var typeface: Typeface,
                        val remoteFile: String? = null, val urls: List<String> = emptyList(), var ready: Boolean = true, val group: Int = 0)

private class RemoteFont(val ar: String, val en: String, val file: String, val urls: List<String>, val fallback: Typeface, val group: Int = 0)

/** Kufi and Uthmani (Quranic naskh) styles. Files are looked up in assets/fonts first, then in the app's private
 *  storage, and are downloaded once from Google Fonts (SIL OFL) the first time the user taps them. */
private fun remoteFonts(): List<RemoteFont> {
    fun u(path: String) = listOf("https://raw.githubusercontent.com/google/fonts/main/ofl/$path", "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/$path")
    return listOf(
        RemoteFont("كوفي · ريم", "Kufi · Reem", "ReemKufi.ttf", u("reemkufi/ReemKufi%5Bwght%5D.ttf"), Typeface.create("sans-serif-condensed", Typeface.BOLD)),
        RemoteFont("كوفي · نوتو", "Kufi · Noto", "NotoKufiArabic.ttf", u("notokufiarabic/NotoKufiArabic%5Bwght%5D.ttf"), Typeface.create("sans-serif-medium", Typeface.NORMAL)),
        RemoteFont("عثماني · أميري قرآن", "Uthmani · Amiri Quran", "AmiriQuran.ttf", u("amiriquran/AmiriQuran-Regular.ttf"), Typeface.SERIF),
        RemoteFont("عثماني · شهرزاد", "Uthmani · Scheherazade", "ScheherazadeNew.ttf", u("scheherazadenew/ScheherazadeNew-Regular.ttf"), Typeface.SERIF)
    )
}

private val fontGroups = listOf(
    "كوفي وعثماني" to "KUFI & UTHMANI",
    "النسخ" to "NASKH",
    "الرقعة والثلث والديواني (أقرب المتاح مجاناً)" to "RUQAA · THULUTH · DIWANI (CLOSEST FREE)",
    "التعليق والنستعليق" to "TALIQ & NASTALIQ",
    "كوفي إضافي" to "MORE KUFI",
    "حرّة وحديثة" to "FREE & MODERN",
    "طباعية ورقمية" to "PRINT & DIGITAL"
)

/** More Arabic styles (all SIL OFL, from Google Fonts). Downloaded on demand like the ones above; groups = fontGroups. */
private fun moreRemoteFonts(): List<RemoteFont> {
    fun u(path: String) = listOf("https://raw.githubusercontent.com/google/fonts/main/ofl/$path", "https://cdn.jsdelivr.net/gh/google/fonts@main/ofl/$path")
    val serif = Typeface.SERIF
    val hand = Typeface.create("cursive", Typeface.NORMAL)
    val sans = Typeface.SANS_SERIF
    val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    fun f(g: Int, ar: String, en: String, file: String, path: String, fb: Typeface) = RemoteFont(ar, en, file, u(path), fb, g)
    return listOf(
        f(1, "نسخ · نوتو", "Naskh · Noto", "NotoNaskhArabic.ttf", "notonaskharabic/NotoNaskhArabic%5Bwght%5D.ttf", serif),
        f(1, "نسخ · أميري", "Naskh · Amiri", "Amiri-Regular.ttf", "amiri/Amiri-Regular.ttf", serif),
        f(1, "نسخ · لطيف", "Naskh · Lateef", "Lateef-Regular.ttf", "lateef/Lateef-Regular.ttf", serif),
        f(1, "نسخ · هرمتان", "Naskh · Harmattan", "Harmattan-Regular.ttf", "harmattan/Harmattan-Regular.ttf", sans),
        f(1, "نسخ · مركزي", "Naskh · Markazi", "MarkaziText.ttf", "markazitext/MarkaziText%5Bwght%5D.ttf", serif),
        f(2, "رقعة · عارف", "Ruqaa · Aref", "ArefRuqaa-Regular.ttf", "arefruqaa/ArefRuqaa-Regular.ttf", hand),
        f(2, "ثلث (قريب) · ميرزا", "Thuluth-like · Mirza", "Mirza-Regular.ttf", "mirza/Mirza-Regular.ttf", serif),
        f(2, "ديواني (قريب) · كاتبة", "Diwani-like · Katibeh", "Katibeh-Regular.ttf", "katibeh/Katibeh-Regular.ttf", hand),
        f(2, "ديواني جلي (قريب) · رقّاص", "Jali Diwani-like · Rakkas", "Rakkas-Regular.ttf", "rakkas/Rakkas-Regular.ttf", bold),
        f(2, "طغراء وإجازة (قريب) · فايبز", "Tughra / Ijaza-like · Vibes", "Vibes-Regular.ttf", "vibes/Vibes-Regular.ttf", hand),
        f(3, "تعليق · نوتو نستعليق", "Taliq · Noto Nastaliq", "NotoNastaliqUrdu.ttf", "notonastaliqurdu/NotoNastaliqUrdu%5Bwght%5D.ttf", hand),
        f(3, "نستعليق · گلزار", "Nastaliq · Gulzar", "Gulzar-Regular.ttf", "gulzar/Gulzar-Regular.ttf", hand),
        f(4, "كوفي · كوفام", "Kufi · Kufam", "Kufam.ttf", "kufam/Kufam%5Bwght%5D.ttf", bold),
        f(4, "كوفي · ريم فن", "Kufi · Reem Fun", "ReemKufiFun.ttf", "reemkufifun/ReemKufiFun%5Bwght%5D.ttf", bold),
        f(4, "كوفي زخرفي · بلاكا", "Kufi deco · Blaka", "Blaka-Regular.ttf", "blaka/Blaka-Regular.ttf", bold),
        f(5, "حر · لاليزار", "Free · Lalezar", "Lalezar-Regular.ttf", "lalezar/Lalezar-Regular.ttf", bold),
        f(5, "حر · جمهورية", "Free · Jomhuria", "Jomhuria-Regular.ttf", "jomhuria/Jomhuria-Regular.ttf", bold),
        f(5, "حر · ليمونادا", "Free · Lemonada", "Lemonada.ttf", "lemonada/Lemonada%5Bwght%5D.ttf", sans),
        f(5, "حر · مرحى", "Free · Marhey", "Marhey.ttf", "marhey/Marhey%5Bwght%5D.ttf", sans),
        f(5, "حر · المسيري", "Free · El Messiri", "ElMessiri.ttf", "elmessiri/ElMessiri%5Bwght%5D.ttf", serif),
        f(6, "القاهرة", "Cairo", "Cairo.ttf", "cairo/Cairo%5Bslnt%2Cwght%5D.ttf", sans),
        f(6, "تجوّل", "Tajawal", "Tajawal-Regular.ttf", "tajawal/Tajawal-Regular.ttf", sans),
        f(6, "المراعي", "Almarai", "Almarai-Regular.ttf", "almarai/Almarai-Regular.ttf", sans),
        f(6, "تشانغا", "Changa", "Changa.ttf", "changa/Changa%5Bwght%5D.ttf", sans),
        f(6, "مدى", "Mada", "Mada.ttf", "mada/Mada%5Bwght%5D.ttf", sans),
        f(6, "نوتو سانس عربي", "Noto Sans Arabic", "NotoSansArabic.ttf", "notosansarabic/NotoSansArabic%5Bwdth%2Cwght%5D.ttf", sans),
        f(6, "آي بي إم بلكس", "IBM Plex Arabic", "IBMPlexSansArabic-Regular.ttf", "ibmplexsansarabic/IBMPlexSansArabic-Regular.ttf", sans)
    )
}

private fun downloadFontFile(context: Context, name: String, urls: List<String>): Boolean {
    val dir = File(context.filesDir, "fonts").apply { mkdirs() }
    val tmp = File(dir, "$name.part"); val target = File(dir, name)
    for (u in urls) {
        try {
            val c = URL(u).openConnection() as HttpURLConnection
            c.connectTimeout = 10000; c.readTimeout = 30000; c.instanceFollowRedirects = true
            if (c.responseCode != 200) continue
            c.inputStream.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
            val head = ByteArray(4); tmp.inputStream().use { it.read(head) }
            val magic = String(head, Charsets.ISO_8859_1)
            val isFont = magic == "OTTO" || magic == "true" || (head[0] == 0.toByte() && head[1] == 1.toByte() && head[2] == 0.toByte() && head[3] == 0.toByte())
            if (tmp.length() > 20000 && isFont) { tmp.renameTo(target); return true }
        } catch (_: Exception) {}
    }
    tmp.delete()
    return false
}

/** The first 6 keep their old order so saved letters stay compatible. Extra fonts: drop .ttf/.otf into assets/fonts. */
private val arabicFontNames = mapOf(
    "dejavusansmono" to "آلة كاتبة عربية", "dejavusans" to "ديجافو سانس", "freeserif" to "نسخ كلاسيكي", "freemono" to "فري مونو",
    "amiri" to "أميري", "cairo" to "القاهرة", "tajawal" to "تجوّل", "almarai" to "المراعي", "arefruqaa" to "عارف رقعة",
    "lateef" to "لطيف", "harmattan" to "هرمتان", "reemkufi" to "ريم كوفي", "katibeh" to "كاتبة", "scheherazade" to "شهرزاد",
    "markazi" to "مركزي", "elmessiri" to "المسيري", "mada" to "مدى", "changa" to "تشانغا",
    "thuluth" to "ثلث", "thulth" to "ثلث", "naskh" to "نسخ", "nasakh" to "نسخ", "ruqaa" to "رقعة", "ruqah" to "رقعة", "riqa" to "رقعة",
    "diwani" to "ديواني", "jali" to "ديواني جلي", "taliq" to "تعليق", "nastaliq" to "نستعليق", "kufi" to "كوفي", "maghribi" to "مغربي",
    "andalusi" to "أندلسي", "muhaqqaq" to "محقق", "rayhani" to "ريحاني", "ijaza" to "إجازة", "tughra" to "طغراء", "tughrah" to "طغراء"
)

private fun buildFonts(context: Context): List<FontStyle> {
    if (arabicFace == null) arabicFace = try { Typeface.createFromAsset(context.assets, "fonts/DejaVuSans.ttf") } catch (_: Exception) { null }
    val sys = listOf(
        FontStyle("آلة كاتبة", "Typewriter", Typeface.MONOSPACE),
        FontStyle("كورير", "Courier", Typeface.create("serif-monospace", Typeface.NORMAL)),
        FontStyle("سيريف", "Serif", Typeface.SERIF),
        FontStyle("سانس", "Sans", Typeface.SANS_SERIF),
        FontStyle("خط يد", "Script", Typeface.create("cursive", Typeface.NORMAL)),
        FontStyle("عفوي", "Casual", Typeface.create("casual", Typeface.NORMAL)),
        FontStyle("آلة عريضة", "Typewriter Bold", Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)),
        FontStyle("سيريف مائل", "Serif Italic", Typeface.create(Typeface.SERIF, Typeface.ITALIC)),
        FontStyle("خفيف", "Light", Typeface.create("sans-serif-light", Typeface.NORMAL)),
        FontStyle("ضيّق", "Condensed", Typeface.create("sans-serif-condensed", Typeface.NORMAL)),
        FontStyle("متوسط", "Medium", Typeface.create("sans-serif-medium", Typeface.NORMAL)),
        FontStyle("أسود", "Black", Typeface.create("sans-serif-black", Typeface.NORMAL)),
        FontStyle("نحيف", "Thin", Typeface.create("sans-serif-thin", Typeface.NORMAL)),
        FontStyle("كابس صغيرة", "Small Caps", Typeface.create("sans-serif-smallcaps", Typeface.NORMAL)),
        FontStyle("كورير عريض", "Courier Bold", Typeface.create("serif-monospace", Typeface.BOLD)),
        FontStyle("سانس مائل", "Sans Italic", Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC))
    )
    val custom = try {
        context.assets.list("fonts").orEmpty()
            .filter { (it.endsWith(".ttf", true) || it.endsWith(".otf", true)) && (remoteFonts() + moreRemoteFonts()).none { r -> r.file.equals(it, true) } }.sorted()
            .mapNotNull { f ->
                try {
                    val raw = f.substringBeforeLast('.')
                    val nice = raw.substringBefore('[').replace('_', ' ').replace('-', ' ')
                    val key = raw.lowercase().filter { it.isLetter() }
                    var ar = arabicFontNames.filterKeys { key.startsWith(it) }.maxByOrNull { it.key.length }?.value ?: nice
                    if ("bold" in key) ar += " عريض"
                    if ("italic" in key) ar += " مائل"
                    FontStyle(ar, nice, Typeface.createFromAsset(context.assets, "fonts/$f"))
                } catch (_: Exception) { null }
            }
    } catch (_: Exception) { emptyList() }
    val remote = (remoteFonts() + moreRemoteFonts()).map { r ->
        val tf: Typeface? = try { Typeface.createFromAsset(context.assets, "fonts/${r.file}") } catch (_: Exception) {
            val f = File(context.filesDir, "fonts/${r.file}")
            if (f.exists()) {
                try { Typeface.createFromFile(f) } catch (_: Exception) { null }
            } else null
        }
        FontStyle(r.ar, r.en, tf ?: r.fallback, r.file, r.urls, tf != null, r.group)
    }
    return sys + remote + custom
}

private val fontSizes = listOf(14, 16, 18, 20, 24, 28)
private val paperColors = listOf(Color(0xFFF0E0BD), Color(0xFFE8D4AA), Color(0xFFE5E1D0), Color(0xFFD8DCC7))
private val inkColors = listOf(Color(0xFF33241B), Color(0xFF183C55), Color(0xFF6A2822), Color(0xFF1C1C1C))
private val timerPresets = listOf(0, 3, 5, 10, 30, 60)

private const val STAGE_BG = 0xFF181818

private fun Color.scale(f: Float) = Color((red * f).coerceIn(0f, 1f), (green * f).coerceIn(0f, 1f), (blue * f).coerceIn(0f, 1f), alpha)

/** Wide elliptical shoulders at the top, straight sides, like the sheet in the reference video. */
private val PaperShape = GenericShape { size, _ ->
    val rx = size.width * 0.12f
    val ry = minOf(size.width * 0.35f, size.height * 0.85f)
    moveTo(0f, ry)
    arcTo(Rect(0f, 0f, 2 * rx, 2 * ry), 180f, 90f, false)
    lineTo(size.width - rx, 0f)
    arcTo(Rect(size.width - 2 * rx, 0f, size.width, 2 * ry), 270f, 90f, false)
    lineTo(size.width, size.height)
    lineTo(0f, size.height)
    close()
}

private enum class Tool { Library, Look, Fonts, Run, Lamp, Settings }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent { TypewriterApp(this) }
    }
}

@Composable
fun TypewriterApp(context: Context) {
    val prefs = remember { context.getSharedPreferences("typewriter_studio", Context.MODE_PRIVATE) }
    val fonts = remember { buildFonts(context) }
    var arabic by remember { mutableStateOf(prefs.getBoolean("arabic", true)) }
    var tool by remember { mutableStateOf<Tool?>(null) }
    var expanded by remember { mutableStateOf(true) }
    var body by remember { mutableStateOf("") }
    var paper by remember { mutableIntStateOf(prefs.getInt("paper", 0)) }
    var ink by remember { mutableIntStateOf(prefs.getInt("ink", 0)) }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 0)) }
    var fsize by remember { mutableIntStateOf(prefs.getInt("fsize", 1)) }
    var power by remember { mutableFloatStateOf(prefs.getFloat("power", 1f)) }
    var jitter by remember { mutableFloatStateOf(prefs.getFloat("jitter", 0.5f)) }
    var bgOn by remember { mutableStateOf(prefs.getBoolean("bgOn", true)) }
    var draft by remember { mutableStateOf("") }
    var speed by remember { mutableFloatStateOf(prefs.getFloat("speed", 12f)) }
    var timerSec by remember { mutableIntStateOf(prefs.getInt("timerSec", 0)) }
    var clearFirst by remember { mutableStateOf(prefs.getBoolean("clearFirst", true)) }
    var sounds by remember { mutableStateOf(prefs.getBoolean("sounds", true)) }
    var lamp by remember {
        mutableStateOf(Lamp(prefs.getBoolean("lampOn", true), prefs.getFloat("lampInt", .8f), prefs.getFloat("lampSpread2", 140f), prefs.getFloat("lampReach", 220f)))
    }
    var lastDeleted by remember { mutableStateOf<Note?>(null) }
    var notes by remember { mutableStateOf(loadNotes(prefs)) }
    var playing by remember { mutableStateOf(false) }
    var countdown by remember { mutableStateOf<Int?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }

    val scope = rememberCoroutineScope()
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val direction = if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr
    val t: (String, String) -> String = { ar, en -> if (arabic) ar else en }
    val fontIdx = font.coerceIn(0, fonts.size - 1)
    var fontsTick by remember { mutableIntStateOf(0) }
    var downloadingFonts by remember { mutableStateOf<Set<Int>>(emptySet()) }
    val activeTypeface = remember(fontsTick, fontIdx) { fonts[fontIdx].typeface }
    var signed by remember { mutableStateOf(false) }
    var immersive by remember { mutableStateOf(false) }

    fun selectFont(i: Int) {
        val fs = fonts[i]
        val file = fs.remoteFile
        if (file != null && !fs.ready) {
            if (i in downloadingFonts) return
            downloadingFonts = downloadingFonts + i
            Toast.makeText(context, t("جارٍ تنزيل الخط…", "Downloading font…"), Toast.LENGTH_SHORT).show()
            scope.launch {
                val ok = withContext(Dispatchers.IO) { downloadFontFile(context, file, fs.urls) }
                downloadingFonts = downloadingFonts - i
                if (ok) {
                    try { fs.typeface = Typeface.createFromFile(File(context.filesDir, "fonts/$file")); fs.ready = true } catch (_: Exception) {}
                }
                if (fs.ready) { fontsTick++; font = i; prefs.edit().putInt("font", i).apply() }
                else Toast.makeText(context, t("تعذّر تنزيل الخط، تحقق من الإنترنت وحاول مجدداً", "Could not download the font. Check your connection."), Toast.LENGTH_LONG).show()
            }
        } else { font = i; prefs.edit().putInt("font", i).apply() }
    }

    fun setLamp(l: Lamp) {
        lamp = l
        prefs.edit().putBoolean("lampOn", l.on).putFloat("lampInt", l.intensity).putFloat("lampSpread2", l.spread).putFloat("lampReach", l.reach).apply()
    }
    fun stopRun() { job?.cancel(); job = null; playing = false; countdown = null }
    fun startRun() {
        if (draft.isBlank()) return
        job?.cancel()
        playing = true
        immersive = true; tool = null
        focusManager.clearFocus()
        keyboard?.hide()
        job = scope.launch {
            try {
                if (timerSec > 0) {
                    for (s in timerSec downTo 1) { countdown = s; delay(1000) }
                    countdown = null
                }
                var acc = if (clearFirst) "" else body
                body = acc
                for ((ca, cb) in clusters(draft)) {
                    val ch = draft.substring(ca, cb)
                    if (acc.length + ch.length > MAX_CHARS) break
                    val prev = acc
                    acc += ch
                    body = acc
                    if (sounds) typeFeedback(prev, acc)
                    val base = 1000f / speed.coerceAtLeast(1f)
                    val extra = when (ch) { "\n" -> 2.5f; ".", "،", "!", "؟", "?", ":" -> 1.7f; " " -> 1.1f; else -> 1f }
                    delay((base * (0.75f + 0.5f * Random.nextFloat()) * extra).toLong().coerceAtLeast(5L))
                }
            } finally { playing = false; countdown = null }
        }
    }
    fun saveLetter() {
        stopRun()
        if (body.isBlank()) return
        val title = body.lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.let { safeTake(it, 32) } ?: t("رسالة بلا عنوان", "Untitled letter")
        val n = Note(System.currentTimeMillis(), title, body, System.currentTimeMillis(), paper, font, ink, signed)
        notes = listOf(n) + notes
        saveNotes(prefs, notes)
        body = ""; signed = false
        Toast.makeText(context, t("حُفظت الرسالة في المكتبة", "Saved to library"), Toast.LENGTH_SHORT).show()
    }

    val activity = context as? Activity
    LaunchedEffect(immersive) {
        val win = activity?.window ?: return@LaunchedEffect
        val ctl = WindowCompat.getInsetsController(win, win.decorView)
        if (immersive) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else ctl.show(WindowInsetsCompat.Type.systemBars())
    }
    BackHandler(enabled = immersive) { immersive = false }

    MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFF8A5735), onPrimary = Color.White, background = Color(STAGE_BG), surface = Color(0xFF1C1A18), onSurface = Color(0xFFF2E5CC))) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Box(Modifier.fillMaxSize().background(Color(STAGE_BG))) {
            if (bgOn) {
                Image(painterResource(R.drawable.bamboo_bg), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Color(0x40101010)))
            }
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                AnimatedVisibility(visible = !immersive) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${body.length} / $MAX_CHARS", color = Color(0xFF8C8780), fontFamily = FontFamily.Monospace, fontSize = 14.sp, letterSpacing = 2.sp)
                        IconButton(onClick = { saveLetter() }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, t("حفظ", "Save"), tint = Color(0xFF9A958D))
                        }
                    }
                }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    BasicTextField(
                        value = body, readOnly = playing,
                        onValueChange = { if (it.length <= MAX_CHARS) { if (sounds) typeFeedback(body, it); body = it } },
                        modifier = Modifier.size(1.dp).alpha(0f).focusRequester(focusRequester)
                    )
                    if (tool == Tool.Library) {
                        LibraryScreen(notes, t,
                            onOpen = { n -> stopRun(); body = n.body; paper = n.paper; font = n.font; ink = n.ink; signed = n.sign; tool = null },
                            onDelete = { n -> notes = notes.filterNot { it.id == n.id }; saveNotes(prefs, notes); lastDeleted = n },
                            lastDeleted = lastDeleted,
                            onUndo = { n -> notes = (listOf(n) + notes).sortedByDescending { it.date }; saveNotes(prefs, notes); lastDeleted = null },
                            onExport = { n -> exportPdf(context, n, fonts.map { it.typeface }) })
                    } else {
                        Stage(
                            body = body, arabic = arabic, typeface = activeTypeface, fsSp = (fontSizes[fsize.coerceIn(0, fontSizes.size - 1)] * (if (immersive) 1.15f else 1f)).toInt(), immersive = immersive,
                            ink = inkColors[ink.coerceIn(0, 3)], power = power, jitter = jitter, paperColor = paperColors[paper.coerceIn(0, 3)],
                            lamp = lamp, playing = playing, countdown = countdown, signed = signed, onSign = { signed = !signed },
                            onTap = { if (immersive) immersive = false else if (!playing) { focusRequester.requestFocus(); keyboard?.show() } },
                            onLongPress = { setLamp(lamp.copy(on = !lamp.on)) }, t = t
                        )
                    }
                    if (immersive && !playing && countdown == null) {
                        Text(t("اضغط على الورقة للخروج", "Tap the page to exit"), color = Color(0x99F2E3C2), fontSize = 12.sp,
                            modifier = Modifier.align(Alignment.TopCenter).padding(top = 18.dp))
                    }
                }
                AnimatedVisibility(visible = tool != null && tool != Tool.Library && !immersive) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                        .background(Color(0xF01C1A18)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(24.dp))
                        .heightIn(max = 330.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
                        when (tool) {
                            Tool.Look -> LookPanel(paper, { paper = it; prefs.edit().putInt("paper", it).apply() }, ink, { ink = it; prefs.edit().putInt("ink", it).apply() },
                                power, { power = it; prefs.edit().putFloat("power", it).apply() },
                                jitter, { jitter = it; prefs.edit().putFloat("jitter", it).apply() },
                                bgOn, { bgOn = it; prefs.edit().putBoolean("bgOn", it).apply() }, t)
                            Tool.Fonts -> FontsPanel(fonts, arabic, font, { selectFont(it) }, fontsTick, downloadingFonts, fsize, { fsize = it; prefs.edit().putInt("fsize", it).apply() }, t)
                            Tool.Run -> RunPanel(draft, { if (it.length <= MAX_CHARS) draft = it }, speed, { speed = it; prefs.edit().putFloat("speed", it).apply() },
                                timerSec, { timerSec = it; prefs.edit().putInt("timerSec", it).apply() },
                                clearFirst, { clearFirst = it; prefs.edit().putBoolean("clearFirst", it).apply() },
                                playing, countdown, onRun = { startRun() }, onStop = { stopRun() }, t = t)
                            Tool.Lamp -> LampPanel(lamp, ::setLamp, arabic)
                            Tool.Settings -> SettingsPanel(sounds, { sounds = it; prefs.edit().putBoolean("sounds", it).apply() }, arabic, { arabic = it; prefs.edit().putBoolean("arabic", it).apply() }, t)
                            else -> {}
                        }
                    }
                }
                AnimatedVisibility(visible = !immersive) { Toolbar(expanded, { expanded = !expanded; if (!expanded) tool = null }, tool,
                    onTool = { tl ->
                        if (tl == Tool.Library) notes = loadNotes(prefs)
                        tool = if (tool == tl) null else tl
                    },
                    lampOn = lamp.on, onLampToggle = { setLamp(lamp.copy(on = !lamp.on)) }) }
            }
            }
        }
    }
}

/** Per-letter (Latin) or per-word (Arabic) ink variation. CharacterStyle - not MetricAffectingSpan - so the text shaper
 *  never splits a run: Arabic letters keep joining. Arabic words get ONE span so their letters stay connected. */
private class InkSpan(private val k: Float, private val shift: Int, private val skew: Float) : CharacterStyle() {
    override fun updateDrawState(tp: TextPaint) {
        tp.alpha = (tp.alpha * k).toInt().coerceIn(40, 255)
        tp.baselineShift += shift
        tp.textSkewX += skew
    }
}

private fun isArabicCh(c: Char): Boolean {
    val x = c.code
    return x in 0x0600..0x06FF || x in 0x0750..0x077F || x in 0x08A0..0x08FF || x in 0xFB50..0xFDFF || x in 0xFE70..0xFEFF
}

/** Grapheme clusters (an emoji, a flag, a skin-tone / ZWJ sequence, a letter + its marks) as [start, end) pairs inside [from, to). */
private fun clusters(text: CharSequence, from: Int = 0, to: Int = text.length): List<Pair<Int, Int>> {
    val out = ArrayList<Pair<Int, Int>>()
    if (to <= from) return out
    try {
        val bi = android.icu.text.BreakIterator.getCharacterInstance()
        bi.setText(text.subSequence(from, to).toString())
        var a = bi.first(); var b = bi.next()
        while (b != android.icu.text.BreakIterator.DONE) { out.add((from + a) to (from + b)); a = b; b = bi.next() }
    } catch (_: Exception) {
        var k = from
        while (k < to) { val n = Character.charCount(Character.codePointAt(text, k)); out.add(k to minOf(k + n, to)); k += n }
    }
    return out
}

private fun isEmojiLike(text: CharSequence, a: Int, b: Int): Boolean {
    var k = a
    while (k < b) {
        val cp = Character.codePointAt(text, k)
        if (cp >= 0x10000 || cp in 0x2190..0x2BFF || cp == 0xFE0F || cp == 0x200D || cp == 0x20E3) return true
        k += Character.charCount(cp)
    }
    return false
}

/** Cut to at most n UTF-16 units without splitting an emoji / surrogate pair. */
private fun safeTake(s: String, n: Int): String {
    if (s.length <= n) return s
    var e = n
    if (e > 0 && Character.isHighSurrogate(s[e - 1])) e--
    return s.substring(0, e)
}

private fun inkSpanned(text: CharSequence, jitter: Float, sizePx: Float): CharSequence {
    val maxShift = sizePx * 0.05f * jitter
    val sp = SpannableString(text)
    fun put(start: Int, end: Int, idx: Int, c: Char) {
        var h = idx * -1640531535 xor (c.code * 40503)
        h = h xor (h ushr 15); h *= 0x2c1b3c6d; h = h xor (h ushr 12)
        val r1 = (h and 0xFF) / 255f; val r2 = ((h shr 8) and 0xFF) / 255f; val r3 = ((h shr 16) and 0xFF) / 255f
        sp.setSpan(InkSpan(1f - 0.45f * jitter * r1, Math.round((r2 * 2f - 1f) * maxShift), (r3 * 2f - 1f) * 0.08f * jitter), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
    var i = 0
    while (i < text.length) {
        if (text[i].isWhitespace()) { i++; continue }
        var e = i; var arabic = false
        while (e < text.length && !text[e].isWhitespace()) { if (isArabicCh(text[e])) arabic = true; e++ }
        if (arabic) put(i, e, i, text[i]) else for ((a, b) in clusters(text, i, e)) { if (!isEmojiLike(text, a, b)) put(a, b, a, text[a]) }
        i = e
    }
    return sp
}

/** Monospace fonts give every Arabic glyph the same fixed width, so the letters can't touch (broken joining).
 *  For those fonts the Arabic runs are drawn with a proportional Arabic font; Latin text keeps the typewriter face. */
private var arabicFace: Typeface? = null
private val monoCache = java.util.WeakHashMap<Typeface, Boolean>()

private fun isMonoTf(tf: Typeface): Boolean = monoCache.getOrPut(tf) {
    val p = Paint().apply { typeface = tf; textSize = 100f }
    val a = p.measureText("i"); val b = p.measureText("W")
    a > 0f && kotlin.math.abs(a - b) < 0.5f
}

private class ArabicFaceSpan(private val face: Typeface) : MetricAffectingSpan() {
    override fun updateMeasureState(tp: TextPaint) { tp.typeface = face }
    override fun updateDrawState(tp: TextPaint) { tp.typeface = face }
}

private fun applyArabicFace(text: CharSequence, tf: Typeface): CharSequence {
    val face = arabicFace ?: return text
    if (text.isEmpty() || !isMonoTf(tf) || text.none { isArabicCh(it) }) return text
    val sp = if (text is SpannableString) text else SpannableString(text)
    var i = 0
    while (i < sp.length) {
        if (!isArabicCh(sp[i])) { i++; continue }
        var j = i; var lastAr = i
        while (j < sp.length && !(sp[j] in 'a'..'z' || sp[j] in 'A'..'Z')) { if (isArabicCh(sp[j])) lastAr = j; j++ }
        sp.setSpan(ArabicFaceSpan(face), i, lastAr + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        i = lastAr + 1
    }
    return sp
}

private fun buildLayout(text: CharSequence, tf: Typeface, sizePx: Float, width: Int, color: Int, alpha: Float, jitter: Float = 0f): StaticLayout {
    val styled = applyArabicFace(if (jitter > 0.02f && text.isNotEmpty()) inkSpanned(text, jitter, sizePx) else text, tf)
    val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = tf; textSize = sizePx; this.color = color
        this.alpha = (255 * alpha).toInt().coerceIn(70, 255)
    }
    return StaticLayout.Builder.obtain(styled, 0, styled.length, p, width)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.55f).setIncludePad(false).build()
}

@Composable
private fun Stage(
    body: String, arabic: Boolean, typeface: Typeface, fsSp: Int, ink: Color, power: Float, jitter: Float, paperColor: Color,
    lamp: Lamp, playing: Boolean, countdown: Int?, signed: Boolean, onSign: () -> Unit, immersive: Boolean, onTap: () -> Unit, onLongPress: () -> Unit, t: (String, String) -> String
) {
    val density = LocalDensity.current
    val tap by rememberUpdatedState(onTap)
    val long by rememberUpdatedState(onLongPress)
    val strike = remember { Animatable(0f) }
    val sigBmp = ImageBitmap.imageResource(R.drawable.signature)
    val reveal = remember { Animatable(if (signed) 1f else 0f) }
    LaunchedEffect(signed) { if (signed) reveal.animateTo(1f, tween(1900, easing = LinearOutSlowInEasing)) else reveal.snapTo(0f) }
    LaunchedEffect(body.length) { strike.snapTo(1f); strike.animateTo(0f, tween(110)) }
    var recent by remember { mutableStateOf(false) }
    LaunchedEffect(body.length) { if (body.isNotEmpty()) { recent = true; delay(700); recent = false } }
    val blink by rememberInfiniteTransition(label = "blink").animateFloat(0.15f, 1f, infiniteRepeatable(tween(550), RepeatMode.Reverse), label = "b")

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wPx = constraints.maxWidth.toFloat()
        val marginPx = with(density) { 28.dp.toPx() }
        val capHalf = with(density) { 62.dp.toPx() }
        val textW = (wPx - 2 * marginPx).toInt().coerceAtLeast(60)
        val sizePx = with(density) { fsSp.sp.toPx() }
        val inkArgb = ink.scale(0.7f).toArgb()
        val layout = remember(body, typeface, sizePx, textW, inkArgb, power, jitter) { buildLayout(body, typeface, sizePx, textW, inkArgb, power, jitter) }
        val hint = t("اضغط هنا وابدأ الكتابة…", "Tap here and start typing…")
        val hintLayout = remember(hint, typeface, sizePx, textW, inkArgb) { buildLayout(hint, typeface, sizePx, textW, inkArgb, 0.55f) }

        val last = layout.lineCount - 1
        val lineEmpty = layout.getLineStart(last) == layout.getLineEnd(last)
        val rtlLine = when {
            body.isEmpty() -> arabic
            lineEmpty && last > 0 -> layout.getParagraphDirection(last - 1) == Layout.DIR_RIGHT_TO_LEFT
            else -> layout.getParagraphDirection(last) == Layout.DIR_RIGHT_TO_LEFT
        }
        val lx = when {
            lineEmpty -> if (rtlLine) textW.toFloat() else 0f
            rtlLine -> layout.getLineLeft(last)
            else -> layout.getLineRight(last)
        }
        val nearEnd = body.isNotEmpty() && (if (rtlLine) lx < textW * 0.12f else lx > textW * 0.88f)
        val targetX = (marginPx + lx).coerceIn(capHalf, (wPx - capHalf).coerceAtLeast(capHalf))
        val cx = animateFloatAsState(targetX, tween(110), label = "cx")

        // page full -> the rail / carriage / type-bar slide to the middle of the screen; the text stays right above it
        val padPx = with(density) { 18.dp.toPx() }
        val sigGapPx = if (signed) wPx * 0.56f * sigBmp.height / sigBmp.width + with(density) { 26.dp.toPx() } else 0f
        val fullPaperH = constraints.maxHeight.toFloat() - with(density) { (66 + (if (immersive) 0 else 46)).dp.toPx() }
        val pageFull = body.isNotEmpty() && layout.height > fullPaperH - padPx - sigGapPx - fullPaperH * 0.10f
        val lowerW by animateFloatAsState(if (pageFull) 1f else 0.001f, tween(500), label = "lowerW")
        val active = playing || recent
        val base = remember(paperColor) { lerp(Color(0xFF32302D), paperColor.scale(0.24f), 0.2f) }
        val lit = remember(paperColor) { lerp(paperColor.scale(0.74f), Color(0xFFC8A06A), 0.4f) }

        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().clip(PaperShape)
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) }) {
                // 1) dark warm sheet -> cone of light that reveals the paper colour -> dust -> text
                Canvas(Modifier.fillMaxSize()) {
                    val w = size.width; val h = size.height
                    drawRect(Brush.verticalGradient(0f to base.scale(0.9f), 0.35f to base, 1f to base.scale(0.95f)))
                    val ax = cx.value; val ay = h
                    if (lamp.on) {
                        val len = (h * lamp.reach / 260f).coerceAtLeast(60f)
                        val half = Math.toRadians(lamp.spread / 2.0).toFloat()
                        val k = (lamp.intensity / 0.8f).coerceIn(0.1f, 1.25f)
                        // brightness vs distance from the type-bar head, sampled from the video
                        val prof = listOf(0f to 1f, .25f to .82f, .4f to .55f, .5f to .37f, .65f to .22f, .8f to .10f, 1f to 0f)
                        // three slightly different cones stacked: crisp diagonal edge, soft falloff
                        for (c in 0 until 3) {
                            val f = 1f - c * 0.03f
                            val hw = len * tan(half * f).coerceAtMost(6f) / 1.3f
                            val p = Path().apply { moveTo(ax, ay); lineTo(ax - hw, ay - len); lineTo(ax + hw, ay - len); close() }
                            val stops = prof.map { (d, al) -> d to lit.copy(alpha = 1f - (1f - (al * k).coerceIn(0f, 1f)).pow(1f / 3f)) }.toTypedArray()
                            withTransform({ scale(1.3f, 1f, Offset(ax, ay)) }) {
                                drawPath(p, Brush.radialGradient(*stops, center = Offset(ax, ay), radius = len))
                            }
                        }
                        // overexposed spot right above the type-bar head
                        drawCircle(Brush.radialGradient(listOf(Color(0xFFF1D9A8).copy(alpha = .5f * k.coerceAtMost(1f)), Color.Transparent),
                            center = Offset(ax, ay), radius = len * .2f), len * .2f, Offset(ax, ay))
                    } else drawRect(paperColor.copy(alpha = 0.18f))
                    for (i in 0 until 60) {
                        val x = ((i * 7919) % 1000) / 1000f * w
                        val y = ((i * 104729) % 1000) / 1000f * h
                        drawCircle(Color(0x40000000), (0.5f + (i % 3) * 0.35f).dp.toPx(), Offset(x, y))
                        if (i % 9 == 0) drawCircle(Color(0x18FFFFFF), 0.7.dp.toPx(), Offset(w - x, y))
                    }
                    val shown = if (body.isEmpty()) hintLayout else layout
                    val sigW = w * 0.56f
                    val sigH = sigW * sigBmp.height / sigBmp.width
                    val sigGap = if (signed) sigH + 26.dp.toPx() else 0f
                    drawIntoCanvas { c ->
                        val nc = c.nativeCanvas
                        nc.save()
                        nc.translate(marginPx, h - 18.dp.toPx() - sigGap - shown.height)
                        shown.draw(nc)
                        nc.restore()
                    }
                    if (signed) {
                        // the signature "writes itself" from right to left
                        val left = (w - sigW) / 2f; val top = h - 18.dp.toPx() - sigH
                        clipRect(left + sigW * (1f - reveal.value) - 2f, top - 10f, left + sigW + 2f, top + sigH + 10f) {
                            drawImage(sigBmp, dstOffset = androidx.compose.ui.unit.IntOffset(left.toInt(), top.toInt()),
                                dstSize = androidx.compose.ui.unit.IntSize(sigW.toInt(), sigH.toInt()),
                                colorFilter = ColorFilter.tint(ink.scale(0.8f)), filterQuality = FilterQuality.High)
                        }
                    }
                }
                // 2) blinking red insertion mark
                Canvas(Modifier.fillMaxSize()) {
                    drawRect(Color(0xFFD9412F).copy(alpha = blink), Offset(cx.value - 6.dp.toPx(), size.height - 8.dp.toPx()), Size(12.dp.toPx(), 2.dp.toPx()))
                }
                if (countdown != null) {
                    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(t("تبدأ الكتابة بعد", "Typing starts in"), color = Color(0xCCF2E3C2), fontSize = 14.sp)
                        Text("$countdown", color = Color(0xFFF2E3C2), fontSize = 84.sp, fontFamily = FontFamily.Serif, fontWeight = FontWeight.Light)
                    }
                }
            }
            // rail, carriage, LEDs and the type-bar head
            Canvas(Modifier.fillMaxWidth().height(66.dp)) {
                val x = cx.value
                val tubeY = 44.dp.toPx(); val th = 16.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(Color(0xFF08090A), Color(0xFF41464A), Color(0xFF0A0B0C)), startY = tubeY - th / 2, endY = tubeY + th / 2),
                    Offset(0f, tubeY - th / 2), Size(size.width, th))
                val capW = 14.dp.toPx(); val capH = 34.dp.toPx()
                drawRoundRect(Color(0xFF111314), Offset(0f, tubeY - capH / 2), Size(capW, capH), CornerRadius(4.dp.toPx()))
                drawRoundRect(Color(0xFF111314), Offset(size.width - capW, tubeY - capH / 2), Size(capW, capH), CornerRadius(4.dp.toPx()))
                val cw = 96.dp.toPx(); val ch = 38.dp.toPx(); val left = x - cw / 2; val top = 26.dp.toPx()
                drawRoundRect(Color(0x77000000), Offset(left, top + 5.dp.toPx()), Size(cw, ch), CornerRadius(ch / 2))
                drawRoundRect(Brush.verticalGradient(listOf(Color(0xFF55504B), Color(0xFF2E2B29), Color(0xFF1C1A19)), startY = top, endY = top + ch),
                    Offset(left, top), Size(cw, ch), CornerRadius(ch / 2))
                drawRoundRect(Color(0x33FFFFFF), Offset(left, top), Size(cw, ch), CornerRadius(ch / 2), style = Stroke(1.dp.toPx()))
                val ledY = top + ch / 2 + 1.dp.toPx()
                val leds = listOf(
                    if (active) Color(0xFFFF8A1E) else Color(0xFF3CDB55),
                    Color(0xFFFF8A1E),
                    if (nearEnd) Color(0xFFE23B2E) else Color(0xFF1A1514)
                )
                leds.forEachIndexed { i, c ->
                    val lxp = left + 26.dp.toPx() + i * 12.dp.toPx()
                    val ledOn = i < 2 || nearEnd
                    if (ledOn) drawCircle(c.copy(alpha = .30f), 8.dp.toPx(), Offset(lxp, ledY))
                    drawCircle(c, 3.5.dp.toPx(), Offset(lxp, ledY))
                }
                val r = strike.value * 3.dp.toPx()
                val barW = 22.dp.toPx()
                drawRect(Color(0xFF26292D), Offset(x - barW / 2, r), Size(barW, 4.dp.toPx()))
                drawRect(Color(0xFF26292D), Offset(x - 3.dp.toPx(), r + 4.dp.toPx()), Size(6.dp.toPx(), 18.dp.toPx()))
                drawRect(Color(0x55FFFFFF), Offset(x - barW / 2, r), Size(barW, 1.dp.toPx()))
                drawRect(Color(0x55E7C873), Offset(x - 12.dp.toPx(), r + 21.dp.toPx()), Size(24.dp.toPx(), 4.dp.toPx()))
                drawRect(Color(0xFFE7C873), Offset(x - 8.dp.toPx(), r + 22.dp.toPx()), Size(16.dp.toPx(), 2.dp.toPx()))
            }
            if (!immersive) Box(Modifier.fillMaxWidth().padding(bottom = 6.dp), contentAlignment = Alignment.Center) {
                Row(Modifier.clip(RoundedCornerShape(18.dp)).background(Color(0x66000000))
                    .border(1.dp, if (signed) Color(0x99E8C18D) else Color(0x44FFFFFF), RoundedCornerShape(18.dp))
                    .clickable { onSign() }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (signed) Icons.Default.Close else Icons.Default.Edit, null, tint = Color(0xFFE8C18D), modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (signed) t("إزالة التوقيع", "Remove signature") else t("توقيع", "Sign"), color = Color(0xFFEDE3CF), fontSize = 13.sp)
                }
            }
            // empty space under the rail when the page is full (tap still opens the keyboard)
            Spacer(Modifier.weight(lowerW.coerceAtLeast(0.001f)).fillMaxWidth()
                .pointerInput(Unit) { detectTapGestures(onTap = { tap() }, onLongPress = { long() }) })
        }
    }
}

@Composable
private fun ToolIcon(icon: ImageVector, selected: Boolean, tint: Color = Color(0xFFEDE3CF), onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (selected) Color(0x40FFFFFF) else Color.Transparent).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
    }
}

@Composable
private fun Toolbar(expanded: Boolean, onExpand: () -> Unit, tool: Tool?, onTool: (Tool) -> Unit, lampOn: Boolean, onLampToggle: () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).then(if (expanded) Modifier.fillMaxWidth() else Modifier)
                .height(54.dp).clip(RoundedCornerShape(27.dp)).background(Color(0xCC6B6252)).border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(27.dp)).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
        ) {
            ToolIcon(if (expanded) Icons.Default.ChevronLeft else Icons.Default.ChevronRight, false, onClick = onExpand)
            if (expanded) {
                ToolIcon(Icons.Default.Inventory2, tool == Tool.Library) { onTool(Tool.Library) }
                ToolIcon(Icons.Default.LocalFlorist, tool == Tool.Look) { onTool(Tool.Look) }
                ToolIcon(Icons.Default.TextFields, tool == Tool.Fonts) { onTool(Tool.Fonts) }
                ToolIcon(Icons.Default.Keyboard, tool == Tool.Run) { onTool(Tool.Run) }
                ToolIcon(Icons.Default.Lightbulb, tool == Tool.Lamp) { onTool(Tool.Lamp) }
                ToolIcon(Icons.Default.Tune, tool == Tool.Settings) { onTool(Tool.Settings) }
                ToolIcon(Icons.Default.WbSunny, false, tint = if (lampOn) Color(0xFFFFD58A) else Color(0xFF9B9488), onClick = onLampToggle)
            }
        }
    }
}

@Composable
private fun PanelLabel(text: String) {
    Text(text, color = Color(0xFFC9A77D), fontSize = 11.sp, letterSpacing = 1.2.sp, modifier = Modifier.padding(top = 6.dp, bottom = 6.dp))
}

@Composable
private fun Chip(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(if (selected) Color(0xFF8A5735) else Color(0xFF2E2A27))
        .border(1.dp, if (selected) Color(0xFFD2A16B) else Color(0x22FFFFFF), RoundedCornerShape(12.dp))
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), contentAlignment = Alignment.Center) { content() }
}

private val sliderColors @Composable get() = SliderDefaults.colors(
    thumbColor = Color(0xFFE8C18D), activeTrackColor = Color(0xFF8A5735), inactiveTrackColor = Color(0x33FFFFFF))

@Composable
private fun LookPanel(paper: Int, onPaper: (Int) -> Unit, ink: Int, onInk: (Int) -> Unit, power: Float, onPower: (Float) -> Unit,
                      jitter: Float, onJitter: (Float) -> Unit, bgOn: Boolean, onBg: (Boolean) -> Unit, t: (String, String) -> String) {
    PanelLabel(t("خامة الورق", "PAPER"))
    val names = listOf(t("عاجي", "Ivory"), t("قديم", "Aged"), t("قطني", "Cotton"), t("أخضر", "Sage"))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        paperColors.forEachIndexed { i, c ->
            Column(Modifier.weight(1f).clickable { onPaper(i) }, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(42.dp).clip(RoundedCornerShape(9.dp)).background(c)
                    .border(if (paper == i) 3.dp else 1.dp, if (paper == i) Color(0xFFD2A16B) else Color(0xFF80664B), RoundedCornerShape(9.dp)))
                Text(names[i], color = Color(0xFFE3D0B1), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
    PanelLabel(t("لون الحبر", "INK"))
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        inkColors.forEachIndexed { i, c ->
            Box(Modifier.size(38.dp).clip(CircleShape).background(c)
                .border(if (ink == i) 3.dp else 1.dp, if (ink == i) Color(0xFFE8C18D) else Color(0xFF80664B), CircleShape).clickable { onInk(i) })
        }
    }
    PanelLabel(t("قوة الحبر", "INK STRENGTH"))
    Slider(value = power, onValueChange = onPower, valueRange = 0.45f..1f, colors = sliderColors)
    PanelLabel(t("عدم انتظام الحبر", "INK IRREGULARITY"))
    Slider(value = jitter, onValueChange = onJitter, valueRange = 0f..1f, colors = sliderColors)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("خلفية مموهة (أوراق البامبو)", "Blurred bamboo background"), color = Color(0xFFD9C7A8), fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = bgOn, onCheckedChange = onBg, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
}

@Composable
@Suppress("UNUSED_PARAMETER")
private fun FontsPanel(fonts: List<FontStyle>, arabic: Boolean, font: Int, onFont: (Int) -> Unit, tick: Int, downloading: Set<Int>, fsize: Int, onFsize: (Int) -> Unit, t: (String, String) -> String) {
    fontGroups.forEachIndexed { g, (gAr, gEn) ->
        val ids = fonts.indices.filter { fonts[it].remoteFile != null && fonts[it].group == g }
        if (ids.isEmpty()) return@forEachIndexed
        PanelLabel(t(gAr, gEn))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ids.forEach { i ->
                val fs = fonts[i]
                Chip(font == i && fs.ready, { onFont(i) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!fs.ready) {
                            if (i in downloading) CircularProgressIndicator(Modifier.size(14.dp), color = Color(0xFFE8C18D), strokeWidth = 2.dp)
                            else Icon(Icons.Default.Download, null, tint = Color(0xFFE8C18D), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(if (arabic) fs.ar else fs.en, color = Color(0xFFF1E2C8), fontFamily = FontFamily(fs.typeface), fontSize = 15.sp)
                    }
                }
            }
        }
    }
    Text(t("اضغط على خط فيه سهم تنزيل لتحميله مرة واحدة (يحتاج إنترنت)", "Tap a font with a download arrow to fetch it once (needs internet)"),
        color = Color(0xFF8C8780), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
    PanelLabel(t("نمط الخط", "TYPEFACE"))
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(fonts.size) { i ->
            Chip(font == i, { onFont(i) }) {
                Text(if (arabic) fonts[i].ar else fonts[i].en, color = Color(0xFFF1E2C8), fontFamily = FontFamily(fonts[i].typeface), fontSize = 15.sp)
            }
        }
    }
    PanelLabel(t("حجم الخط", "FONT SIZE"))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        fontSizes.forEachIndexed { i, sz -> Chip(fsize == i, { onFsize(i) }) { Text("$sz", color = Color(0xFFF1E2C8), fontSize = 14.sp) } }
    }
    Text(t("الثلث والديواني والمحقق والريحاني والإجازة والطغراء والمغربي لا تتوفر لها خطوط مجانية جاهزة: ضع ملف ‎.ttf/.otf‎ لديك في assets/fonts وسيظهر هنا", "True Thuluth, Diwani, Muhaqqaq, Rayhani, Ijaza, Tughra and Maghribi have no free ready fonts: put your own .ttf/.otf in assets/fonts"),
        color = Color(0xFF8C8780), fontSize = 10.sp, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun RunPanel(
    draft: String, onDraft: (String) -> Unit, speed: Float, onSpeed: (Float) -> Unit, timerSec: Int, onTimer: (Int) -> Unit,
    clearFirst: Boolean, onClearFirst: (Boolean) -> Unit, playing: Boolean, countdown: Int?, onRun: () -> Unit, onStop: () -> Unit, t: (String, String) -> String
) {
    PanelLabel(t("نص للتنفيذ", "TEXT TO TYPE"))
    BasicTextField(value = draft, onValueChange = onDraft, maxLines = 5,
        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp, max = 120.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF2A2623)).padding(10.dp),
        textStyle = TextStyle(color = Color(0xFFF1E2C8), fontSize = 14.sp), cursorBrush = SolidColor(Color(0xFFE8C18D)),
        decorationBox = { inner -> if (draft.isEmpty()) Text(t("اكتب النص هنا ثم اضغط تنفيذ…", "Write here, then press Run…"), color = Color(0xFF9B7B59), fontSize = 14.sp); inner() })
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("السرعة", "SPEED"), color = Color(0xFFB99A78), fontSize = 11.sp)
        Slider(value = speed, onValueChange = onSpeed, valueRange = 2f..40f, modifier = Modifier.weight(1f).padding(horizontal = 8.dp), colors = sliderColors)
        Text(t("${speed.toInt()} حرف/ث", "${speed.toInt()} cps"), color = Color(0xFFB99A78), fontSize = 11.sp)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Timer, null, tint = Color(0xFFC9A77D), modifier = Modifier.size(16.dp))
        Text(t("  مؤقت التنفيذ", "  START TIMER"), color = Color(0xFFC9A77D), fontSize = 11.sp, modifier = Modifier.weight(1f))
        Text(if (timerSec == 0) t("بدون", "Off") else t("$timerSec ث", "${timerSec}s"), color = Color(0xFFE8C18D), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        timerPresets.forEach { s ->
            Chip(timerSec == s, { onTimer(s) }) { Text(if (s == 0) t("بدون", "Off") else if (s == 60) t("د", "1m") else "$s", color = Color(0xFFF1E2C8), fontSize = 13.sp) }
        }
    }
    Slider(value = timerSec.toFloat(), onValueChange = { onTimer(it.toInt()) }, valueRange = 0f..120f, colors = sliderColors)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(t("مسح الصفحة قبل التنفيذ", "Clear page before typing"), color = Color(0xFFD9C7A8), fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(checked = clearFirst, onCheckedChange = onClearFirst, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
    Button(onClick = { if (playing) onStop() else onRun() }, enabled = playing || draft.isNotBlank(), modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (playing) Color(0xFF7A3A2B) else Color(0xFF8A5735)), shape = RoundedCornerShape(14.dp)) {
        Icon(if (playing) Icons.Default.Stop else if (timerSec > 0) Icons.Default.Timer else Icons.Default.PlayArrow, null, Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(when {
            countdown != null -> t("إلغاء ($countdown)", "Cancel ($countdown)")
            playing -> t("إيقاف", "Stop")
            timerSec > 0 -> t("تنفيذ بعد $timerSec ث", "Run in ${timerSec}s")
            else -> t("تنفيذ", "Run")
        })
    }
}

@Composable
private fun LampControl(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFFBDB6AA), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
            Text(value, color = Color(0xFFBDB6AA), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
        }
        Slider(value = v, onValueChange = onChange, valueRange = range, steps = steps, colors = SliderDefaults.colors(
            thumbColor = Color(0xFFE9E4DA), activeTrackColor = Color(0x55FFFFFF), inactiveTrackColor = Color(0x33FFFFFF),
            activeTickColor = Color(0x99FFFFFF), inactiveTickColor = Color(0x66FFFFFF)))
    }
}

@Composable
private fun LampPanel(lamp: Lamp, onLamp: (Lamp) -> Unit, arabic: Boolean) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        val level = when { lamp.intensity < .4f -> if (arabic) "منخفض" else "Low"; lamp.intensity < .75f -> if (arabic) "متوسط" else "Medium"; else -> if (arabic) "عالٍ" else "High" }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LampControl("LIGHT", level, lamp.intensity, 0.1f..1f, 8, { onLamp(lamp.copy(on = true, intensity = it)) }, Modifier.weight(1f))
            LampControl("SPREAD", "${lamp.spread.toInt()}°", lamp.spread, 40f..170f, 12, { onLamp(lamp.copy(on = true, spread = it)) }, Modifier.weight(1f))
            LampControl("REACH", "${lamp.reach.toInt()}%", lamp.reach, 60f..400f, 16, { onLamp(lamp.copy(on = true, reach = it)) }, Modifier.weight(1f))
        }
    }
}

@Composable
private fun SettingsPanel(sounds: Boolean, onSounds: (Boolean) -> Unit, arabic: Boolean, onArabic: (Boolean) -> Unit, t: (String, String) -> String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(t("أصوات المفاتيح", "KEY SOUNDS"), color = Color(0xFFE9D6B7), fontWeight = FontWeight.Medium)
            Text(t("نقرة وجرس عند الهامش ونغمة لسطر جديد", "Click, margin bell and return tone"), color = Color(0xFFB99A78), fontSize = 11.sp)
        }
        Switch(checked = sounds, onCheckedChange = onSounds, colors = SwitchDefaults.colors(checkedThumbColor = Color(0xFFF0D6B2), checkedTrackColor = Color(0xFF8A5735)))
    }
    PanelLabel(t("اللغة", "LANGUAGE"))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(arabic, { onArabic(true) }) { Text("العربية", color = Color(0xFFF1E2C8)) }
        Chip(!arabic, { onArabic(false) }) { Text("English", color = Color(0xFFF1E2C8)) }
    }
    Text("TYPEWRITER STUDIO  •  VERSION 1.3", color = Color(0xFF9B7B59), fontSize = 9.sp, letterSpacing = 1.5.sp, modifier = Modifier.padding(top = 14.dp))
}

private fun typeFeedback(old: String, new: String) {
    if (new.length <= old.length) return
    val tone = when {
        new.endsWith("\n") -> ToneGenerator.TONE_PROP_ACK
        new.substringAfterLast('\n').length % BELL_AT == 0 -> ToneGenerator.TONE_PROP_PROMPT
        else -> { typeClick(); return }
    }
    try { ToneGenerator(AudioManager.STREAM_SYSTEM, 40).startTone(tone, 120) } catch (_: Exception) {}
}

private fun typeClick() {
    try { ToneGenerator(AudioManager.STREAM_SYSTEM, 22).startTone(ToneGenerator.TONE_PROP_BEEP, 18) } catch (_: Exception) {}
}

private fun exportPdf(context: Context, n: Note, typefaces: List<Typeface>) {
    try {
        val w = 595; val h = 842; val m = 50
        val doc = PdfDocument()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = typefaces[n.font.coerceIn(0, typefaces.size - 1)]; textSize = fontSizes[1].toFloat(); color = inkColors[n.ink.coerceIn(0, 3)].toArgb()
        }
        val full = applyArabicFace(n.title + "\n\n" + n.body, paint.typeface)
        val layout = StaticLayout.Builder.obtain(full, 0, full.length, paint, w - 2 * m).setLineSpacing(4f, 1f).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
        val pageH = h - 2 * m
        val sigBmp = if (n.sign) BitmapFactory.decodeResource(context.resources, R.drawable.signature) else null
        val sigW = 230f
        val sigH = sigBmp?.let { sigW * it.height / it.width } ?: 0f
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true; colorFilter = PorterDuffColorFilter(inkColors[n.ink.coerceIn(0, 3)].toArgb(), PorterDuff.Mode.SRC_IN) }
        var sigPending = sigBmp != null
        fun drawSig(cv: android.graphics.Canvas, y: Float) { cv.drawBitmap(sigBmp!!, null, RectF((w - sigW) / 2f, y, (w + sigW) / 2f, y + sigH), sigPaint) }
        var line = 0; var pageNo = 1
        while (line < layout.lineCount || pageNo == 1) {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            val c = page.canvas
            c.drawColor(paperColors[n.paper.coerceIn(0, 3)].toArgb())
            val top = layout.getLineTop(line)
            var end = line
            while (end < layout.lineCount && layout.getLineBottom(end) - top <= pageH) end++
            if (end == line) end = line + 1
            c.save(); c.translate(m.toFloat(), m.toFloat() - top); c.clipRect(0f, top.toFloat(), (w - 2 * m).toFloat(), layout.getLineBottom(end - 1).toFloat()); layout.draw(c); c.restore()
            if (end >= layout.lineCount && sigPending) {
                val y = m + (layout.getLineBottom(end - 1) - top) + 28f
                if (y + sigH <= h - m) { drawSig(c, y); sigPending = false }
            }
            doc.finishPage(page)
            line = end; pageNo++
            if (line >= layout.lineCount) break
        }
        if (sigPending) {
            val pg = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create())
            pg.canvas.drawColor(paperColors[n.paper.coerceIn(0, 3)].toArgb())
            drawSig(pg.canvas, m.toFloat())
            doc.finishPage(pg)
        }
        val dir = File(context.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "letter_${n.id}.pdf")
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {}
}

@Composable
fun LibraryScreen(notes: List<Note>, t: (String, String) -> String, onOpen: (Note) -> Unit, onDelete: (Note) -> Unit,
                  lastDeleted: Note?, onUndo: (Note) -> Unit, onExport: (Note) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
        Text(t("صندوق الرسائل", "YOUR LETTER BOX"), color = Color(0xFFE9D6B7), fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        Text(t("${notes.size} رسالة محفوظة", "${notes.size} saved letters"), color = Color(0xFFB99A78), fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 15.dp))
        lastDeleted?.let { d ->
            Row(Modifier.fillMaxWidth().padding(bottom = 10.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF3A2F27)).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(t("تم حذف الرسالة", "Letter deleted"), color = Color(0xFFF1E2C8), modifier = Modifier.weight(1f))
                TextButton(onClick = { onUndo(d) }) { Text(t("تراجع", "UNDO"), color = Color(0xFFE8C18D), fontWeight = FontWeight.Bold) }
            }
        }
        if (notes.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.MarkunreadMailbox, null, tint = Color(0xFF987653), modifier = Modifier.size(52.dp))
                    Text(t("صندوقك ما زال فارغاً", "Your letter box is empty"), color = Color(0xFFE5D2B3), modifier = Modifier.padding(top = 12.dp))
                    Text(t("اكتب رسالة ثم اضغط السهم أعلى الشاشة لحفظها.", "Write a letter, then tap the arrow on top to save it."), color = Color(0xFFB99A78), fontSize = 12.sp)
                }
            }
        } else LazyColumn(verticalArrangement = Arrangement.spacedBy(11.dp), contentPadding = PaddingValues(bottom = 20.dp)) {
            items(notes, key = { it.id }) { note ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF211E1B)).clickable { onOpen(note) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(6.dp)).background(paperColors[note.paper.coerceIn(0, 3)]), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Description, null, tint = Color(0xFF765238), modifier = Modifier.size(24.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(note.title, color = Color(0xFFF1E2C8), fontWeight = FontWeight.Bold, maxLines = 1)
                        Text(note.body.replace('\n', ' '), color = Color(0xFFCAB394), fontSize = 11.sp, maxLines = 2)
                        Text(SimpleDateFormat("dd MMM yyyy · HH:mm", Locale.getDefault()).format(Date(note.date)), color = Color(0xFFAE8D69), fontSize = 9.sp)
                    }
                    IconButton(onClick = { onExport(note) }) { Icon(Icons.Default.PictureAsPdf, null, tint = Color(0xFFD6B99A)) }
                    IconButton(onClick = { onDelete(note) }) { Icon(Icons.Default.DeleteOutline, null, tint = Color(0xFFD6B99A)) }
                }
            }
        }
    }
}

private fun loadNotes(prefs: android.content.SharedPreferences): List<Note> {
    return try {
        val arr = JSONArray(prefs.getString("notes", "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Note(o.getLong("id"), o.getString("title"), o.getString("body"), o.getLong("date"), o.optInt("paper", 0), o.optInt("font", 0), o.optInt("ink", 0), o.optBoolean("sign", false))
        }.sortedByDescending { it.date }
    } catch (_: Exception) { emptyList() }
}

private fun saveNotes(prefs: android.content.SharedPreferences, notes: List<Note>) {
    val arr = JSONArray()
    notes.forEach { n ->
        arr.put(JSONObject().put("id", n.id).put("title", n.title).put("body", n.body).put("date", n.date).put("paper", n.paper).put("font", n.font).put("ink", n.ink).put("sign", n.sign))
    }
    prefs.edit().putString("notes", arr.toString()).apply()
}

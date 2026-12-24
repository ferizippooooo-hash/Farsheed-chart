package com.kingai.chart

import android.content.Intent
import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import com.kingai.chart.engine.AdaptiveRuntimeEngine
import com.kingai.chart.engine.AndroidHardwareProfileProvider
import com.kingai.chart.engine.RuntimeBudget
import com.kingai.chart.engine.ComputeTier
import com.kingai.chart.engine.ChartAnalysisResult
import com.kingai.chart.engine.ChartGuardStatus
import com.kingai.chart.engine.ChartVisionEngine
import com.kingai.chart.engine.PixelImage
import com.kingai.chart.engine.TechnicalMetrics
import com.kingai.chart.engine.TrendBias
import com.kingai.chart.engine.PriceMovementEngine
import com.kingai.chart.engine.PricePathVisionEngine

private const val PREFS = "chartroo_preferences"
private const val KEY_THEME = "theme"
private const val KEY_PROFILE_NAME = "profile_name"
private const val KEY_PROFILE_PHOTO = "profile_photo_uri"
private const val KEY_SOUND_ENABLED = "sound_enabled"
private const val APP_VERSION = "0.8.1"
private const val SUPPORT_EMAIL = "feri.zippooooo@gmail.com"
private const val TELEGRAM_URL = "https://t.me/chartroo"

private enum class AppPage { HOME, ANALYSIS, MARKET_STRUCTURE, EDUCATION, INDICATORS, HISTORY, SETTINGS, CONTACT, PROFILE, ABOUT }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Rtl) { ChartrooApp() } }
    }
}

@Composable
private fun ChartrooApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, 0) }
    var themeName by remember { mutableStateOf(prefs.getString(KEY_THEME, "midnight") ?: "midnight") }
    var profileName by remember { mutableStateOf(prefs.getString(KEY_PROFILE_NAME, "") ?: "") }
    var profilePhotoUri by remember { mutableStateOf(prefs.getString(KEY_PROFILE_PHOTO, null)?.let(Uri::parse)) }
    var soundEnabled by remember { mutableStateOf(prefs.getBoolean(KEY_SOUND_ENABLED, false)) }
    var page by remember { mutableStateOf(AppPage.HOME) }

    BackHandler(enabled = page != AppPage.HOME) { page = AppPage.HOME }

    val palette = when (themeName) {
        "ocean" -> Palette(Color(0xFF061A17), Color(0xFF0D2B25), Color(0xFF36E58D), Color(0xFF8BFFB0), Color(0xFFE9FFF2), Color(0xFF9CC8AE), Color(0xFF22C9B5))
        "violet" -> Palette(Color(0xFF160B25), Color(0xFF26143D), Color(0xFFB45CFF), Color(0xFFFF55C8), Color(0xFFF9F0FF), Color(0xFFC0A8D8), Color(0xFF52DCEB))
        "ember" -> Palette(Color(0xFF19140B), Color(0xFF302718), Color(0xFFFFC247), Color(0xFFFF8B38), Color(0xFFFFF7E8), Color(0xFFD6C39E), Color(0xFFFFDA76))
        else -> Palette(Color(0xFF090F1B), Color(0xFF121D30), Color(0xFF45C8FF), Color(0xFF9B82FF), Color(0xFFF2F7FF), Color(0xFFAAB9CC), Color(0xFF48E0C2))
    }
    val scheme = darkColorScheme(
        primary = palette.accent, secondary = palette.secondary, tertiary = palette.tertiary,
        background = palette.background, surface = palette.surface, surfaceVariant = palette.surface.copy(blue = (palette.surface.blue + 0.06f).coerceAtMost(1f)),
        onBackground = palette.text, onSurface = palette.text, onSurfaceVariant = palette.muted
    )
    val toneGenerator = remember { ToneGenerator(AudioManager.STREAM_SYSTEM, 22) }
    DisposableEffect(Unit) { onDispose { toneGenerator.release() } }
    fun navigate(target: AppPage) {
        if (soundEnabled) runCatching { toneGenerator.startTone(ToneGenerator.TONE_PROP_BEEP, 65) }
        page = target
    }

    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = palette.background) {
            when (page) {
                AppPage.HOME -> HomeScreen(profileName, profilePhotoUri, soundEnabled, { enabled ->
                    soundEnabled = enabled
                    prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
                }, palette, ::navigate)
                AppPage.ANALYSIS -> AnalysisScreen(palette) { navigate(AppPage.HOME) }
                AppPage.MARKET_STRUCTURE -> MarketStructureScreen(palette) { navigate(AppPage.HOME) }
                AppPage.EDUCATION -> EducationScreen(palette) { navigate(AppPage.HOME) }
                AppPage.INDICATORS -> IndicatorsScreen(palette) { navigate(AppPage.HOME) }
                AppPage.SETTINGS -> SettingsScreen(themeName, { selected ->
                    themeName = selected
                    prefs.edit().putString(KEY_THEME, selected).apply()
                }, soundEnabled, { enabled ->
                    soundEnabled = enabled
                    prefs.edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
                }, palette, { navigate(AppPage.HISTORY) }) { navigate(AppPage.HOME) }
                AppPage.HISTORY -> HistoryScreen(palette) { navigate(AppPage.HOME) }
                AppPage.CONTACT -> ContactScreen(palette) { navigate(AppPage.HOME) }
                AppPage.PROFILE -> ProfileScreen(profileName, profilePhotoUri, { name ->
                    profileName = name
                    prefs.edit().putString(KEY_PROFILE_NAME, name).apply()
                }, { uri ->
                    profilePhotoUri = uri
                    prefs.edit().putString(KEY_PROFILE_PHOTO, uri?.toString()).apply()
                }, palette) { navigate(AppPage.HOME) }
                AppPage.ABOUT -> AboutScreen(palette) { navigate(AppPage.HOME) }
            }
        }
    }
}

private data class Palette(
    val background: Color, val surface: Color, val accent: Color, val secondary: Color,
    val text: Color, val muted: Color, val tertiary: Color
)

@Composable
private fun HomeScreen(profileName: String, profilePhotoUri: Uri?, soundEnabled: Boolean, onSoundChange: (Boolean) -> Unit, palette: Palette, navigate: (AppPage) -> Unit) {
    val context = LocalContext.current
    var profileBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(profilePhotoUri) {
        val uri = profilePhotoUri ?: return@LaunchedEffect
        profileBitmap = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(17.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    modifier = Modifier.size(58.dp).clickable { navigate(AppPage.PROFILE) },
                    shape = CircleShape, color = palette.surface,
                    border = BorderStroke(1.5.dp, palette.accent.copy(alpha = .95f))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (profileBitmap != null) {
                            Image(profileBitmap!!.asImageBitmap(), contentDescription = "عکس پروفایل", modifier = Modifier.fillMaxSize().clip(CircleShape), contentScale = ContentScale.Crop)
                        } else {
                            Text(if (profileName.isBlank()) "◎" else profileName.trim().take(1), color = palette.accent, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("CHARTROO", color = palette.text, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, textAlign = TextAlign.End, style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr))
                    Text(if (profileName.isBlank()) "چارت رو ببین، بازار رو بفهم!" else profileName, color = palette.muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFF101B38), palette.surface, palette.secondary.copy(alpha = .30f), palette.accent.copy(alpha = .22f))))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (profileName.isBlank()) "قدرت تحلیل نمودار را کشف کن" else "خوش اومدی، $profileName", color = palette.text, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                            Text("یاد بگیر، بررسی کن و رفتار بازار را بهتر بشناس.", color = palette.muted, fontSize = 13.sp)
                        }
                        ChartMark(palette)
                    }
                    Button(
                        onClick = { navigate(AppPage.ANALYSIS) },
                        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = Color(0xFF04101D)),
                        shape = RoundedCornerShape(15.dp), modifier = Modifier.fillMaxWidth()
                    ) { Text("▥   شروع بررسی نمودار", fontWeight = FontWeight.Bold) }
                }
            }

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("دسترسی سریع", color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text("CHARTROO  •  $APP_VERSION", color = palette.muted, fontSize = 10.sp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    NeonIconTile("chart", "بررسی نمودار", "انتخاب تصویر", palette.accent, Modifier.weight(1f)) { navigate(AppPage.ANALYSIS) }
                    NeonIconTile("learn", "مرکز آموزش", "درس‌های بازار", palette.secondary, Modifier.weight(1f)) { navigate(AppPage.EDUCATION) }
                    NeonIconTile("indicators", "شناخت اندیکاتورها", "ابزارهای تحلیل", Color(0xFFFFA83D), Modifier.weight(1f)) { navigate(AppPage.INDICATORS) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    NeonIconTile("structure", "ساختار بازار", "ساختار و موج‌ها", Color(0xFF27D99A), Modifier.weight(1f)) { navigate(AppPage.MARKET_STRUCTURE) }
                    NeonIconTile("profile", "پروفایل", "حساب کاربری", Color(0xFF4D9DFF), Modifier.weight(1f)) { navigate(AppPage.PROFILE) }
                    NeonIconTile("settings", "تنظیمات", "شخصی‌سازی", Color(0xFF9C7BFF), Modifier.weight(1f)) { navigate(AppPage.SETTINGS) }
                }
            }

            Surface(Modifier.fillMaxWidth().clickable { navigate(AppPage.CONTACT) }, shape = RoundedCornerShape(18.dp), color = palette.surface, border = BorderStroke(1.dp, palette.accent.copy(alpha = .25f))) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ContactGlyph("mail", Color(0xFF35BFFF))
                        ContactGlyph("telegram", Color(0xFF28A8E9))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("همیشه در ارتباط", color = palette.text, fontWeight = FontWeight.Bold)
                        Text("ایمیل پشتیبانی و کانال تلگرام", color = palette.muted, fontSize = 12.sp)
                    }
                }
            }
            Text("ابزاری برای یادگیری و درک بهتر نمودارها", color = palette.muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 4.dp))
        }
        NavigationBar(
            containerColor = palette.surface,
            contentColor = palette.text,
            tonalElevation = 0.dp
        ) {
            NavigationBarItem(
                selected = true,
                onClick = { navigate(AppPage.HOME) },
                icon = { ChartrooNavIcon("home", palette.accent, true) },
                label = { Text("خانه", fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = palette.accent,
                    selectedTextColor = palette.accent,
                    indicatorColor = palette.accent.copy(alpha = .13f),
                    unselectedIconColor = palette.muted,
                    unselectedTextColor = palette.muted
                )
            )
            NavigationBarItem(
                selected = false,
                onClick = { navigate(AppPage.EDUCATION) },
                icon = { ChartrooNavIcon("education", palette.secondary, false) },
                label = { Text("آموزش", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(unselectedIconColor = palette.muted, unselectedTextColor = palette.muted)
            )
            NavigationBarItem(
                selected = false,
                onClick = { navigate(AppPage.MARKET_STRUCTURE) },
                icon = { ChartrooNavIcon("structure", palette.tertiary, false) },
                label = { Text("ساختار بازار", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(unselectedIconColor = palette.muted, unselectedTextColor = palette.muted)
            )
            NavigationBarItem(
                selected = false,
                onClick = { navigate(AppPage.PROFILE) },
                icon = { ChartrooNavIcon("profile", palette.secondary, false) },
                label = { Text("پروفایل", fontSize = 11.sp, fontWeight = FontWeight.Medium) },
                colors = NavigationBarItemDefaults.colors(unselectedIconColor = palette.muted, unselectedTextColor = palette.muted)
            )
        }
    }
}

@Composable
private fun ChartrooNavIcon(kind: String, tint: Color, selected: Boolean) {
    Canvas(Modifier.size(27.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 2.15.dp.toPx()
        val c = tint.copy(alpha = if (selected) 1f else .88f)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(c, androidx.compose.ui.geometry.Offset(x1 * w, y1 * h), androidx.compose.ui.geometry.Offset(x2 * w, y2 * h), stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        }
        fun circle(x: Float, y: Float, r: Float) {
            drawCircle(c, r * w, androidx.compose.ui.geometry.Offset(x * w, y * h), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        }
        when (kind) {
            "home" -> {
                val roof = androidx.compose.ui.graphics.Path().apply {
                    moveTo(.12f * w, .46f * h); lineTo(.50f * w, .13f * h); lineTo(.88f * w, .46f * h)
                }
                drawPath(roof, c, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                line(.22f, .43f, .22f, .86f); line(.78f, .43f, .78f, .86f); line(.22f, .86f, .78f, .86f)
                line(.43f, .86f, .43f, .62f); line(.43f, .62f, .57f, .62f); line(.57f, .62f, .57f, .86f)
            }
            "education" -> {
                val left = androidx.compose.ui.graphics.Path().apply {
                    moveTo(.49f * w, .25f * h); cubicTo(.36f*w,.15f*h,.20f*w,.17f*h,.12f*w,.22f*h); lineTo(.12f*w,.79f*h); cubicTo(.25f*w,.72f*h,.39f*w,.75f*h,.49f*w,.84f*h); close()
                }
                val right = androidx.compose.ui.graphics.Path().apply {
                    moveTo(.51f*w,.25f*h); cubicTo(.64f*w,.15f*h,.80f*w,.17f*h,.88f*w,.22f*h); lineTo(.88f*w,.79f*h); cubicTo(.75f*w,.72f*h,.61f*w,.75f*h,.51f*w,.84f*h); close()
                }
                drawPath(left, c, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawPath(right, c, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                line(.50f,.25f,.50f,.84f)
            }
            "history" -> {
                circle(.50f,.52f,.35f); line(.50f,.52f,.50f,.31f); line(.50f,.52f,.68f,.61f)
                line(.18f,.25f,.18f,.43f); line(.18f,.25f,.36f,.25f)
            }
            "structure" -> {
                line(.12f,.82f,.88f,.82f); line(.12f,.18f,.12f,.82f)
                line(.18f,.68f,.34f,.48f); line(.34f,.48f,.49f,.59f); line(.49f,.59f,.67f,.28f); line(.67f,.28f,.84f,.39f)
                circle(.34f,.48f,.045f); circle(.67f,.28f,.045f)
            }
            "profile" -> {
                circle(.50f,.31f,.16f)
                val shoulders = androidx.compose.ui.graphics.Path().apply {
                    moveTo(.19f*w,.86f*h); cubicTo(.20f*w,.66f*h,.34f*w,.57f*h,.50f*w,.57f*h); cubicTo(.66f*w,.57f*h,.80f*w,.66f*h,.81f*w,.86f*h)
                }
                drawPath(shoulders, c, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
        }
    }
}

@Composable
private fun ChartMark(palette: Palette) {
    Box(Modifier.size(104.dp).clip(CircleShape).background(Brush.radialGradient(listOf(palette.accent.copy(alpha = .30f), palette.secondary.copy(alpha = .10f), Color.Transparent))).border(1.5.dp, palette.accent.copy(alpha = .65f), CircleShape), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text("✧", color = palette.accent, fontSize = 27.sp, fontWeight = FontWeight.Black)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.Bottom) {
                Box(Modifier.width(12.dp).height(29.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF25D78B)))
                Box(Modifier.width(12.dp).height(43.dp).clip(RoundedCornerShape(4.dp)).background(palette.accent))
                Box(Modifier.width(12.dp).height(35.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFFFF596D)))
                Box(Modifier.width(12.dp).height(52.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF25D78B)))
            }
        }
    }
}

@Composable
private fun ContactGlyph(kind: String, color: Color) {
    Box(
        Modifier.size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.linearGradient(listOf(color.copy(alpha = .34f), color.copy(alpha = .10f))))
            .border(1.dp, color.copy(alpha = .68f), RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(25.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 2.1.dp.toPx()
            if (kind == "mail") {
                drawRoundRect(
                    color = color,
                    topLeft = androidx.compose.ui.geometry.Offset(.10f * w, .20f * h),
                    size = androidx.compose.ui.geometry.Size(.80f * w, .60f * h),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(.10f * w, .10f * w),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
                )
                val flap = androidx.compose.ui.graphics.Path().apply {
                    moveTo(.14f * w, .27f * h)
                    lineTo(.50f * w, .55f * h)
                    lineTo(.86f * w, .27f * h)
                }
                drawPath(flap, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            } else {
                val plane = androidx.compose.ui.graphics.Path().apply {
                    moveTo(.06f * w, .43f * h)
                    lineTo(.93f * w, .08f * h)
                    lineTo(.72f * w, .91f * h)
                    lineTo(.51f * w, .61f * h)
                    lineTo(.31f * w, .78f * h)
                    lineTo(.36f * w, .54f * h)
                    close()
                }
                drawPath(plane, color)
                drawLine(color.copy(alpha = .78f), androidx.compose.ui.geometry.Offset(.36f * w, .54f * h), androidx.compose.ui.geometry.Offset(.70f * w, .36f * h), stroke * .72f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun NeonIconTile(kind: String, title: String, subtitle: String, color: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(modifier.clickable(onClick = onClick), shape = RoundedCornerShape(19.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, color.copy(alpha = .55f)), shadowElevation = 6.dp) {
        Column(Modifier.padding(vertical = 13.dp, horizontal = 5.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(54.dp).clip(RoundedCornerShape(17.dp)).background(Brush.linearGradient(listOf(color.copy(alpha = .48f), color.copy(alpha = .22f), color.copy(alpha = .12f)))).border(1.dp, color.copy(alpha = .72f), RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(31.dp)) {
                    val w = size.width; val h = size.height
                    val stroke = 2.5.dp.toPx()
                    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, androidx.compose.ui.geometry.Offset(x1*w,y1*h), androidx.compose.ui.geometry.Offset(x2*w,y2*h), stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    fun circle(x: Float, y: Float, r: Float, fill: Boolean = false) = drawCircle(color, r*w, androidx.compose.ui.geometry.Offset(x*w,y*h), style = if (fill) androidx.compose.ui.graphics.drawscope.Fill else androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                    when (kind) {
                        "chart" -> { line(.18f,.82f,.18f,.18f); line(.18f,.82f,.84f,.82f); line(.30f,.65f,.30f,.43f); line(.48f,.58f,.48f,.25f); line(.66f,.48f,.66f,.34f); line(.30f,.54f,.30f,.64f); line(.48f,.36f,.48f,.58f); line(.66f,.39f,.66f,.48f) }
                        "learn" -> { circle(.5f,.5f,.34f); line(.5f,.18f,.5f,.82f); line(.18f,.5f,.82f,.5f); line(.28f,.28f,.72f,.72f); line(.72f,.28f,.28f,.72f) }
                        "indicators" -> { line(.15f,.78f,.85f,.78f); line(.22f,.72f,.22f,.25f); line(.48f,.72f,.48f,.12f); line(.74f,.72f,.74f,.38f); line(.12f,.25f,.32f,.25f); line(.38f,.12f,.58f,.12f); line(.64f,.38f,.84f,.38f) }
                        "history" -> { circle(.5f,.5f,.36f); line(.5f,.5f,.5f,.27f); line(.5f,.5f,.69f,.59f); line(.18f,.22f,.31f,.22f) }
                        "profile" -> { circle(.5f,.30f,.16f); line(.22f,.86f,.22f,.72f); line(.22f,.72f,.36f,.60f); line(.36f,.60f,.64f,.60f); line(.64f,.60f,.78f,.72f); line(.78f,.72f,.78f,.86f); line(.22f,.86f,.78f,.86f) }
                        else -> { circle(.5f,.5f,.18f); circle(.5f,.5f,.39f); line(.5f,.04f,.5f,.19f); line(.5f,.81f,.5f,.96f); line(.04f,.5f,.19f,.5f); line(.81f,.5f,.96f,.5f); line(.18f,.18f,.29f,.29f); line(.71f,.71f,.82f,.82f); line(.18f,.82f,.29f,.71f); line(.71f,.29f,.82f,.18f) }
                    }
                }
            }
            Text(title, color = MaterialTheme.colorScheme.onSurface, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp, maxLines = 1)
        }
    }
}

@Composable
private fun PageFrame(title: String, palette: Palette, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text("بازگشت") }
            Spacer(Modifier.width(8.dp))
            Text(title, color = palette.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = palette.accent.copy(alpha = .25f))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

@Composable
private fun SectionCard(title: String, detail: String, palette: Palette, accent: Color = palette.accent) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = palette.surface, border = BorderStroke(1.dp, accent.copy(alpha = .25f))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(detail, color = palette.muted, fontSize = 14.sp)
        }
    }
}

private data class ChartTimeframe(val label: String, val minutes: Int)

private val CHART_TIMEFRAMES = listOf(
    ChartTimeframe("1m", 1),
    ChartTimeframe("3m", 3),
    ChartTimeframe("5m", 5),
    ChartTimeframe("15m", 15),
    ChartTimeframe("30m", 30),
    ChartTimeframe("45m", 45),
    ChartTimeframe("1h", 60),
    ChartTimeframe("2h", 120),
    ChartTimeframe("3h", 180),
    ChartTimeframe("4h", 240),
    ChartTimeframe("6h", 360),
    ChartTimeframe("12h", 720),
    ChartTimeframe("1D", 1440),
    ChartTimeframe("1W", 10080),
    ChartTimeframe("1M", 43200)
)

@Composable
private fun ChartTimeframePicker(
    selected: String?,
    onSelected: (String) -> Unit,
    minimumMinutes: Int,
    minimumLabel: String,
    palette: Palette
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedOption = CHART_TIMEFRAMES.firstOrNull { it.label == selected }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(selectedOption?.let { "تایم‌فریم تصویر: ${it.label}" } ?: "انتخاب تایم‌فریم تصویر")
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            CHART_TIMEFRAMES.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            if (option.minutes < minimumMinutes) "${option.label} — خارج از محدوده"
                            else option.label
                        )
                    },
                    onClick = {
                        onSelected(option.label)
                        expanded = false
                    }
                )
            }
        }
        Text(
            selectedOption?.let {
                if (it.minutes < minimumMinutes) {
                    "این بخش فقط از تایم‌فریم $minimumLabel به بالا پشتیبانی می‌کند. استفاده از نتیجه خارج از این محدوده بر عهده کاربر است."
                } else {
                    "تایم‌فریم را مطابق نوشته واضح روی تصویر انتخاب کن؛ بررسی تطابق آن بر عهده خودت است و مسئولیت انتخاب اشتباه با کاربر خواهد بود."
                }
            } ?: "تایم‌فریم را از روی نوشته نمودار انتخاب کن؛ اگر مشخص یا خوانا نیست، تصویر دیگری بفرست. برنامه حدس نمی‌زند و انتخاب با کاربر است.",
            color = if (selectedOption != null && selectedOption.minutes < minimumMinutes) palette.secondary else palette.muted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun AnalysisScreen(palette: Palette, onBack: () -> Unit) {
    val context = LocalContext.current
    val hardwareSnapshot = remember(context) { AndroidHardwareProfileProvider.read(context) }
    val runtimeBudget = remember(hardwareSnapshot) { AdaptiveRuntimeEngine.select(hardwareSnapshot) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedTimeframe by remember { mutableStateOf<String?>(null) }
    val selectedTimeframeMinutes = CHART_TIMEFRAMES.firstOrNull { it.label == selectedTimeframe }?.minutes ?: 0
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var result by remember { mutableStateOf<ChartAnalysisResult?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var showFullScreen by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("یک تصویر واضح از نمودار کندلی انتخاب کن. ابتدا اعتبار تصویر بررسی می‌شود.") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            result = null
            bitmap = null
            status = "تصویر دریافت شد؛ در حال بررسی ساختار تصویر و کندل‌ها هستیم..."
        }
    }

    LaunchedEffect(selectedUri, selectedTimeframe) {
        val uri = selectedUri ?: return@LaunchedEffect
        if (selectedTimeframeMinutes < 15) {
            result = null
            isAnalyzing = false
            status = "برای تحلیل روند، تصویر باید حداقل تایم‌فریم ۱۵ دقیقه داشته باشد."
            return@LaunchedEffect
        }
        isAnalyzing = true
        result = null
        bitmap = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                decodeImageForAnalysis(context, uri, runtimeBudget.maxImageDimension)
            }
            if (loaded == null) {
                status = "فایل تصویر خوانده نشد. یک تصویر دیگر انتخاب کن."
            } else {
                bitmap = loaded
                val analysis = withContext(Dispatchers.Default) {
                    val pixels = IntArray(loaded.width * loaded.height)
                    loaded.getPixels(pixels, 0, loaded.width, 0, 0, loaded.width, loaded.height)
                    ChartVisionEngine.analyze(PixelImage(loaded.width, loaded.height, pixels))
                }
                result = analysis
                status = if (analysis.guard.accepted) {
                    "بررسی تصویر در حالت ${runtimeTierLabel(runtimeBudget.tier)} انجام شد؛ جزئیات استخراج‌شده در ادامه آمده است."
                } else {
                    "تصویر از مرحله اعتبارسنجی عبور نکرد؛ برای جلوگیری از تحلیل اشتباه، گزارش فنی تولید نشد."
                }
            }
        } catch (_: OutOfMemoryError) {
            bitmap = null
            result = null
            status = "این تصویر برای حافظه دستگاه بزرگ است. تصویر را از نمودار با وضوح پایین‌تر ذخیره و دوباره انتخاب کن."
        } catch (_: Exception) {
            bitmap = null
            result = null
            status = "در پردازش تصویر خطایی رخ داد. تصویر دیگری انتخاب کن."
        } finally {
            isAnalyzing = false
        }
    }

    PageFrame("بررسی و تحلیل نمودار", palette, onBack) {
        SectionCard(
            "تنظیم هوشمند توان پردازش",
            "${runtimeTierLabel(runtimeBudget.tier)} — ${runtimeBudget.reason} حداکثر ضلع تصویر: ${runtimeBudget.maxImageDimension} پیکسل.",
            palette,
            palette.tertiary
        )
        SectionCard(
            "بررسی اعتبار تصویر",
            "ابتدا بررسی می‌کنیم تصویر برای تحلیل نمودار مناسب و خواناست. اگر اطلاعات کافی نباشد، از ارائه نتیجه نامطمئن خودداری می‌کنیم.",
            palette
        )
        ChartTimeframePicker(
            selected = selectedTimeframe,
            onSelected = { selectedTimeframe = it },
            minimumMinutes = 15,
            minimumLabel = "۱۵ دقیقه",
            palette = palette
        )
        Button(
            onClick = { picker.launch(arrayOf("image/*")) },
            enabled = selectedTimeframeMinutes >= 15,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) { Text("انتخاب تصویر از گالری") }

        if (isAnalyzing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
            Text("در حال استخراج کندل‌ها و محاسبه شاخص‌ها...", color = palette.muted, fontSize = 12.sp)
        }

        bitmap?.let {
            Image(
                bitmap = it.asImageBitmap(),
                contentDescription = "تصویر انتخاب‌شده برای بررسی",
                modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).clip(RoundedCornerShape(16.dp))
                    .clickable { showFullScreen = true },
                contentScale = ContentScale.Fit
            )
            Text("ابعاد پردازش: ${it.width} × ${it.height} پیکسل", color = palette.muted, fontSize = 11.sp)
        }

        if (showFullScreen) {
            bitmap?.let { ZoomableImageDialog(it) { showFullScreen = false } }
        }

        result?.let { report ->
            GuardResultCard(report, palette)
            report.metrics?.let { metrics ->
                TechnicalReport(metrics, palette)
            }
        }

        Text(status, color = palette.muted, fontSize = 12.sp)
        SectionCard(
            "شرایط تصویر برای تحلیل روند",
            "برای این بخش حداقل تایم‌فریم ۱۵ دقیقه است. تایم‌فریم را مطابق نوشته واضح روی نمودار انتخاب کن. این بخش روند و رفتار قابل مشاهده را بررسی می‌کند و سیگنال معاملاتی صادر نمی‌کند.",
            palette,
            palette.secondary
        )
    }
}

private fun runtimeTierLabel(tier: com.kingai.chart.engine.ComputeTier): String = when (tier) {
    com.kingai.chart.engine.ComputeTier.LITE -> "حالت سبک"
    com.kingai.chart.engine.ComputeTier.BALANCED -> "حالت متعادل"
    com.kingai.chart.engine.ComputeTier.HIGH -> "حالت پیشرفته"
}

private fun decodeImageForAnalysis(
    context: android.content.Context,
    uri: Uri,
    maxDimension: Int
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val safeMaxDimension = maxDimension.coerceIn(640, 1920)
    var sampleSize = 1
    // Decode at up to 2x the target edge, then resize exactly to the device budget.
    // This avoids throwing away half the candle detail on common 1536px chart captures.
    while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > safeMaxDimension * 2) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = false
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null
    val largest = max(decoded.width, decoded.height)
    if (largest <= safeMaxDimension) return decoded

    val scale = safeMaxDimension.toFloat() / largest.toFloat()
    val scaled = Bitmap.createScaledBitmap(
        decoded,
        (decoded.width * scale).toInt().coerceAtLeast(1),
        (decoded.height * scale).toInt().coerceAtLeast(1),
        true
    )
    if (scaled !== decoded) decoded.recycle()
    return scaled
}

private fun decodeImageForExport(
    context: android.content.Context,
    uri: Uri,
    maxDimension: Int = 2048
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sampleSize = 1
    while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > maxDimension * 2) {
        sampleSize *= 2
    }
    val options = BitmapFactory.Options().apply {
        inJustDecodeBounds = false
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null
    val largest = max(decoded.width, decoded.height)
    if (largest <= maxDimension) return decoded

    val scale = maxDimension.toFloat() / largest.toFloat()
    val scaled = Bitmap.createScaledBitmap(
        decoded,
        (decoded.width * scale).toInt().coerceAtLeast(1),
        (decoded.height * scale).toInt().coerceAtLeast(1),
        true
    )
    if (scaled !== decoded) decoded.recycle()
    return scaled
}

private fun renderMarketStructureBitmap(
    source: Bitmap,
    report: PriceMovementEngine.Result,
    analysisWidth: Int,
    analysisHeight: Int
): Bitmap {
    val output = source.copy(Bitmap.Config.ARGB_8888, true)
        ?: throw IOException("Could not create annotated bitmap")
    val canvas = AndroidCanvas(output)
    val sx = source.width.toFloat() / analysisWidth.toFloat()
    val sy = source.height.toFloat() / analysisHeight.toFloat()
    val scale = (sx + sy) / 2f

    val zoneFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    val zoneLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1.4f, 1.4f * scale)
    }
    report.zones.forEach { zone ->
        val tint = if (zone.type == PriceMovementEngine.ZoneType.SUPPORT) {
            android.graphics.Color.rgb(53, 217, 154)
        } else {
            android.graphics.Color.rgb(255, 182, 77)
        }
        zoneFill.color = (0x22000000 or (tint and 0x00FFFFFF))
        zoneLine.color = (0xCC000000.toInt() or (tint and 0x00FFFFFF))
        val left = zone.firstTouchX * sx
        val right = zone.endX * sx
        val top = zone.topY.toFloat() * sy
        val bottom = zone.bottomY.toFloat() * sy
        canvas.drawRect(RectF(left, top, right, bottom), zoneFill)
        canvas.drawLine(left, zone.centerY.toFloat() * sy, right, zone.centerY.toFloat() * sy, zoneLine)
    }

    val pathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xB848E0C2.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = max(1.35f, 1.35f * scale)
    }
    report.path.zipWithNext().forEach { (first, second) ->
        canvas.drawLine(
            first.x * sx, first.y.toFloat() * sy,
            second.x * sx, second.y.toFloat() * sy, pathPaint
        )
    }

    report.lines.forEach { line ->
        val color = if (line.direction == PriceMovementEngine.Direction.UP) {
            0xFF25E0A0.toInt()
        } else {
            0xFFFF657A.toInt()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = (if (line.isMajor) 3.2f else 2f) * scale
        }
        canvas.drawLine(
            line.x1 * sx, line.y1.toFloat() * sy,
            line.x2 * sx, line.y2.toFloat() * sy, paint
        )
    }

    report.markers.forEach { marker ->
        val color = if (marker.type == PricePathVisionEngine.PivotType.HIGH) {
            0xFFFFB64D.toInt()
        } else {
            0xFF43D9FF.toInt()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
        canvas.drawCircle(
            marker.x * sx, marker.y.toFloat() * sy,
            (if (marker.isMajor) 5f else 3.5f) * scale, paint
        )
    }

    report.events.forEach { event ->
        val color = if (event.direction == PriceMovementEngine.Direction.UP) {
            0xFF25E0A0.toInt()
        } else {
            0xFFFF657A.toInt()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * scale
        }
        canvas.drawLine(
            event.brokenSwingX * sx, event.brokenLevelY.toFloat() * sy,
            event.x * sx, event.brokenLevelY.toFloat() * sy, paint
        )
    }
    return output
}

private fun saveBitmapToGallery(context: android.content.Context, bitmap: Bitmap): Uri {
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "CHARTROO_${System.currentTimeMillis()}.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/CHARTROO")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("Could not create gallery entry")
    try {
        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IOException("Could not open gallery output stream")
        stream.use {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) {
                throw IOException("Could not encode annotated chart")
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val completed = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, completed, null, null)
        }
        return uri
    } catch (error: Exception) {
        context.contentResolver.delete(uri, null, null)
        throw error
    }
}

@Composable
private fun ZoomableImageDialog(bitmap: Bitmap, onDismiss: () -> Unit) {
    var scale by remember(bitmap) { mutableFloatStateOf(1f) }
    var offset by remember(bitmap) { mutableStateOf(Offset.Zero) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "تصویر بزرگ‌شده نمودار",
                modifier = Modifier.fillMaxSize()
                    .pointerInput(bitmap) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale <= 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                contentScale = ContentScale.Fit
            )
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
            ) { Text("بستن", color = Color.White) }
            Text(
                "بزرگ‌نمایی با دو انگشت و جابه‌جایی با کشیدن تصویر",
                color = Color.White.copy(alpha = 0.75f),
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp)
            )
        }
    }
}

@Composable
private fun GuardResultCard(report: ChartAnalysisResult, palette: Palette) {
    val guard = report.guard
    val accepted = guard.status == ChartGuardStatus.ACCEPTED
    val accent = if (accepted) Color(0xFF32D69A) else Color(0xFFFF7A83)
    val heading = when (guard.status) {
        ChartGuardStatus.ACCEPTED -> "نمودار کندلی شناسایی شد"
        ChartGuardStatus.REJECTED_NOT_CHART -> "تصویر به‌عنوان نمودار تأیید نشد"
        ChartGuardStatus.REJECTED_LOW_QUALITY -> "کیفیت تصویر کافی نیست"
        ChartGuardStatus.UNSUPPORTED_CANDLE_STYLE -> "ساختار کندل‌ها قابل تحلیل مطمئن نیست"
    }
    SectionCard(heading, guard.reason, palette, accent)
    SectionCard(
        "کیفیت تصویر و تشخیص کندل",
        "خوانایی تخمینی تصویر: ${guard.qualityScore} از ۱۰۰  •  امتیاز هندسی تشخیص کندل: ${guard.candleDetectionScore} از ۱۰۰  •  ${guard.detectedCandleCount} کندل  •  سبز: ${guard.bullishCandles}  •  قرمز: ${guard.bearishCandles}  •  جهت نامشخص: ${guard.neutralCandles}\nاین امتیازها شاخص فنی تخمینی هستند، نه احتمال صحت تحلیل.",
        palette,
        accent
    )
}

@Composable
private fun TechnicalReport(metrics: TechnicalMetrics, palette: Palette) {
    val biasColor = when (metrics.bias) {
        TrendBias.BULLISH -> Color(0xFF35D99A)
        TrendBias.BEARISH -> Color(0xFFFF6B78)
        TrendBias.NEUTRAL -> palette.tertiary
    }
    val rsiText = metrics.rsi14?.let { String.format(Locale.US, "%.1f", it) } ?: "داده کافی نیست"
    val adxText = metrics.adx14?.let {
        val plus = metrics.plusDi14?.let { value -> String.format(Locale.US, "%.1f", value) } ?: "—"
        val minus = metrics.minusDi14?.let { value -> String.format(Locale.US, "%.1f", value) } ?: "—"
        "${String.format(Locale.US, "%.1f", it)}  |  +DI: $plus  |  -DI: $minus"
    } ?: "برای محاسبه ADX کندل‌های بیشتری لازم است"
    val atrText = metrics.relativeAtrPercent?.let { String.format(Locale.US, "%.1f%%", it) } ?: "داده کافی نیست"

    SectionCard("برداشت کلی بازار", metrics.explanation, palette, biasColor)
    SectionCard("ساختار بازار", "${metrics.structureLabel}\n${metrics.structureDetail}", palette, palette.secondary)
    SectionCard("هم‌جهتی میانگین‌ها", metrics.movingAverageLabel, palette, palette.accent)
    SectionCard("RSI (۱۴) استخراج‌شده", "$rsiText\n${metrics.momentumLabel}", palette, palette.accent)
    SectionCard("DMI / ADX (۱۴)", "$adxText\nADX قدرت روند را می‌سنجد؛ جهت از مقایسه +DI و -DI برداشت می‌شود.", palette, palette.secondary)
    SectionCard("نوسان تصویری", "$atrText از ارتفاع محدوده قابل مشاهده نمودار\n${metrics.volatilityLabel}", palette, palette.tertiary)
    SectionCard("جایگاه در دامنه اخیر", metrics.rangePositionLabel, palette, palette.secondary)
    SectionCard("شکست، بازآزمایی و سایه‌ها", metrics.breakoutLabel, palette, palette.accent)
    SectionCard("محدودیت‌های تحلیل", metrics.limitations.joinToString(separator = "\n• ", prefix = "• "), palette, Color(0xFFFFB45C))
    SectionCard(
        "تفسیر امتیاز",
        "امتیاز همگرایی شواهد: ${metrics.biasScore} از ۱۰۰. این امتیاز احتمال برد یا احتمال درست‌بودن جهت نیست؛ فقط میزان هم‌جهتی چند ویژگی استخراج‌شده از تصویر را نشان می‌دهد.",
        palette,
        palette.secondary
    )
}


@Composable
private fun MarketStructureScreen(palette: Palette, onBack: () -> Unit) {
    val context = LocalContext.current
    val hardware = remember(context) { AndroidHardwareProfileProvider.read(context) }
    val budget = remember(hardware) { AdaptiveRuntimeEngine.select(hardware) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var selectedTimeframe by remember { mutableStateOf<String?>(null) }
    val selectedTimeframeMinutes = CHART_TIMEFRAMES.firstOrNull { it.label == selectedTimeframe }?.minutes ?: 0
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var analysis by remember { mutableStateOf<PriceMovementEngine.Result?>(null) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var showFullScreen by remember { mutableStateOf(false) }
    var zoomBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("یک تصویر واضح از نمودار انتخاب کن تا ساختار بازار بررسی شود.") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            bitmap = null
            analysis = null
            status = "تصویر دریافت شد؛ در حال بررسی ساختار بازار..."
        }
    }

    LaunchedEffect(selectedUri, selectedTimeframe) {
        val uri = selectedUri ?: return@LaunchedEffect
        if (selectedTimeframeMinutes < 30) {
            analysis = null
            isAnalyzing = false
            status = "برای تشخیص ساختار بازار، تصویر باید حداقل تایم‌فریم ۳۰ دقیقه داشته باشد."
            return@LaunchedEffect
        }
        isAnalyzing = true
        bitmap = null
        analysis = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                decodeImageForAnalysis(context, uri, budget.maxImageDimension)
            }
            if (loaded == null) {
                status = "خواندن تصویر ممکن نشد؛ تصویر دیگری انتخاب کن."
            } else {
                val pixels = withContext(Dispatchers.Default) {
                    IntArray(loaded.width * loaded.height).also {
                        loaded.getPixels(it, 0, loaded.width, 0, 0, loaded.width, loaded.height)
                    }
                }
                val result = withContext(Dispatchers.Default) {
                    PriceMovementEngine.analyze(PixelImage(loaded.width, loaded.height, pixels))
                }
                bitmap = loaded
                analysis = result
                status = if (result.accepted) {
                    "بررسی ساختار انجام شد. نشانه‌ها و نواحی روی تصویر اصلی مشخص شده‌اند."
                } else {
                    result.reason
                }
            }
        } catch (_: OutOfMemoryError) {
            bitmap = null
            analysis = null
            status = "حافظه کافی برای این تصویر وجود ندارد؛ تصویر را با ضلع کوچک‌تر انتخاب کن."
        } catch (_: Exception) {
            bitmap = null
            analysis = null
            status = "در استخراج مسیر قیمت خطایی رخ داد؛ تصویر دیگری را امتحان کن."
        } finally {
            isAnalyzing = false
        }
    }

    PageFrame("ساختار بازار", palette, onBack) {
        SectionCard(
            "راهنمای بخش ساختار بازار",
            "تصویر نمودار را ارسال کن تا سقف‌ها، کف‌ها، نواحی حمایت و مقاومت و تغییرات ساختار بررسی شوند. نمودارهای کندلی و خطی قابل بررسی‌اند؛ تصاویر شلوغ یا کم‌وضوح ممکن است نتیجه قابل اتکا ندهند.",
            palette
        )
        ChartTimeframePicker(
            selected = selectedTimeframe,
            onSelected = { selectedTimeframe = it },
            minimumMinutes = 30,
            minimumLabel = "۳۰ دقیقه",
            palette = palette
        )
        Button(
            onClick = { picker.launch(arrayOf("image/*")) },
            enabled = selectedTimeframeMinutes >= 30,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp)
        ) { Text("انتخاب تصویر برای تحلیل ساختار") }

        if (isAnalyzing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = palette.accent)
            Text("در حال بررسی ساختار بازار...", color = palette.muted, fontSize = 12.sp)
        }

        val image = bitmap
        val report = analysis
        if (image != null) {
            Box(
                Modifier.fillMaxWidth()
                    .aspectRatio(image.width.toFloat() / image.height.toFloat())
                    .clip(RoundedCornerShape(14.dp))
                    .clickable {
                        zoomBitmap = if (report != null && report.accepted) {
                            try {
                                renderMarketStructureBitmap(image, report, image.width, image.height)
                            } catch (_: OutOfMemoryError) {
                                image
                            }
                        } else image
                        showFullScreen = true
                    }
            ) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = "تصویر اصلی نمودار",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.FillBounds
                )
                if (report != null && report.accepted) {
                    Canvas(Modifier.fillMaxSize()) {
                        val sx = size.width / image.width.toFloat()
                        val sy = size.height / image.height.toFloat()

                        // Repeated swing reactions are shown as bands, not razor-thin levels.
                        report.zones.forEach { zone ->
                            val tint = if (zone.type == PriceMovementEngine.ZoneType.SUPPORT) {
                                Color(0xFF35D99A)
                            } else {
                                Color(0xFFFFB64D)
                            }
                            val startX = zone.firstTouchX * sx
                            val topY = zone.topY.toFloat() * sy
                            val bottomY = zone.bottomY.toFloat() * sy
                            drawRect(
                                color = tint.copy(alpha = 0.12f),
                                topLeft = androidx.compose.ui.geometry.Offset(startX, topY),
                                size = androidx.compose.ui.geometry.Size(
                                    (zone.endX * sx - startX).coerceAtLeast(0f),
                                    (bottomY - topY).coerceAtLeast(1f)
                                )
                            )
                            drawLine(
                                color = tint.copy(alpha = 0.78f),
                                start = androidx.compose.ui.geometry.Offset(startX, zone.centerY.toFloat() * sy),
                                end = androidx.compose.ui.geometry.Offset(zone.endX * sx, zone.centerY.toFloat() * sy),
                                strokeWidth = 1.4.dp.toPx()
                            )
                        }

                        // Show the recovered price trace itself, not only the simplified swing connectors.
                        report.path.zipWithNext().forEach { (first, second) ->
                            drawLine(
                                color = palette.secondary.copy(alpha = 0.72f),
                                start = androidx.compose.ui.geometry.Offset(first.x * sx, first.y.toFloat() * sy),
                                end = androidx.compose.ui.geometry.Offset(second.x * sx, second.y.toFloat() * sy),
                                strokeWidth = 1.35.dp.toPx()
                            )
                        }

                        report.lines.forEach { line ->
                            val tint = if (line.direction == PriceMovementEngine.Direction.UP) Color(0xFF25E0A0) else Color(0xFFFF657A)
                            drawLine(
                                color = tint.copy(alpha = if (line.isMajor) 0.96f else 0.68f),
                                start = androidx.compose.ui.geometry.Offset(line.x1 * sx, line.y1.toFloat() * sy),
                                end = androidx.compose.ui.geometry.Offset(line.x2 * sx, line.y2.toFloat() * sy),
                                strokeWidth = if (line.isMajor) 3.2.dp.toPx() else 2.dp.toPx()
                            )
                        }
                        report.markers.forEach { marker ->
                            val tint = if (marker.type == com.kingai.chart.engine.PricePathVisionEngine.PivotType.HIGH) Color(0xFFFFB64D) else Color(0xFF43D9FF)
                            drawCircle(
                                color = tint,
                                radius = if (marker.isMajor) 5.dp.toPx() else 3.5.dp.toPx(),
                                center = androidx.compose.ui.geometry.Offset(marker.x * sx, marker.y.toFloat() * sy)
                            )
                        }
                        report.events.forEach { event ->
                            val tint = if (event.direction == PriceMovementEngine.Direction.UP) Color(0xFF25E0A0) else Color(0xFFFF657A)
                            drawLine(
                                color = tint.copy(alpha = 0.9f),
                                start = androidx.compose.ui.geometry.Offset(event.brokenSwingX * sx, event.brokenLevelY.toFloat() * sy),
                                end = androidx.compose.ui.geometry.Offset(event.x * sx, event.brokenLevelY.toFloat() * sy),
                                strokeWidth = 1.5.dp.toPx()
                            )
                        }
                    }
                }
            }
            if (showFullScreen) {
                ZoomableImageDialog(zoomBitmap ?: image) {
                    zoomBitmap?.let { if (it !== image) it.recycle() }
                    zoomBitmap = null
                    showFullScreen = false
                }
            }
            Text("برای مشاهده جزئیات، تصویر را لمس کن و با دو انگشت بزرگ‌نمایی کن.", color = palette.muted, fontSize = 11.sp)
        }

        if (image != null && report != null && report.accepted) {
            Button(
                onClick = {
                    val sourceUri = selectedUri
                    val currentReport = report
                    val currentImage = image
                    if (sourceUri != null) {
                        isSaving = true
                        scope.launch {
                            try {
                                withContext(Dispatchers.IO) {
                                    val source = decodeImageForExport(context, sourceUri)
                                        ?: throw IOException("Could not decode original chart image")
                                    val rendered = try {
                                        renderMarketStructureBitmap(
                                            source, currentReport, currentImage.width, currentImage.height
                                        )
                                    } finally {
                                        source.recycle()
                                    }
                                    try {
                                        saveBitmapToGallery(context, rendered)
                                    } finally {
                                        rendered.recycle()
                                    }
                                }
                                status = "تصویر اصلی همراه با علامت‌گذاری‌های تحلیل در پوشه Pictures/CHARTROO ذخیره شد."
                            } catch (_: OutOfMemoryError) {
                                status = "حافظه کافی برای ذخیره تصویر با وضوح بالا وجود نداشت. تصویر کوچک‌تری انتخاب کن."
                            } catch (_: Exception) {
                                status = "ذخیره تصویر انجام نشد. فضای ذخیره‌سازی و دسترسی گالری را بررسی کن."
                            } finally {
                                isSaving = false
                            }
                        }
                    }
                },
                enabled = !isSaving,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(if (isSaving) "در حال ذخیره تصویر..." else "ذخیره تصویر تحلیل‌شده در گالری")
            }
        }

        Text(status, color = palette.muted, fontSize = 12.sp)

        if (report != null && report.accepted) {
            val structureLabel = when (report.structure) {
                PriceMovementEngine.StructureState.HIGHER_SWINGS -> "سقف‌ها و کف‌های بالاتر"
                PriceMovementEngine.StructureState.LOWER_SWINGS -> "سقف‌ها و کف‌های پایین‌تر"
                PriceMovementEngine.StructureState.MIXED -> "ساختار ترکیبی"
                PriceMovementEngine.StructureState.INSUFFICIENT -> "ساختار ناکافی"
            }
            val behaviorLabel = when (report.behavior.state) {
                PriceMovementEngine.BehaviorState.IMPROVING -> "تقویت موج پیشرو"
                PriceMovementEngine.BehaviorState.WEAKENING -> "تضعیف موج پیشرو"
                PriceMovementEngine.BehaviorState.BALANCED -> "قدرت نسبتاً متعادل"
                PriceMovementEngine.BehaviorState.INSUFFICIENT -> "داده کافی نیست"
            }
            SectionCard("وضعیت ساختار", structureLabel, palette, palette.secondary)
            SectionCard("رفتار موج‌ها", behaviorLabel + "\n" + report.behavior.explanation, palette, palette.tertiary)

            val recentLegs = report.legs.takeLast(4)
            val legSummary = recentLegs.joinToString("\n") { leg ->
                val direction = if (leg.direction == PriceMovementEngine.Direction.UP) "صعودی" else "نزولی"
                val role = if (leg.role == PriceMovementEngine.LegRole.ADVANCE) "پیشرو" else "اصلاحی"
                val retracement = leg.retracementRatio?.let {
                    " | عمق اصلاح: ${String.format(Locale.US, "%.2f", it)} برابر موج پیشین"
                }.orEmpty()
                "$direction $role | دامنه تصویری: ${String.format(Locale.US, "%.1f", leg.amplitudePx)} | سرعت نسبی: ${String.format(Locale.US, "%.2f", leg.speedPxPerBar)}$retracement"
            }
            SectionCard(
                "مقایسه موج‌های اخیر",
                legSummary.ifBlank { "برای مقایسه موج‌ها داده کافی نیست." } +
                    "\nاعداد دامنه و سرعت از مختصات تصویر به دست آمده‌اند و قیمت واقعی یا تعداد کندل نیستند.",
                palette,
                palette.accent
            )
            val zoneSummary = report.zones.joinToString("\n") { zone ->
                val label = if (zone.type == PriceMovementEngine.ZoneType.SUPPORT) "حمایت" else "مقاومت"
                "$label | ${zone.touches} واکنش | محدوده تصویری ${String.format(Locale.US, "%.1f", zone.topY)} تا ${String.format(Locale.US, "%.1f", zone.bottomY)}"
            }
            SectionCard(
                "مناطق حمایت و مقاومت",
                zoneSummary.ifBlank { "برای تشکیل ناحیه تکرارشونده، واکنش‌های کافی در تصویر شناسایی نشد." },
                palette,
                palette.accent
            )
            SectionCard(
                "نقاط چرخش",
                report.markers.joinToString("   ") { it.label }.ifBlank { "نقطه معتبر کافی شناسایی نشد." },
                palette
            )
            if (report.events.isNotEmpty()) {
                SectionCard(
                    "رویدادهای ساختار بازار",
                    report.events.joinToString("\n") { event ->
                        val direction = if (event.direction == PriceMovementEngine.Direction.UP) "صعودی" else "نزولی"
                        "${when (event.type) { PriceMovementEngine.EventType.BOS -> "BOS"; PriceMovementEngine.EventType.CHOCH -> "CHoCH"; PriceMovementEngine.EventType.FAILED_BREAKOUT -> "شکست ناموفق" }} $direction"
                    },
                    palette,
                    palette.accent
                )
            } else {
                SectionCard("شکست ساختار", "در این تصویر رویداد شکست قابل اتکایی استخراج نشد.", palette)
            }
            SectionCard(
                "کیفیت و محدودیت",
                "نقاط بررسی‌شده: ${report.path.size} | موج‌های تفکیک‌شده: ${report.legs.size}. رویدادهای BOS/CHoCH عبور قابل مشاهده قیمت از سطح ساختاری را نشان می‌دهند و به‌تنهایی تأیید بسته‌شدن کندل نیستند. از تصویر به‌تنهایی نمی‌توان حجم، جریان سفارش یا جذب سفارش را اثبات کرد. خطوط، نوشته‌ها و اندیکاتورها ممکن است بر نتیجه اثر بگذارند؛ اگر شواهد کافی نباشد، نتیجه معتبر اعلام نمی‌شود.",
                palette,
                Color(0xFFFFB45C)
            )
        } else if (report != null) {
            SectionCard("تحلیل قابل تأیید نیست", report.reason, palette, Color(0xFFFF7A83))
        }
    }
}

@Composable
private fun EducationScreen(palette: Palette, onBack: () -> Unit) {
    val lessons = listOf(
        Triple("۱. مبانی نمودار", "تفاوت نمودار خطی، میله‌ای و کندلی؛ تایم‌فریم و مفهوم قیمت باز، بسته، سقف و کف.", palette.accent),
        Triple("۲. کندل‌شناسی", "بدنه و سایه کندل، نسبت قدرت خریدار و فروشنده و محدودیت برداشت از یک کندل منفرد.", palette.secondary),
        Triple("۳. ساختار بازار", "روند صعودی و نزولی، سقف و کف‌های بالاتر یا پایین‌تر، شکست ساختار و تغییر رفتار.", palette.tertiary),
        Triple("۴. حمایت و مقاومت", "سطوح و نواحی واکنش، اعتبار برخوردها و تفاوت شکست واقعی با عبور موقت قیمت.", palette.accent),
        Triple("۵. شکست و پولبک", "شرایط شکست معتبر، بازآزمایی سطح، شکست کاذب و اهمیت بسته‌شدن کندل.", palette.secondary),
        Triple("۶. حجم و مومنتوم", "بررسی مشارکت بازار، شتاب حرکت و اینکه حجم یا اندیکاتور به‌تنهایی تضمین‌کننده نیست.", palette.tertiary),
        Triple("۷. اندیکاتورها", "میانگین‌های متحرک، RSI، MACD و کاربرد آن‌ها به‌عنوان ابزار کمکی، نه پیش‌بینی قطعی.", palette.accent),
        Triple("۸. مدیریت ریسک", "ریسک هر موقعیت، نسبت سود به زیان، اندازه موقعیت و اهمیت حفظ سرمایه.", palette.secondary)
    )
    PageFrame("آموزش بازار", palette, onBack) {
        SectionCard("مسیر یادگیری", "درس‌ها به‌ترتیب از مفاهیم پایه تا ساختار بازار و مدیریت ریسک چیده شده‌اند.", palette)
        lessons.forEach { lesson -> SectionCard(lesson.first, lesson.second, palette, lesson.third) }
        Text("این نسخه چارچوب درس‌ها را دارد؛ متن‌های تکمیلی، نمودارهای آموزشی و تمرین‌های تعاملی در مرحله توسعه محتوا اضافه می‌شوند.", color = palette.muted, fontSize = 12.sp)
    }
}

@Composable
private fun IndicatorsScreen(palette: Palette, onBack: () -> Unit) {
    val items = listOf(
        Triple("میانگین متحرک (MA)", "برای هموارسازی قیمت و مشاهده جهت کلی روند؛ مانند EMA و SMA.", palette.accent),
        Triple("شاخص قدرت نسبی (RSI)", "اندازه‌گیری مومنتوم و بررسی نواحی اشباع خرید و فروش؛ نه سیگنال مستقل.", palette.secondary),
        Triple("مکدی (MACD)", "بررسی رابطه میانگین‌های متحرک، مومنتوم و تغییرات احتمالی شتاب.", palette.tertiary),
        Triple("باندهای بولینگر", "نمایش نوسان و موقعیت نسبی قیمت در باندهای آماری.", palette.accent),
        Triple("ADX", "سنجش قدرت روند؛ به‌تنهایی جهت صعودی یا نزولی را مشخص نمی‌کند.", palette.secondary),
        Triple("ATR", "برآورد دامنه نوسان برای شناخت شرایط پرنوسان و تنظیم فاصله‌های ریسک.", palette.tertiary)
    )
    PageFrame("شناخت اندیکاتورها", palette, onBack) {
        SectionCard("اندیکاتورها ابزار کمکی‌اند", "هیچ اندیکاتوری به‌تنهایی آینده قیمت را تضمین نمی‌کند. بهتر است آن‌ها را کنار ساختار بازار، قیمت و مدیریت ریسک بررسی کنی.", palette)
        items.forEach { SectionCard(it.first, it.second, palette, it.third) }
    }
}

@Composable
private fun SettingsScreen(selectedTheme: String, onThemeSelected: (String) -> Unit, soundEnabled: Boolean, onSoundChange: (Boolean) -> Unit, palette: Palette, onHistoryClick: () -> Unit, onBack: () -> Unit) {
    PageFrame("شخصی‌سازی و تنظیمات", palette, onBack) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), color = palette.surface, border = BorderStroke(1.dp, palette.secondary.copy(alpha = .3f))) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("جلوه‌های صوتی", color = palette.text, fontWeight = FontWeight.Bold)
                    Text("صدای کوتاه هنگام جابه‌جایی؛ قابل خاموش‌کردن", color = palette.muted, fontSize = 11.sp)
                }
                Switch(checked = soundEnabled, onCheckedChange = onSoundChange)
            }
        }
        Surface(Modifier.fillMaxWidth().clickable(onClick = onHistoryClick), shape = RoundedCornerShape(16.dp), color = palette.surface, border = BorderStroke(1.dp, palette.tertiary.copy(alpha = .3f))) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تاریخچه", color = palette.text, fontWeight = FontWeight.Bold)
                    Text("مشاهده سوابق فعالیت برنامه", color = palette.muted, fontSize = 12.sp)
                }
                Text("مشاهده  ←", color = palette.tertiary, fontWeight = FontWeight.Bold)
            }
        }
        Text("پوسته ظاهری", color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        ThemeOption("Neon Blue", "midnight", "آبی الکتریکی با درخشش فیروزه‌ای", Color(0xFF45C8FF), selectedTheme, onThemeSelected, palette)
        ThemeOption("Green Matrix", "ocean", "سبز نئونی روی زمینه تیره", Color(0xFF36E58D), selectedTheme, onThemeSelected, palette)
        ThemeOption("Purple Glow", "violet", "بنفش و سرخابی درخشان", Color(0xFFB45CFF), selectedTheme, onThemeSelected, palette)
        ThemeOption("Dark Gold", "ember", "طلایی گرم روی ذغالی عمیق", Color(0xFFFFC247), selectedTheme, onThemeSelected, palette)
        SectionCard("نسخه برنامه", "CHARTROO $APP_VERSION", palette, palette.secondary)
    }
}

@Composable
private fun ThemeOption(title: String, key: String, detail: String, color: Color, selected: String, onSelect: (String) -> Unit, palette: Palette) {
    Surface(Modifier.fillMaxWidth().clickable { onSelect(key) }, shape = RoundedCornerShape(16.dp), color = palette.surface, border = BorderStroke(if (selected == key) 2.dp else 1.dp, color.copy(alpha = if (selected == key) 1f else .35f))) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(Brush.linearGradient(listOf(color, palette.secondary))))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = palette.text, fontWeight = FontWeight.Bold)
                Text(detail, color = palette.muted, fontSize = 12.sp)
            }
            RadioButton(selected == key, onClick = { onSelect(key) })
        }
    }
}

@Composable
private fun ProfileScreen(
    currentName: String,
    currentPhotoUri: Uri?,
    onSave: (String) -> Unit,
    onPhotoSave: (Uri?) -> Unit,
    palette: Palette,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var name by remember(currentName) { mutableStateOf(currentName) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    var photoUri by remember(currentPhotoUri) { mutableStateOf(currentPhotoUri) }
    var saveMessage by remember { mutableStateOf("") }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val permissionFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
            val persisted = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, permissionFlags)
                true
            }.getOrDefault(false)
            photoUri = uri
            onPhotoSave(uri)
            saveMessage = if (persisted) "عکس پروفایل ذخیره شد." else "عکس انتخاب شد؛ اگر پس از بستن برنامه باقی نماند، دوباره انتخابش کن."
        }
    }
    LaunchedEffect(photoUri) {
        val uri = photoUri ?: return@LaunchedEffect
        photo = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
        if (photo == null) saveMessage = "خواندن عکس ممکن نشد؛ تصویر دیگری انتخاب کن."
    }
    PageFrame("پروفایل کاربری", palette, onBack) {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp), color = palette.surface, border = BorderStroke(1.dp, palette.accent.copy(alpha = .28f))) {
            Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (photo != null) {
                    Image(photo!!.asImageBitmap(), contentDescription = "عکس پروفایل", modifier = Modifier.size(112.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                } else {
                    Box(Modifier.size(112.dp).clip(CircleShape).background(Brush.radialGradient(listOf(palette.accent.copy(alpha = .35f), palette.surface))), contentAlignment = Alignment.Center) {
                        Text(if (name.isBlank()) "◎" else name.trim().take(1), color = palette.accent, fontSize = 40.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text("تصویر و نام نمایشی پروفایل", color = palette.muted, fontSize = 12.sp)
                OutlinedButton(onClick = { photoPicker.launch(arrayOf("image/*")) }) { Text("انتخاب عکس از گالری") }
                if (photoUri != null) TextButton(onClick = { photoUri = null; photo = null; onPhotoSave(null); saveMessage = "عکس پروفایل حذف شد." }) { Text("حذف عکس") }
            }
        }
        OutlinedTextField(
            value = name, onValueChange = { name = it; saveMessage = "" },
            modifier = Modifier.fillMaxWidth(), label = { Text("نام نمایشی") }, singleLine = true
        )
        Button(onClick = {
            onSave(name.trim())
            saveMessage = "نام پروفایل ذخیره شد."
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("ذخیره تغییرات") }
        if (saveMessage.isNotBlank()) Text(saveMessage, color = palette.tertiary, fontSize = 12.sp)
        Text("نام و عکس پروفایل روی همین دستگاه نگهداری می‌شوند.", color = palette.muted, fontSize = 12.sp)
    }
}

@Composable
private fun ContactScreen(palette: Palette, onBack: () -> Unit) {
    val context = LocalContext.current
    PageFrame("ارتباط با CHARTROO", palette, onBack) {
        SectionCard("ارتباط مستقیم با سازنده", "برای پیشنهاد، گزارش مشکل، درخواست قابلیت یا هر موضوع دیگری از راه‌های زیر استفاده کن.", palette)
        Button(onClick = {
            val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL")).apply {
                putExtra(Intent.EXTRA_SUBJECT, "پیام درباره CHARTROO")
            }
            runCatching { context.startActivity(intent) }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("ارسال ایمیل به $SUPPORT_EMAIL") }
        OutlinedButton(onClick = {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_URL))
            runCatching { context.startActivity(intent) }
        }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("ارتباط در تلگرام: @chartroo") }
        Text("با انتخاب هر گزینه، برنامه مربوطه روی گوشی باز می‌شود. هیچ پیامی بدون اقدام مستقیم تو ارسال نخواهد شد.", color = palette.muted, fontSize = 12.sp)
    }
}

@Composable
private fun HistoryScreen(palette: Palette, onBack: () -> Unit) {
    PageFrame("تاریخچه", palette, onBack) {
        SectionCard("هنوز موردی ثبت نشده", "پس از فعال شدن قابلیت‌های تحلیل و ذخیره گزارش، سوابق قابل مشاهده در این قسمت نمایش داده می‌شوند.", palette)
    }
}

@Composable
private fun AboutScreen(palette: Palette, onBack: () -> Unit) {
    PageFrame("درباره CHARTROO", palette, onBack) {
        Text("CHARTROO", color = palette.accent, fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 1.4.sp)
        Text("چارت رو ببین، بازار رو بفهم!", color = palette.secondary, fontWeight = FontWeight.Bold)
        SectionCard("درباره برنامه", "CHARTROO یک محیط آموزشی و بررسی نمودار است. تصویر انتخاب‌شده برای پردازش روی همین دستگاه استفاده می‌شود؛ نسخه فعلی به داده زنده صرافی یا سرویس آنلاین متصل نیست.", palette)
        SectionCard("اصول محصول", "• شفافیت درباره قابلیت‌های آماده و ناآماده\n• پرهیز از تحلیل ساختگی تصاویر نامربوط\n• عدم تولید سیگنال قطعی خرید و فروش\n• احترام به حریم خصوصی و انتخاب کاربر", palette, palette.secondary)
        Text("نسخه $APP_VERSION", color = palette.muted, fontSize = 12.sp)
        Text("پشتیبانی: $SUPPORT_EMAIL", color = palette.muted, fontSize = 12.sp)
    }
}
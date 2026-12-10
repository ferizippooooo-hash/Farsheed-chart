package com.kingai.chart

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private const val PREFS = "king_ai_local"
private const val KEY_THEME = "theme"
private const val KEY_REQUESTS = "requests"
private const val KEY_FEEDBACK = "feedback"

private enum class AppPage {
    HOME, ANALYSIS, EDUCATION, HISTORY, SETTINGS, CONTACT, INDICATOR, FEEDBACK, FUTURE, ABOUT
}

private data class LocalEntry(
    val type: String,
    val title: String,
    val body: String,
    val createdAt: Long
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                KingAiApp()
            }
        }
    }
}

@Composable
private fun KingAiApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(PREFS, 0) }
    var themeName by remember { mutableStateOf(prefs.getString(KEY_THEME, "gold") ?: "gold") }
    var page by remember { mutableStateOf(AppPage.HOME) }

    val colors = when (themeName) {
        "blue" -> darkColorScheme(
            primary = Color(0xFF42C7FF), onPrimary = Color(0xFF002A40),
            secondary = Color(0xFF66E0D0), background = Color(0xFF06152D),
            surface = Color(0xFF0D2345), surfaceVariant = Color(0xFF17345B),
            onBackground = Color(0xFFEAF5FF), onSurface = Color(0xFFEAF5FF),
            onSurfaceVariant = Color(0xFFB8D0E8)
        )
        "light" -> lightColorScheme(
            primary = Color(0xFFB47B22), secondary = Color(0xFF315DA8),
            background = Color(0xFFF5F6FA), surface = Color.White,
            surfaceVariant = Color(0xFFE9EDF5), onBackground = Color(0xFF18243C),
            onSurface = Color(0xFF18243C), onSurfaceVariant = Color(0xFF536078)
        )
        else -> darkColorScheme(
            primary = Color(0xFFE6B84F), onPrimary = Color(0xFF241700),
            secondary = Color(0xFFC89B42), background = Color(0xFF100E0A),
            surface = Color(0xFF1C1912), surfaceVariant = Color(0xFF30291B),
            onBackground = Color(0xFFF7F0DF), onSurface = Color(0xFFF7F0DF),
            onSurfaceVariant = Color(0xFFD6C7A4)
        )
    }

    MaterialTheme(colorScheme = colors) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when (page) {
                AppPage.HOME -> HomeScreen(
                    onNavigate = { page = it },
                    onSettingsTheme = { page = AppPage.SETTINGS }
                )
                AppPage.ANALYSIS -> AnalysisScreen(onBack = { page = AppPage.HOME })
                AppPage.EDUCATION -> EducationScreen(onBack = { page = AppPage.HOME })
                AppPage.HISTORY -> HistoryScreen(
                    prefs = prefs,
                    onBack = { page = AppPage.HOME }
                )
                AppPage.SETTINGS -> SettingsScreen(
                    selectedTheme = themeName,
                    onThemeSelected = {
                        themeName = it
                        prefs.edit().putString(KEY_THEME, it).apply()
                    },
                    onBack = { page = AppPage.HOME }
                )
                AppPage.CONTACT -> ContactScreen(onBack = { page = AppPage.HOME })
                AppPage.INDICATOR -> IndicatorRequestScreen(
                    prefs = prefs,
                    onSaved = { page = AppPage.HISTORY },
                    onBack = { page = AppPage.HOME }
                )
                AppPage.FEEDBACK -> FeedbackScreen(
                    prefs = prefs,
                    onSaved = { page = AppPage.HISTORY },
                    onBack = { page = AppPage.HOME }
                )
                AppPage.FUTURE -> FutureScreen(onBack = { page = AppPage.HOME })
                AppPage.ABOUT -> AboutScreen(onBack = { page = AppPage.HOME })
            }
        }
    }
}

@Composable
private fun PageFrame(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBack) { Text("بازگشت") }
            Spacer(Modifier.width(8.dp))
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun HomeScreen(onNavigate: (AppPage) -> Unit, onSettingsTheme: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("♛  KING AI", fontSize = 29.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary)
                Text("دستیار هوشمند تحلیل و آموزش بازار", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onSettingsTheme) { Text("تنظیمات") }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(18.dp)) {
                    Text("به KING AI خوش آمدید", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text("محیطی برای یادگیری، بررسی نمودار و توسعه ابزارهای تحلیلی؛ با تمرکز بر حریم خصوصی و پردازش محلی.", style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text("بخش‌های اصلی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            MenuTile("تحلیل نمودار", "انتخاب تصویر و مشاهده وضعیت ابزار تحلیل", "▥") { onNavigate(AppPage.ANALYSIS) }
            MenuTile("آموزش ترید", "مفاهیم بازار و تحلیل تکنیکال", "▤") { onNavigate(AppPage.EDUCATION) }
            MenuTile("درخواست اندیکاتور اختصاصی", "ثبت مشخصات ابزار موردنظر", "⚙") { onNavigate(AppPage.INDICATOR) }
            MenuTile("پیشنهاد و گزارش مشکل", "ارسال نظر یا ثبت خطای برنامه", "✉") { onNavigate(AppPage.FEEDBACK) }
            MenuTile("تاریخچه درخواست‌ها", "مشاهده موارد ذخیره‌شده روی گوشی", "◷") { onNavigate(AppPage.HISTORY) }
            Text("سایر بخش‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            MenuTile("ارتباط با سازنده", "ایمیل، تلگرام و تماس تلفنی", "☏") { onNavigate(AppPage.CONTACT) }
            MenuTile("قابلیت‌های آینده", "امکانات برنامه‌ریزی‌شده", "✦") { onNavigate(AppPage.FUTURE) }
            MenuTile("تنظیمات", "پوسته و اطلاعات برنامه", "⚙") { onNavigate(AppPage.SETTINGS) }
            MenuTile("درباره KING AI", "معرفی و اصول حریم خصوصی", "ⓘ") { onNavigate(AppPage.ABOUT) }
            Text("نسخه آزمایشی 0.2.0 · پردازش محلی", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 10.dp))
        }
        NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
            NavigationBarItem(selected = true, onClick = { onNavigate(AppPage.HOME) }, icon = { Text("⌂") }, label = { Text("خانه") })
            NavigationBarItem(selected = false, onClick = { onNavigate(AppPage.EDUCATION) }, icon = { Text("▤") }, label = { Text("آموزش") })
            NavigationBarItem(selected = false, onClick = { onNavigate(AppPage.HISTORY) }, icon = { Text("◷") }, label = { Text("تاریخچه") })
            NavigationBarItem(selected = false, onClick = { onNavigate(AppPage.ABOUT) }, icon = { Text("ⓘ") }, label = { Text("درباره") })
        }
    }
}

@Composable
private fun MenuTile(title: String, subtitle: String, symbol: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(symbol, fontSize = 25.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.width(42.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("‹", fontSize = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AnalysisScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var selectedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var status by remember { mutableStateOf("برای نتیجه بهتر، تصویر واضح و کامل از نمودار انتخاب کنید.") }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        selectedUri = uri
        if (uri == null) {
            status = "تصویری انتخاب نشد."
            selectedBitmap = null
        } else {
            status = "تصویر دریافت شد؛ تشخیص چارت و تحلیل هوشمند هنوز در دست توسعه است."
        }
    }
    PageFrame("مرکز تحلیل نمودار", onBack) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(Modifier.padding(16.dp)) {
                Text("راهنمای ارسال تصویر", fontWeight = FontWeight.Bold)
                Text("برای نتیجه بهتر، عکس واضح و باکیفیت ارسال کنید. نوشته‌ها، اعداد، کندل‌ها و اندیکاتورها تا حد امکان خوانا باشند. از تصاویر تار، بریده یا دارای انعکاس نور خودداری کنید.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Button(onClick = { picker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) { Text("انتخاب تصویر از گالری") }
        selectedBitmap?.let { bitmap ->
            Image(bitmap.asImageBitmap(), contentDescription = "پیش‌نمایش تصویر", modifier = Modifier.fillMaxWidth().height(260.dp), contentScale = ContentScale.Fit)
            Text("ابعاد تصویر: ${bitmap.width} × ${bitmap.height}")
        }
        Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("توجه: این نسخه فقط انتخاب و پیش‌نمایش تصویر را انجام می‌دهد. هنوز اعتبارسنجی چارت و تحلیل واقعی فعال نیست.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    // Decode selected image asynchronously whenever the URI changes.
    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        selectedBitmap = withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } }.getOrNull()
        }
        if (selectedBitmap == null) status = "خواندن تصویر ممکن نشد؛ تصویر دیگری انتخاب کنید."
    }
}

@Composable
private fun EducationScreen(onBack: () -> Unit) {
    val topics = listOf(
        "مبانی بازار" to "آشنایی با بازارهای مالی، جفت‌ارزها، تایم‌فریم و انواع نمودار.",
        "کندل‌شناسی" to "ساختار بدنه و سایه کندل‌ها و مفهوم فشار خریداران و فروشندگان.",
        "ساختار بازار" to "روند صعودی و نزولی، سقف و کف‌های ساختاری، BOS و CHoCH.",
        "حمایت و مقاومت" to "مناطق واکنش قیمت و تفاوت سطح دقیق با ناحیه قیمتی.",
        "الگوهای نموداری" to "رنج، مثلث، کانال، پرچم و الگوهای ادامه‌دهنده یا بازگشتی.",
        "اندیکاتورها" to "آشنایی با میانگین‌های متحرک، RSI، MACD، حجم و محدودیت‌های آن‌ها.",
        "مدیریت ریسک" to "مفاهیم ریسک، اندازه موقعیت و اهمیت برنامه‌ریزی پیش از معامله."
    )
    PageFrame("مرکز آموزش", onBack) {
        Text("محتوای آموزشی به‌صورت محلی در برنامه قرار می‌گیرد و برای مطالعه به اینترنت نیاز ندارد.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        topics.forEach { (title, description) ->
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Column(Modifier.padding(16.dp)) {
                    Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(5.dp))
                    Text(description)
                    Text("محتوای تکمیلی در نسخه آموزشی بعدی", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(selectedTheme: String, onThemeSelected: (String) -> Unit, onBack: () -> Unit) {
    PageFrame("تنظیمات برنامه", onBack) {
        Text("پوسته ظاهری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        ThemeChoice("مشکی و طلایی", "gold", selectedTheme, onThemeSelected, "پس‌زمینه تیره با جزئیات طلایی")
        ThemeChoice("سرمه‌ای و آبی", "blue", selectedTheme, onThemeSelected, "ظاهر تکنولوژیک با رنگ‌های آبی")
        ThemeChoice("سفید و نقره‌ای", "light", selectedTheme, onThemeSelected, "ظاهر روشن و ساده")
        HorizontalDivider()
        Text("حریم خصوصی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("در نسخه فعلی، تنظیمات و درخواست‌ها روی همین دستگاه ذخیره می‌شوند. برنامه برای قابلیت‌های اصلی خود به حساب کاربری یا سرور اختصاصی متکی نیست.")
        Text("اطلاعات نسخه: 0.2.0", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ThemeChoice(title: String, key: String, selected: String, onSelect: (String) -> Unit, detail: String) {
    Card(modifier = Modifier.fillMaxWidth().clickable { onSelect(key) }, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected == key, onClick = { onSelect(key) })
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, fontWeight = FontWeight.Bold)
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ContactScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    PageFrame("ارتباط با سازنده", onBack) {
        Text("راه‌های ارتباطی در این صفحه نمایش داده می‌شوند. اطلاعات واقعی سازنده پس از دریافت از مدیر برنامه اضافه خواهد شد.")
        ContactAction("ارسال ایمیل", "نشانی ایمیل هنوز تنظیم نشده است.") { }
        ContactAction("ارتباط در تلگرام", "شناسه تلگرام هنوز تنظیم نشده است.") { }
        ContactAction("تماس تلفنی", "شماره تماس هنوز تنظیم نشده است.") { }
        Text("هیچ پیام یا اطلاعاتی به‌صورت خودکار ارسال نمی‌شود. ارتباط فقط با اقدام مستقیم کاربر انجام خواهد شد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ContactAction(title: String, detail: String, onClick: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onClick, enabled = false) { Text("پس از ثبت اطلاعات فعال می‌شود") }
        }
    }
}

@Composable
private fun IndicatorRequestScreen(prefs: android.content.SharedPreferences, onSaved: () -> Unit, onBack: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }
    var features by remember { mutableStateOf("") }
    var timeframe by remember { mutableStateOf("همه تایم‌فریم‌ها") }
    var message by remember { mutableStateOf("") }
    PageFrame("درخواست اندیکاتور اختصاصی", onBack) {
        Text("مشخصات ابزار موردنظر را ثبت کنید. درخواست فقط روی گوشی ذخیره می‌شود و خودکار برای سازنده ارسال نخواهد شد.")
        OutlinedTextField(name, { name = it }, modifier = Modifier.fillMaxWidth(), label = { Text("نام پیشنهادی اندیکاتور") }, singleLine = true)
        OutlinedTextField(purpose, { purpose = it }, modifier = Modifier.fillMaxWidth(), label = { Text("هدف و کاربرد اندیکاتور") }, minLines = 3)
        OutlinedTextField(features, { features = it }, modifier = Modifier.fillMaxWidth(), label = { Text("ویژگی‌ها و منطق موردنظر") }, minLines = 4)
        Text("تایم‌فریم موردنظر", fontWeight = FontWeight.Bold)
        listOf("همه تایم‌فریم‌ها", "1 دقیقه", "3 و 5 دقیقه", "15 دقیقه", "1 ساعت و بالاتر").forEach { option ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(timeframe == option, onClick = { timeframe = option })
                Text(option)
            }
        }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        Button(onClick = {
            if (name.isBlank() || purpose.isBlank()) {
                message = "لطفاً نام و هدف اندیکاتور را وارد کنید."
            } else {
                saveEntry(prefs, KEY_REQUESTS, LocalEntry("درخواست اندیکاتور", name, "هدف: $purpose\nویژگی‌ها: $features\nتایم‌فریم: $timeframe", System.currentTimeMillis()))
                message = "درخواست روی دستگاه ذخیره شد."
                onSaved()
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره درخواست") }
    }
}

@Composable
private fun FeedbackScreen(prefs: android.content.SharedPreferences, onSaved: () -> Unit, onBack: () -> Unit) {
    var category by remember { mutableStateOf("پیشنهاد قابلیت") }
    var subject by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    PageFrame("پیشنهاد و گزارش مشکل", onBack) {
        Text("نظر یا گزارش شما به‌صورت محلی ذخیره می‌شود تا بعداً بتوانید آن را بررسی یا با سازنده به اشتراک بگذارید.")
        listOf("پیشنهاد قابلیت", "گزارش خطا", "انتقاد و بهبود", "سایر موارد").forEach { option ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(category == option, onClick = { category = option })
                Text(option)
            }
        }
        OutlinedTextField(subject, { subject = it }, modifier = Modifier.fillMaxWidth(), label = { Text("موضوع") }, singleLine = true)
        OutlinedTextField(details, { details = it }, modifier = Modifier.fillMaxWidth(), label = { Text("توضیحات") }, minLines = 5)
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        Button(onClick = {
            if (subject.isBlank() || details.isBlank()) message = "لطفاً موضوع و توضیحات را وارد کنید."
            else {
                saveEntry(prefs, KEY_FEEDBACK, LocalEntry(category, subject, details, System.currentTimeMillis()))
                message = "مورد شما روی دستگاه ذخیره شد."
                onSaved()
            }
        }, modifier = Modifier.fillMaxWidth()) { Text("ذخیره") }
    }
}

@Composable
private fun HistoryScreen(prefs: android.content.SharedPreferences, onBack: () -> Unit) {
    val context = LocalContext.current
    val entries = remember { loadEntries(prefs, KEY_REQUESTS) + loadEntries(prefs, KEY_FEEDBACK) }.sortedByDescending { it.createdAt }
    PageFrame("تاریخچه محلی", onBack) {
        if (entries.isNotEmpty()) {
            OutlinedButton(
                onClick = {
                    val report = entries.joinToString("\n\n--------------------\n\n") {
                        "${it.type}: ${it.title}\n${it.body}"
                    }
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "KING AI - درخواست‌ها و پیشنهادها")
                        putExtra(Intent.EXTRA_TEXT, report)
                    }
                    context.startActivity(Intent.createChooser(intent, "اشتراک‌گذاری تاریخچه"))
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("اشتراک‌گذاری تاریخچه") }
        }
        if (entries.isEmpty()) {
            Text("هنوز درخواستی ثبت نشده است.")
        } else {
            entries.forEach { entry ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    Column(Modifier.padding(14.dp)) {
                        Text(entry.type, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        Text(entry.title, fontWeight = FontWeight.Bold)
                        Text(entry.body)
                        Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(entry.createdAt)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Text("تاریخچه فعلاً فقط روی همین دستگاه نگهداری می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FutureScreen(onBack: () -> Unit) {
    PageFrame("قابلیت‌های آینده", onBack) {
        FutureItem("KING IMAGE GUARD", "تشخیص نمودار واقعی و رد تصاویر نامربوط", "در برنامه‌ریزی")
        FutureItem("KING IMAGE UNDERSTANDING", "درک جهت، نوشته‌ها، کندل‌ها و اجزای نمودار", "در برنامه‌ریزی")
        FutureItem("تشخیص اندیکاتورها", "شناسایی ابزارهای قابل مشاهده روی نمودار", "در برنامه‌ریزی")
        FutureItem("موتور تحلیل آفلاین", "تحلیل ساختار بازار و رفتار قیمت روی گوشی", "در برنامه‌ریزی")
        FutureItem("دوربین و پردازش تصویر", "دریافت عکس مستقیم و ارزیابی کیفیت", "در برنامه‌ریزی")
        Text("این موارد هنوز پیاده‌سازی نشده‌اند و در این نسخه صرفاً نقشه توسعه را نشان می‌دهند.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun FutureItem(title: String, detail: String, status: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(15.dp)) {
            Text(title, fontWeight = FontWeight.Bold)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun AboutScreen(onBack: () -> Unit) {
    PageFrame("درباره KING AI", onBack) {
        Text("KING AI یک دستیار آموزشی و تحلیل نمودار در حال توسعه است.", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("هدف پروژه، ارائه ابزارهای آموزشی و تحلیل توضیحی نمودار با تأکید بر شفافیت، حریم خصوصی و اجرای محلی است.")
        Text("اصول برنامه", fontWeight = FontWeight.Bold)
        Text("• عدم نمایش تحلیل ساختگی\n• اعلام محدودیت در تصاویر نامشخص\n• عدم ارسال خودکار تصویر یا اطلاعات\n• اجرای قابلیت‌های اصلی به‌صورت آفلاین\n• تفکیک امکانات آماده از قابلیت‌های در دست توسعه")
        Text("نسخه: 0.2.0")
    }
}

private fun saveEntry(prefs: android.content.SharedPreferences, key: String, entry: LocalEntry) {
    val array = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrElse { JSONArray() }
    array.put(JSONObject().put("type", entry.type).put("title", entry.title).put("body", entry.body).put("createdAt", entry.createdAt))
    prefs.edit().putString(key, array.toString()).apply()
}

private fun loadEntries(prefs: android.content.SharedPreferences, key: String): List<LocalEntry> {
    val array = runCatching { JSONArray(prefs.getString(key, "[]")) }.getOrElse { JSONArray() }
    return (0 until array.length()).mapNotNull { index ->
        runCatching {
            val item = array.getJSONObject(index)
            LocalEntry(item.optString("type"), item.optString("title"), item.optString("body"), item.optLong("createdAt"))
        }.getOrNull()
    }
}

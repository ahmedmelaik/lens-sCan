package com.lensscan.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.lensscan.app.data.Settings
import com.lensscan.app.ui.components.Chip
import com.lensscan.app.ui.components.Tone
import com.lensscan.app.ui.components.TopRow
import com.lensscan.app.ui.components.soft
import com.lensscan.app.ui.theme.AppStyle
import com.lensscan.app.ui.theme.Backdrop
import com.lensscan.app.ui.theme.Bam
import com.lensscan.app.ui.theme.paletteFor

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(nav: Nav) {
    val s = LocalStrings.current
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TopRow(s.t("الإعدادات", "Settings"), onBack = { nav.back() })
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Label(s.t("لغة التطبيق", "App language"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip("العربية", Settings.lang == AppLang.AR) { Settings.chooseLang(AppLang.AR) }
                Chip("English", Settings.lang == AppLang.EN) { Settings.chooseLang(AppLang.EN) }
            }
            Label(s.t("فلتر الصفحات الجديدة", "Filter for new pages"))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                shownLooks.forEach { l -> Chip(lookName(l, s), Settings.look == l) { Settings.chooseLook(l) } }
            }
            Label(s.t("قراءة نص الصفحات", "Reading the pages' text"))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Chip(s.t("تلقائية", "By itself"), Settings.read) { Settings.chooseRead(true) }
                Chip(s.t("عند الطلب", "When asked"), !Settings.read) { Settings.chooseRead(false) }
            }
            Text(s.t("تجعل البحث في محتوى الصفحات ممكنًا، ونص ملفات PDF قابلًا للنسخ. تتم كلها على الهاتف.", "Makes the pages searchable and the text in PDF files copyable. It all happens on the phone."), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
            Label(s.t("شكل التطبيق", "App style"))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                StyleCard(AppStyle.SOFT, s.t("ناعم", "Soft"), Modifier.weight(1f))
                StyleCard(AppStyle.MATTE, s.t("مسطّح", "Matte"), Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                StyleCard(AppStyle.AURORA, s.t("فجر", "Aurora"), Modifier.weight(1f))
                StyleCard(AppStyle.LOTUS, s.t("لوتس", "Lotus"), Modifier.weight(1f))
            }
            if (Bam.style.glass) Text(s.t("فجر ولوتس ليليّان دائمًا.", "Aurora and Lotus are always dark."), color = Bam.Muted, style = MaterialTheme.typography.bodySmall)
            else {
                Label(s.t("المظهر", "Appearance"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Chip(s.t("حسب الهاتف", "Follow phone"), Settings.mode == "system") { Settings.chooseMode("system") }
                    Chip(s.t("فاتح", "Light"), Settings.mode == "light") { Settings.chooseMode("light") }
                    Chip(s.t("ليلي", "Dark"), Settings.mode == "dark") { Settings.chooseMode("dark") }
                }
            }
            Text(
                s.t("تبقى مستنداتك على هذا الهاتف، ولا يرسلها التطبيق إلى أي مكان. إن حذفت التطبيق حُذفت معه، فاحفظ ما يهمك كملف PDF.", "Your documents stay on this phone and the app sends them nowhere. Removing the app removes them too, so save what matters as a PDF."),
                color = Bam.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp),
            )
            Text("MKT Paper Scan " + remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName }, color = Bam.Muted, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(bottom = 24.dp))
        }
    }
}

/** Small live sample of one style. */
@Composable
private fun StyleCard(style: AppStyle, title: String, modifier: Modifier) {
    val dark = Bam.palette.dark || style.glass
    val on = Settings.style == style
    val shape = RoundedCornerShape(24.dp)
    Box(modifier.clip(shape)) {
        if (style.glass) Backdrop(style, Modifier.matchParentSize())
        Column(
            Modifier.then(if (style.glass) Modifier else Modifier.background(paletteFor(style, dark).cream))
                .border(if (on) 2.dp else 1.dp, if (on) Bam.Coral else Bam.Stroke, shape).clickable { Settings.chooseStyle(style) }.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(34.dp).soft(Tone.LIGHT, CircleShape, 3.dp, style, dark))
                Box(Modifier.size(34.dp).soft(Tone.HOT, CircleShape, 3.dp, style, dark))
            }
            Box(Modifier.fillMaxWidth().height(26.dp).soft(if (style == AppStyle.MATTE) Tone.DEEP else Tone.LIGHT, RoundedCornerShape(50), 3.dp, style, dark))
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (on) Bam.Coral else paletteFor(style, dark).ink)
        }
    }
}

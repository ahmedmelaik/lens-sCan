package com.lensscan.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Calendar

enum class AppLang { AR, EN }

/** Every UI string is written inline in both languages. The Arabic is Modern Standard Arabic. */
class Strings(val lang: AppLang) {
    val isAr get() = lang == AppLang.AR

    fun t(ar: String, en: String) = if (isAr) ar else en

    fun greeting(): String {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (hour in 4..11) t("صباح الخير", "Good morning") else t("مساء الخير", if (hour in 12..16) "Good afternoon" else "Good evening")
    }

    fun pages(n: Int) = t(
        when {
            n == 0 -> "بلا صفحات"
            n == 1 -> "صفحة واحدة"
            n == 2 -> "صفحتان"
            n % 100 in 3..10 -> "$n صفحات"
            else -> "$n صفحة"
        },
        if (n == 1) "1 page" else "$n pages",
    )

    fun docs(n: Int) = t(
        when {
            n == 1 -> "مستند واحد"
            n == 2 -> "مستندان"
            n % 100 in 3..10 -> "$n مستندات"
            else -> "$n مستندًا"
        },
        if (n == 1) "1 document" else "$n documents",
    )
}

val LocalStrings = staticCompositionLocalOf { Strings(AppLang.AR) }

@Composable
@ReadOnlyComposable
fun tr(ar: String, en: String): String = LocalStrings.current.t(ar, en)

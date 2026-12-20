package com.urbanmonk.zenmode.settings

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.telephony.TelephonyManager
import com.urbanmonk.zenmode.R
import java.util.Locale

/**
 * The language Zen Mode speaks.
 *
 * Android 13+ has per-app languages built in: the choice goes to the system
 * ([LocaleManager]), which applies it to every part of the app and also lists
 * Zen Mode under Settings > System > Languages > App languages. On Android 12
 * the choice is kept here and each activity, service and receiver wraps its
 * context with [wrap].
 *
 * A null tag means "follow the phone's language".
 */
object AppLanguage {

    data class Language(val tag: String, val nativeName: String)

    /** Every language with a full translation, in res/values-<tag>. */
    val supported: List<Language> = listOf(
        Language("en", "English"),
        Language("ar", "العربية"),
        Language("bn", "বাংলা"),
        Language("de", "Deutsch"),
        Language("es", "Español"),
        Language("fr", "Français"),
        Language("hi", "हिन्दी"),
        Language("id", "Bahasa Indonesia"),
        Language("it", "Italiano"),
        Language("ja", "日本語"),
        Language("ko", "한국어"),
        Language("mr", "मराठी"),
        Language("pt", "Português"),
        Language("ru", "Русский"),
        Language("ta", "தமிழ்"),
        Language("te", "తెలుగు"),
        Language("tr", "Türkçe"),
        Language("vi", "Tiếng Việt"),
        Language("zh-CN", "简体中文"),
    )

    /**
     * Where one language is clearly the country's own, a new install there
     * starts in it. Countries with several big languages (India, Switzerland,
     * Belgium, Canada, Singapore...) are left out on purpose: guessing one
     * language for everyone there is worse than the phone's own setting.
     */
    private val countryLanguage: Map<String, String> = buildMap {
        listOf(
            "ES", "MX", "AR", "CO", "CL", "PE", "VE", "EC", "GT", "CU", "BO", "DO",
            "HN", "PY", "SV", "NI", "CR", "PA", "UY", "PR", "GQ"
        ).forEach { put(it, "es") }
        listOf("BR", "PT", "AO", "MZ").forEach { put(it, "pt") }
        listOf(
            "FR", "MC", "SN", "CI", "ML", "BF", "NE", "TG", "BJ", "GA", "CG", "CD", "GN", "HT"
        ).forEach { put(it, "fr") }
        listOf("DE", "AT", "LI").forEach { put(it, "de") }
        listOf("IT", "SM").forEach { put(it, "it") }
        listOf("RU", "BY", "KZ", "KG").forEach { put(it, "ru") }
        listOf(
            "SA", "AE", "EG", "IQ", "JO", "KW", "LB", "LY", "MA", "OM", "QA", "SY",
            "TN", "YE", "BH", "DZ", "SD", "PS"
        ).forEach { put(it, "ar") }
        put("TR", "tr")
        put("JP", "ja")
        put("KR", "ko")
        put("CN", "zh-CN")
        put("ID", "id")
        put("VN", "vi")
        put("BD", "bn")
    }

    /** The language picked in the app, or null when following the phone. */
    fun selectedTag(context: Context): String? {
        val tags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)
                ?.applicationLocales?.toLanguageTags()
        } else {
            prefs(context).getString(KEY_TAG, null)
        }
        val first = tags?.split(',')?.firstOrNull()?.takeIf { it.isNotBlank() } ?: return null
        return match(Locale.forLanguageTag(first))?.tag
    }

    /** Name for the Settings row: the chosen language, or "Phone language". */
    fun currentName(context: Context): String =
        selectedTag(context)?.let { tag -> supported.first { it.tag == tag }.nativeName }
            ?: context.getString(R.string.language_system)

    /**
     * Switches the app's language; null follows the phone. On Android 13+ the
     * system recreates open screens itself. On 12 the caller restarts them.
     */
    fun set(context: Context, tag: String?) {
        prefs(context).edit().putString(KEY_TAG, tag).putBoolean(KEY_DECIDED, true).apply()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        } else {
            Locale.setDefault(tag?.let(Locale::forLanguageTag) ?: systemLocale())
        }
    }

    /**
     * On Android 12, a context that speaks the chosen language. Android 13+
     * already localizes every context, so it is returned as it is.
     */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = prefs(base).getString(KEY_TAG, null) ?: return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocales(LocaleList(locale)) }
        return base.createConfigurationContext(config)
    }

    /**
     * Runs once, on a new install: start in the language of the country the
     * phone's SIM or network is in, when that is clear. No location permission
     * is involved. Someone who has set their phone to a language we speak (other
     * than English) keeps it, and anyone can change it later in Settings.
     */
    fun applyFirstRunDefault(context: Context) {
        val prefs = prefs(context)
        if (prefs.getBoolean(KEY_DECIDED, false)) return
        prefs.edit().putBoolean(KEY_DECIDED, true).apply()

        // Someone updating from an English-only version already knows the app
        // in the language they have: don't switch it under them.
        val existingUser = context.getSharedPreferences(EXISTING_PREFS, Context.MODE_PRIVATE).all.isNotEmpty()
        if (existingUser || selectedTag(context) != null) return

        val phone = match(systemLocale())
        if (phone != null && phone.tag != "en") return

        val country = countryCode(context) ?: return
        val tag = countryLanguage[country] ?: return
        if (tag != phone?.tag) set(context, tag)
    }

    private fun countryCode(context: Context): String? {
        val telephony = context.getSystemService(TelephonyManager::class.java)
        return listOfNotNull(
            telephony?.simCountryIso,
            telephony?.networkCountryIso,
            systemLocale().country
        ).map { it.uppercase(Locale.ROOT) }.firstOrNull { it.length == 2 }
    }

    /** The phone's own language, ignoring any choice made in the app. */
    private fun systemLocale(): Locale = Resources.getSystem().configuration.locales[0]

    /** The supported language closest to [locale], if any. */
    private fun match(locale: Locale): Language? {
        val language = when (locale.language) {
            "in" -> "id" // Android's legacy code for Indonesian
            else -> locale.language
        }
        if (language == "zh") {
            // Only Simplified Chinese is translated.
            val simplified = locale.script == "Hans" || (locale.script.isEmpty() && locale.country in setOf("", "CN", "SG"))
            return if (simplified) supported.first { it.tag == "zh-CN" } else null
        }
        return supported.firstOrNull { it.tag == language }
    }

    private fun prefs(context: Context) =
        // applicationContext is still null while the Application itself attaches.
        (context.applicationContext ?: context).getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private const val PREFS_NAME = "zen_language"
    private const val KEY_TAG = "tag"
    private const val KEY_DECIDED = "decided"
    private const val EXISTING_PREFS = "zen_prefs"
}

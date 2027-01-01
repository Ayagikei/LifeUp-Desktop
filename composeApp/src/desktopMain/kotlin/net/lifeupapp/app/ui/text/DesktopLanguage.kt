package net.lifeupapp.app.ui.text

import java.util.Locale

internal enum class DesktopLanguage(val tag: String, val nativeName: String) {
    SYSTEM("", ""),
    ENGLISH("en", "English"),
    SIMPLIFIED("zh-CN", "简体中文"),
    TRADITIONAL("zh-TW", "繁體中文"),
    JAPANESE("ja", "日本語"),
    KOREAN("ko", "한국어"),
    SPANISH("es", "Español"),
    GERMAN("de", "Deutsch"),
    FRENCH("fr", "Français"),
    ITALIAN("it", "Italiano"),
    PORTUGUESE("pt", "Português"),
    TURKISH("tr", "Türkçe"),
    RUSSIAN("ru", "Русский"),
    INDONESIAN("id", "Bahasa Indonesia"),
    ARABIC("ar", "العربية");

    fun resolve(system: Locale): Locale = when {
        this != SYSTEM -> Locale.forLanguageTag(tag)
        system.language == "zh" && (system.script == "Hans" || system.country == "SG") -> Locale.CHINA
        else -> system
    }

    companion object {
        // Capture the host region before applying the UI locale. Never derive task deadlines from a translation.
        val systemLocale: Locale = Locale.getDefault()
        const val preference = "lifeup.desktop.language"
        fun from(tag: String) = entries.firstOrNull { it.tag == tag } ?: SYSTEM
    }
}
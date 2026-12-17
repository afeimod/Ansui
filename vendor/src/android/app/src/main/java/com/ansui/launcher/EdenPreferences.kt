package com.ansui.launcher

import android.content.Context
import org.yuzu.yuzu_emu.NativeLibrary
import org.yuzu.yuzu_emu.features.settings.model.IntSetting
import org.yuzu.yuzu_emu.utils.DirectoryInitialization
import org.yuzu.yuzu_emu.utils.NativeConfig

/** Launcher choices shared with Eden's global configuration. */
object EdenPreferences {
    private val appLanguages = listOf(
        "system", "en", "es", "fr", "de", "it", "pt", "pt-BR", "ru", "ja", "ko",
        "zh-CN", "zh-TW", "pl", "cs", "nb", "hu", "uk", "vi", "id", "ar", "ckb", "fa", "he", "sr"
    )
    private val gameLanguages = mapOf(
        "ja" to 0, "en" to 1, "fr" to 2, "de" to 3, "it" to 4, "es" to 5,
        "ko" to 7, "nl" to 8, "pt" to 9, "ru" to 10, "en-GB" to 12,
        "fr-CA" to 13, "es-419" to 14, "zh-CN" to 15, "zh-TW" to 16,
        "pt-BR" to 17, "pl" to 18, "th" to 19
    )

    @JvmStatic
    fun languageTag(context: Context): String =
        context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
            .getString("language", "zh-CN") ?: "zh-CN"

    /** Returns false until native initialization finishes, or while editing a game override. */
    @JvmStatic
    fun sync(context: Context): Boolean {
        if (!DirectoryInitialization.areDirectoriesReady || NativeLibrary.isRunning()) return false
        synchronized(NativeConfig) {
            if (NativeConfig.isPerGameConfigLoaded()) return false
            val preferences = context.getSharedPreferences("launcher", Context.MODE_PRIVATE)
            var changed = false
            fun put(key: String, value: Int) {
                if (NativeConfig.getInt(key, true) != value) {
                    NativeConfig.setInt(key, value)
                    changed = true
                }
            }

            val tag = languageTag(context)
            val base = tag.substringBefore('-')
            val appLanguage = appLanguages.indexOf(tag).takeIf { it >= 0 }
                ?: appLanguages.indexOf(base).takeIf { it >= 0 }
            appLanguage?.let { put(IntSetting.APP_LANGUAGE.key, it) }
            (gameLanguages[tag] ?: gameLanguages[base])?.let {
                put(IntSetting.LANGUAGE_INDEX.key, it)
            }

            val region = when (preferences.getString("region", null)) {
                "中国大陆", "中国大陆 / Mainland China", "中国", "mainland_china", "CN" -> 4
                "香港 / 台湾 / 韩国", "香港", "台湾", "台灣", "HK", "TW" -> 6
                "韩国", "韓國", "KR" -> 5
                "美洲大陆", "美洲", "US" -> 1
                "欧洲", "EU" -> 2
                "澳大利亚 / 新西兰", "AU" -> 3
                "日本", "JP" -> 0
                else -> null
            }
            region?.let { put(IntSetting.REGION_INDEX.key, it) }
            put(IntSetting.THEME_MODE.key, if (preferences.getBoolean("dark", false)) 2 else 1)

            // Eden's native enum uses this finite alias list, not arbitrary IANA zone IDs.
            val zone = when (preferences.getString("setupDisplayTimeZone", null)) {
                "Asia/Shanghai", "PRC" -> 34
                "Asia/Hong_Kong", "Hongkong" -> 17
                "Asia/Taipei", "ROC" -> 36
                "Asia/Seoul", "ROK" -> 37
                "Asia/Tokyo", "Japan" -> 23
                "Europe/London", "GB" -> 10
                "America/New_York", "EST5EDT" -> 9
                "UTC", "Etc/UTC" -> 42
                else -> null
            }
            zone?.let { put("time_zone_index", it) }
            if (changed) NativeConfig.saveGlobalConfig()
        }
        return true
    }
}

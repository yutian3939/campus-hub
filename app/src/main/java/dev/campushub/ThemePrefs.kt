package dev.campushub

import android.content.Context

/** 应用内主题偏好。 */
enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("浅色"),
    DARK("深色"),
}

/**
 * 主题偏好的本地存储。
 *
 * 用 SharedPreferences 而不是 Keystore —— 这不是敏感信息，
 * 而且需要在 Compose 首帧之前同步读出来，否则启动会闪一下另一个配色。
 */
class ThemePrefs(context: Context) {

    private val sp = context.getSharedPreferences("campus_hub_settings", Context.MODE_PRIVATE)

    var mode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(sp.getString(KEY_THEME, ThemeMode.SYSTEM.name)!!)
        }.getOrDefault(ThemeMode.SYSTEM)
        set(value) {
            sp.edit().putString(KEY_THEME, value.name).apply()
        }

    private companion object {
        const val KEY_THEME = "theme_mode"
    }
}

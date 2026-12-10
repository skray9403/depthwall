package com.skray9403.depthwall.data

import android.content.Context
import android.content.SharedPreferences

enum class ClockStyle(val label: String) {
    EDITORIAL("Editorial"),
    BOLD("Bold"),
    MONO("Mono")
}

data class DepthWallpaperConfig(
    val clockTopRatio: Float = 0.14f,
    val clockColorArgb: Long = 0xFFFFFFFFL,
    val clockStyle: ClockStyle = ClockStyle.EDITORIAL,
    val parallaxEnabled: Boolean = true,
    val hasCustomWallpaper: Boolean = false
)

class DepthConfigStore(context: Context) {
    val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): DepthWallpaperConfig {
        val styleName = prefs.getString(KEY_STYLE, ClockStyle.EDITORIAL.name)
        val style = runCatching { ClockStyle.valueOf(styleName ?: "") }
            .getOrDefault(ClockStyle.EDITORIAL)

        return DepthWallpaperConfig(
            clockTopRatio = prefs.getFloat(KEY_CLOCK_TOP_RATIO, 0.14f).coerceIn(0.06f, 0.45f),
            clockColorArgb = prefs.getLong(KEY_CLOCK_COLOR, 0xFFFFFFFFL),
            clockStyle = style,
            parallaxEnabled = prefs.getBoolean(KEY_PARALLAX, true),
            hasCustomWallpaper = prefs.getBoolean(KEY_HAS_CUSTOM, false)
        )
    }

    fun save(config: DepthWallpaperConfig) {
        prefs.edit()
            .putFloat(KEY_CLOCK_TOP_RATIO, config.clockTopRatio)
            .putLong(KEY_CLOCK_COLOR, config.clockColorArgb)
            .putString(KEY_STYLE, config.clockStyle.name)
            .putBoolean(KEY_PARALLAX, config.parallaxEnabled)
            .putBoolean(KEY_HAS_CUSTOM, config.hasCustomWallpaper)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "depth_wall_config"
        private const val KEY_CLOCK_TOP_RATIO = "clock_top_ratio"
        private const val KEY_CLOCK_COLOR = "clock_color"
        private const val KEY_STYLE = "clock_style"
        private const val KEY_PARALLAX = "parallax_enabled"
        private const val KEY_HAS_CUSTOM = "has_custom_wallpaper"
    }
}

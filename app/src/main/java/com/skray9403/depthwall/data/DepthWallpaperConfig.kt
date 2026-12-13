package com.skray9403.depthwall.data

import android.content.Context
import android.content.Intent
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties

enum class ClockStyle(val label: String) {
    EDITORIAL("Editorial"),
    BOLD("Bold"),
    MONO("Mono")
}

enum class WallpaperMode(val label: String) {
    PHOTO_DEPTH("Depth Photo"),
    VIDEO_SCRUB("Video Scrub"),
    AGSL_AURORA("Aurora"),
    AGSL_SILK("Liquid Silk"),
    AGSL_ECLIPSE("Eclipse"),
    AGSL_TOPO("Topo Lines"),
    AGSL_PRISM("Fluted Prism"),
    MONO_KINETIC("Mono Kinetic");

    val usesShaderPalette: Boolean
        get() = this == AGSL_AURORA ||
            this == AGSL_SILK ||
            this == AGSL_ECLIPSE ||
            this == AGSL_TOPO ||
            this == AGSL_PRISM
}

enum class ShaderPalette(
    val label: String,
    val primaryArgb: Long,
    val secondaryArgb: Long,
    val accentArgb: Long
) {
    OBSIDIAN_CYAN("Cyan", 0xFF040710L, 0xFF0A4D68L, 0xFF56F0EAL),
    SOLAR_EMBER("Ember", 0xFF0C0503L, 0xFF8C2F1BL, 0xFFFFB259L),
    VIOLET_DUSK("Violet", 0xFF070412L, 0xFF4B1D7FL, 0xFFC77DFFL),
    EMERALD_MIST("Emerald", 0xFF030C08L, 0xFF115E48L, 0xFF6EF3B5L),
    MONO_SILVER("Silver", 0xFF000000L, 0xFF3A3D45L, 0xFFEAECEFL)
}

data class DepthWallpaperConfig(
    val wallpaperMode: WallpaperMode = WallpaperMode.AGSL_ECLIPSE,
    val shaderPalette: ShaderPalette = ShaderPalette.OBSIDIAN_CYAN,
    val twoStepUnlockEnabled: Boolean = true,
    val swipeScrubEnabled: Boolean = true,
    val showWallpaperClock: Boolean = false,
    val clockTopRatio: Float = 0.14f,
    val clockColorArgb: Long = 0xFFFFFFFFL,
    val clockStyle: ClockStyle = ClockStyle.EDITORIAL,
    val parallaxEnabled: Boolean = true,
    val hasCustomWallpaper: Boolean = false,
    val hasCustomVideo: Boolean = false,
    val configVersion: Long = 0L
)

class DepthConfigStore(private val context: Context) {

    private val appContext = context.applicationContext
    private val configFile: File = File(appContext.filesDir, CONFIG_FILE_NAME)

    fun load(): DepthWallpaperConfig {
        val props = Properties()
        if (configFile.exists()) {
            runCatching {
                FileInputStream(configFile).use { props.load(it) }
            }
        }

        val mode = runCatching {
            WallpaperMode.valueOf(props.getProperty(KEY_MODE, WallpaperMode.AGSL_ECLIPSE.name))
        }.getOrDefault(WallpaperMode.AGSL_ECLIPSE)

        val palette = runCatching {
            ShaderPalette.valueOf(props.getProperty(KEY_PALETTE, ShaderPalette.OBSIDIAN_CYAN.name))
        }.getOrDefault(ShaderPalette.OBSIDIAN_CYAN)

        val style = runCatching {
            ClockStyle.valueOf(props.getProperty(KEY_STYLE, ClockStyle.EDITORIAL.name))
        }.getOrDefault(ClockStyle.EDITORIAL)

        return DepthWallpaperConfig(
            wallpaperMode = mode,
            shaderPalette = palette,
            twoStepUnlockEnabled = props.getProperty(KEY_TWO_STEP, "true").toBooleanStrictOrNull() ?: true,
            swipeScrubEnabled = props.getProperty(KEY_SWIPE_SCRUB, "true").toBooleanStrictOrNull() ?: true,
            showWallpaperClock = props.getProperty(KEY_SHOW_WALLPAPER_CLOCK, "false").toBooleanStrictOrNull() ?: false,
            clockTopRatio = (props.getProperty(KEY_CLOCK_TOP_RATIO)?.toFloatOrNull() ?: 0.14f)
                .coerceIn(0.06f, 0.45f),
            clockColorArgb = props.getProperty(KEY_CLOCK_COLOR)?.toLongOrNull() ?: 0xFFFFFFFFL,
            clockStyle = style,
            parallaxEnabled = props.getProperty(KEY_PARALLAX, "true").toBooleanStrictOrNull() ?: true,
            hasCustomWallpaper = props.getProperty(KEY_HAS_CUSTOM, "false").toBooleanStrictOrNull() ?: false,
            hasCustomVideo = props.getProperty(KEY_HAS_CUSTOM_VIDEO, "false").toBooleanStrictOrNull() ?: false,
            configVersion = props.getProperty(KEY_VERSION)?.toLongOrNull() ?: 0L
        )
    }

    fun save(config: DepthWallpaperConfig) {
        val stamped = config.copy(configVersion = System.currentTimeMillis())
        val props = Properties().apply {
            setProperty(KEY_MODE, stamped.wallpaperMode.name)
            setProperty(KEY_PALETTE, stamped.shaderPalette.name)
            setProperty(KEY_TWO_STEP, stamped.twoStepUnlockEnabled.toString())
            setProperty(KEY_SWIPE_SCRUB, stamped.swipeScrubEnabled.toString())
            setProperty(KEY_SHOW_WALLPAPER_CLOCK, stamped.showWallpaperClock.toString())
            setProperty(KEY_CLOCK_TOP_RATIO, stamped.clockTopRatio.toString())
            setProperty(KEY_CLOCK_COLOR, stamped.clockColorArgb.toString())
            setProperty(KEY_STYLE, stamped.clockStyle.name)
            setProperty(KEY_PARALLAX, stamped.parallaxEnabled.toString())
            setProperty(KEY_HAS_CUSTOM, stamped.hasCustomWallpaper.toString())
            setProperty(KEY_HAS_CUSTOM_VIDEO, stamped.hasCustomVideo.toString())
            setProperty(KEY_VERSION, stamped.configVersion.toString())
        }

        val tmpFile = File(configFile.parentFile, "$CONFIG_FILE_NAME.tmp")
        runCatching {
            FileOutputStream(tmpFile).use { props.store(it, "DepthWall config") }
            if (!tmpFile.renameTo(configFile)) {
                tmpFile.copyTo(configFile, overwrite = true)
                tmpFile.delete()
            }
        }

        val intent = Intent(ACTION_CONFIG_UPDATED).setPackage(appContext.packageName)
        appContext.sendBroadcast(intent)
    }

    companion object {
        const val ACTION_CONFIG_UPDATED = "com.skray9403.depthwall.ACTION_CONFIG_UPDATED"
        private const val CONFIG_FILE_NAME = "depth_wall_config.properties"
        private const val KEY_MODE = "wallpaper_mode"
        private const val KEY_PALETTE = "shader_palette"
        private const val KEY_TWO_STEP = "two_step_unlock"
        private const val KEY_SWIPE_SCRUB = "swipe_scrub"
        private const val KEY_SHOW_WALLPAPER_CLOCK = "show_wallpaper_clock"
        private const val KEY_CLOCK_TOP_RATIO = "clock_top_ratio"
        private const val KEY_CLOCK_COLOR = "clock_color"
        private const val KEY_STYLE = "clock_style"
        private const val KEY_PARALLAX = "parallax_enabled"
        private const val KEY_HAS_CUSTOM = "has_custom_wallpaper"
        private const val KEY_HAS_CUSTOM_VIDEO = "has_custom_video"
        private const val KEY_VERSION = "config_version"
    }
}

// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.content.Context
import android.content.SharedPreferences

class AppPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("quasi88re_prefs", Context.MODE_PRIVATE)

    var filterId: Int
        get() = prefs.getInt("filter_id", Quasi88Native.FILTER_SUPER_XBR)
        set(v) = prefs.edit().putInt("filter_id", v).apply()

    var aspectMode: Int
        get() = prefs.getInt("aspect_mode", Quasi88Native.ASPECT_4_3)
        set(v) = prefs.edit().putInt("aspect_mode", v).apply()

    var scanlineEnabled: Boolean
        get() = prefs.getBoolean("scanline_enabled", false)
        set(v) = prefs.edit().putBoolean("scanline_enabled", v).apply()

    var scanlineStrength: Float
        get() = prefs.getFloat("scanline_strength", 0.0f)
        set(v) = prefs.edit().putFloat("scanline_strength", v).apply()

    var vignetteStrength: Float
        get() = prefs.getFloat("vignette_strength", 0.08f)
        set(v) = prefs.edit().putFloat("vignette_strength", v).apply()

    var aberrationPx: Float
        get() = prefs.getFloat("aberration_px", 0.2f)
        set(v) = prefs.edit().putFloat("aberration_px", v).apply()

    var curvatureAmount: Float
        get() = prefs.getFloat("curvature_amount", 0.0f)
        set(v) = prefs.edit().putFloat("curvature_amount", v).apply()

    var sharpness: Float
        get() = prefs.getFloat("sharpness", 0.65f)
        set(v) = prefs.edit().putFloat("sharpness", v).apply()

    var maskStrength: Float
        get() = prefs.getFloat("mask_strength", 0.10f)
        set(v) = prefs.edit().putFloat("mask_strength", v).apply()

    var smoothstepEnabled: Boolean
        get() = prefs.getBoolean("smoothstep_enabled", true)
        set(v) = prefs.edit().putBoolean("smoothstep_enabled", v).apply()

    var scanlineNativeHeight: Float
        get() = prefs.getFloat("scanline_height", 400f)
        set(v) = prefs.edit().putFloat("scanline_height", v).apply()

    fun isCrtFilter(id: Int = filterId): Boolean =
        id == Quasi88Native.FILTER_CRT_GAMMA ||
        id == Quasi88Native.FILTER_CRT_LOTTES ||
        id == Quasi88Native.FILTER_CRT_EASYMODE

    fun resetFilterParamsToDefault(id: Int = filterId) {
        scanlineEnabled = false
        scanlineStrength = 0.0f
        curvatureAmount = 0.0f
        sharpness = 0.65f
        smoothstepEnabled = true
        scanlineNativeHeight = 400f
        if (isCrtFilter(id)) {
            vignetteStrength = 0.12f
            aberrationPx = 0.4f
            maskStrength = 0.35f
        } else if (id == Quasi88Native.FILTER_LCD_GRID) {
            vignetteStrength = 0.08f
            aberrationPx = 0.0f
            maskStrength = 0.50f
        } else {
            vignetteStrength = 0.08f
            aberrationPx = 0.2f
            maskStrength = 0.10f
        }
    }

    fun clearFilterEffects() {
        scanlineEnabled = false
        scanlineStrength = 0.0f
        vignetteStrength = 0.0f
        aberrationPx = 0.0f
        curvatureAmount = 0.0f
        sharpness = 0.65f
        maskStrength = 0.0f
        smoothstepEnabled = true
        scanlineNativeHeight = 400f
    }

    // PC-88 hardware configuration
    var basicMode: Int
        get() = prefs.getInt("basic_mode", Quasi88Native.BASIC_V2)
        set(v) = prefs.edit().putInt("basic_mode", v).apply()

    // 0 = 4MHz, 1 = 8MHzS (with wait), 2 = 8MHzH (no wait)
    var clockMode: Int
        get() {
            if (prefs.contains("clock_mode")) {
                return prefs.getInt("clock_mode", Quasi88Native.CLOCK_8MHZ_S)
                    .coerceIn(Quasi88Native.CLOCK_4MHZ, Quasi88Native.CLOCK_8MHZ_H)
            }
            return if (prefs.getBoolean("clock_4mhz", false)) Quasi88Native.CLOCK_4MHZ else Quasi88Native.CLOCK_8MHZ_S
        }
        set(v) = prefs.edit().putInt(
            "clock_mode",
            v.coerceIn(Quasi88Native.CLOCK_4MHZ, Quasi88Native.CLOCK_8MHZ_H)
        ).apply()

    var soundBoard: Int
        get() = prefs.getInt("sound_board", Quasi88Native.SOUND_II)
        set(v) = prefs.edit().putInt("sound_board", v).apply()

    var monitor15kHz: Boolean
        get() = prefs.getBoolean("monitor_15khz", false)
        set(v) = prefs.edit().putBoolean("monitor_15khz", v).apply()

    // Audio DSP live toggles
    var warmLpf: Boolean
        get() = prefs.getBoolean("warm_lpf", true)
        set(v) = prefs.edit().putBoolean("warm_lpf", v).apply()

    var monoAudio: Boolean
        get() = prefs.getBoolean("mono_audio", false)
        set(v) = prefs.edit().putBoolean("mono_audio", v).apply()

    // 0 = BIOS folder font, 1 = BIZ UDGothic (defaults to UD when BIOS/FONT not loaded)
    var fontSource: Int
        get() = prefs.getInt("font_source", Quasi88Native.FONT_SOURCE_BIZUD).coerceIn(0, 1)
        set(v) = prefs.edit().putInt("font_source", v.coerceIn(0, 1)).apply()

    val isFontSourceUserSet: Boolean
        get() = prefs.contains("font_source")

    // 0 = JoyPad, 1 = Numpad 8/2/4/6 + Z/X, 2 = Cursor + Space/RET
    var gamepadMode: Int
        get() = prefs.getInt("gamepad_mode", 0).coerceIn(0, 2)
        set(v) = prefs.edit().putInt("gamepad_mode", v.coerceIn(0, 2)).apply()

    // 0 = Japanese, 1 = English, 2 = Simplified Chinese
    var uiLanguage: Int
        get() = prefs.getInt("ui_language", 0).coerceIn(0, 2)
        set(v) = prefs.edit().putInt("ui_language", v.coerceIn(0, 2)).apply()

    var dualScreenEnabled: Boolean
        get() = prefs.getBoolean("dual_screen_enabled", true)
        set(v) = prefs.edit().putBoolean("dual_screen_enabled", v).apply()

    var swapDisplays: Boolean
        get() = prefs.getBoolean("swap_displays", false)
        set(v) = prefs.edit().putBoolean("swap_displays", v).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean("haptic_feedback", true)
        set(v) = prefs.edit().putBoolean("haptic_feedback", v).apply()

    var stickyModifiers: Boolean
        get() = prefs.getBoolean("sticky_modifiers", true)
        set(v) = prefs.edit().putBoolean("sticky_modifiers", v).apply()

    var singleScreenShowKeyboard: Boolean
        get() = prefs.getBoolean("single_show_kb", true)
        set(v) = prefs.edit().putBoolean("single_show_kb", v).apply()

    var bottomTab: Int
        get() = prefs.getInt("bottom_tab", 0).coerceIn(0, 2)
        set(v) = prefs.edit().putInt("bottom_tab", v.coerceIn(0, 2)).apply()

    var stateSaveTreeUri: String?
        get() = prefs.getString("state_save_tree_uri", null)
        set(v) {
            if (v.isNullOrEmpty()) prefs.edit().remove("state_save_tree_uri").apply()
            else prefs.edit().putString("state_save_tree_uri", v).apply()
        }

    var biosFolderTreeUri: String?
        get() = prefs.getString("bios_folder_tree_uri", null)
        set(v) {
            if (v.isNullOrEmpty()) prefs.edit().remove("bios_folder_tree_uri").apply()
            else prefs.edit().putString("bios_folder_tree_uri", v).apply()
        }

    var lastMediaFolderUri: String?
        get() = prefs.getString("last_media_folder_uri", null)
        set(v) {
            if (v.isNullOrEmpty()) prefs.edit().remove("last_media_folder_uri").apply()
            else prefs.edit().putString("last_media_folder_uri", v).apply()
        }

    var fdd1FolderUri: String?
        get() = prefs.getString("fdd1_folder_uri", null)
        set(v) {
            if (v.isNullOrEmpty()) prefs.edit().remove("fdd1_folder_uri").apply()
            else prefs.edit().putString("fdd1_folder_uri", v).apply()
        }
}

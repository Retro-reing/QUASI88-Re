// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

object Quasi88Native {
    init {
        System.loadLibrary("quasi88re")
    }

    // Speed modes
    const val SPEED_NORMAL = 0
    const val SPEED_FF_2X_BGM = 1
    const val SPEED_SKIP_MAX = 2

    // Font sources
    const val FONT_SOURCE_BIOS = 0
    const val FONT_SOURCE_BIZUD = 1

    // Shader filters (shared with NP2 KAI | Re / X68K | Re)
    const val FILTER_NEAREST = 0
    const val FILTER_SHARP_BILINEAR = 1
    const val FILTER_SUPER_XBR = 2
    const val FILTER_XBR_LV2 = 3
    const val FILTER_SCALE2X = 4
    const val FILTER_JINC2_SHARPER = 5
    const val FILTER_CRT_GAMMA = 6
    const val FILTER_CRT_LOTTES = 7
    const val FILTER_CRT_EASYMODE = 8
    const val FILTER_LCD_GRID = 9

    // Aspect modes
    const val ASPECT_4_3 = 0
    const val ASPECT_16_10 = 1
    const val ASPECT_INTEGER = 2
    const val ASPECT_STRETCH = 3

    // PC-88 BASIC modes (matches QUASI88 initval.h)
    const val BASIC_AUTO = -1
    const val BASIC_N = 0
    const val BASIC_V1S = 1
    const val BASIC_V1H = 2
    const val BASIC_V2 = 3

    // PC-88 Clock modes
    const val CLOCK_4MHZ = 0
    const val CLOCK_8MHZ_S = 1
    const val CLOCK_8MHZ_H = 2

    // PC-88 Sound boards (matches QUASI88 initval.h)
    const val SOUND_I = 0   // OPN (YM2203)
    const val SOUND_II = 1  // OPNA (YM2608)

    // ROM mask bits
    const val ROM_N88 = 1 shl 0
    const val ROM_EXT = 1 shl 1
    const val ROM_N88N = 1 shl 2
    const val ROM_DISK = 1 shl 3
    const val ROM_FONT = 1 shl 4
    const val ROM_KANJI1 = 1 shl 5
    const val ROM_KANJI2 = 1 shl 6
    const val ROM_RHYTHM = 1 shl 7

    // Rhythm status mask (from nativeGetRhythmStatus)
    const val RHYTHM_WAV_MASK = 0x3F
    const val RHYTHM_BINARY_BIT = 1 shl 8

    // Status flags
    const val STATUS_FD1_ACTIVE = 1 shl 0
    const val STATUS_FD2_ACTIVE = 1 shl 1
    const val STATUS_FD1_MOUNTED = 1 shl 2
    const val STATUS_FD2_MOUNTED = 1 shl 3
    const val STATUS_CAPS_LED = 1 shl 4
    const val STATUS_KANA_LED = 1 shl 5
    const val STATUS_CORE_RUNNING = 1 shl 6
    const val STATUS_TAPE_MOUNTED = 1 shl 7

    external fun nativeInit(baseDir: String): Boolean
    external fun nativeShutdown()
    external fun nativeReset()
    external fun nativeRescanRoms()
    external fun nativeSetPaused(paused: Boolean)
    external fun nativeSetSpeedMode(mode: Int)
    external fun nativeGetActualSpeedX100(): Int
    external fun nativeSetAudioDsp(warmLpf: Boolean, mono: Boolean)
    external fun nativeEnsureAudioRunning()
    external fun nativeReopenAudioStream()
    external fun nativeApplyHardwareConfig(
        basicMode: Int,
        clockMode: Int,
        soundBoard: Int,
        monitor15kHz: Boolean
    )
    external fun nativeSetSoundBoardLive(soundBoard: Int)
    external fun nativeSetMouseActive(active: Boolean)

    external fun nativeMountFdd(drive: Int, path: String, imageIndex: Int, readOnly: Boolean): Boolean
    external fun nativeUnmountFdd(drive: Int)
    external fun nativeGetDiskImageCount(drive: Int): Int
    external fun nativeGetDiskImageName(drive: Int, imageIndex: Int): String
    external fun nativeGetCurrentDiskImage(drive: Int): Int
    external fun nativeSelectDiskImage(drive: Int, imageIndex: Int): Boolean
    external fun nativeGetMountedFddPath(drive: Int): String

    external fun nativeMountTape(path: String): Boolean
    external fun nativeUnmountTape()
    external fun nativeRewindTape(): Boolean
    external fun nativeGetMountedTapePath(): String
    external fun nativeGetRhythmStatus(): Int

    external fun nativeSaveState(path: String): Boolean
    external fun nativeLoadState(path: String): Boolean

    external fun nativeSetUdFontData(
        ank: ByteArray,
        kanji1: ByteArray,
        kanji2: ByteArray,
        ankMask: ByteArray,
        kanji1Mask: ByteArray,
        kanji2Mask: ByteArray
    )
    external fun nativeSetFontSource(source: Int)

    external fun nativeSetKeyMatrix(port: Int, bit: Int, pressed: Boolean)
    external fun nativeToggleLockKey(port: Int, bit: Int): Boolean
    external fun nativeSetJoyState(joyBits: Int)
    external fun nativeAddMouseDelta(dx: Int, dy: Int)
    external fun nativeSetMouseButtons(mask: Int)

    external fun nativeGetRomStatusMask(): Int
    external fun nativeGetStatusFlags(): Int

    external fun nativeSetShaderParams(
        filterId: Int,
        aspectMode: Int,
        scanlineStrength: Float,
        vignetteStrength: Float,
        aberrationPx: Float,
        curvatureAmount: Float,
        sharpness: Float,
        maskStrength: Float,
        smoothstepEnabled: Boolean,
        scanlineNativeHeight: Float
    )

    external fun nativeOnSurfaceCreated()
    external fun nativeOnSurfaceChanged(w: Int, h: Int)
    external fun nativeOnDrawFrame()
}

// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.content.Context

object UiStrings {
    const val LANG_JA = 0
    const val LANG_EN = 1
    const val LANG_ZH = 2

    fun lang(context: Context): Int = EmulatorController.getPrefs(context).uiLanguage

    fun t(lang: Int, ja: String, enText: String, zhText: String): String = when (lang) {
        LANG_EN -> enText
        LANG_ZH -> zhText
        else -> ja
    }

    // ---- Drives / Cassette Tape UI Strings (0=JA / 1=EN / 2=ZH) ----
    fun drivesCardTitle(lang: Int): String = t(
        lang,
        "ドライブ (FDD 1・2 / カセットテープ)",
        "Drives (FDD 1-2 / Cassette Tape)",
        "驱动器 (FDD 1-2 / 磁带)"
    )

    fun tapeSelectButton(lang: Int): String = t(
        lang,
        "テープ選択 (.t88/.cmt)",
        "Select Tape (.t88/.cmt)",
        "选择磁带 (.t88/.cmt)"
    )

    fun tapeRewindButton(lang: Int): String = t(
        lang,
        "巻戻し",
        "Rewind",
        "倒带"
    )

    fun tapeEjectButton(lang: Int): String = t(
        lang,
        "取出し",
        "Eject",
        "弹出"
    )

    fun tapeStatusLabel(lang: Int, fileName: String?): String {
        val empty = t(lang, "(空)", "(Empty)", "(空)")
        return if (!fileName.isNullOrEmpty()) "TAPE: $fileName" else "TAPE: $empty"
    }

    fun tapeMountedToast(lang: Int, fileName: String): String = t(
        lang,
        "TAPE: $fileName をセットしました",
        "TAPE: Mounted $fileName",
        "TAPE: 已挂载 $fileName"
    )

    fun tapeMountFailedToast(lang: Int, fileName: String): String = t(
        lang,
        "テープの読込に失敗しました: $fileName",
        "Failed to load tape: $fileName",
        "磁带加载失败: $fileName"
    )

    fun tapeUnsupportedExtToast(lang: Int, fileName: String): String = t(
        lang,
        "未対応の拡張子です (.t88/.cmt のみ): $fileName",
        "Unsupported format (.t88/.cmt only): $fileName",
        "不支持的格式 (仅限 .t88/.cmt): $fileName"
    )

    fun tapeEjectedToast(lang: Int): String = t(
        lang,
        "テープを取り出しました",
        "Tape ejected",
        "已弹出磁带"
    )

    fun tapeRewoundToast(lang: Int): String = t(
        lang,
        "テープを先頭へ巻き戻しました",
        "Tape rewound to start",
        "磁带已倒回开头"
    )

    fun tapeRewindFailedToast(lang: Int): String = t(
        lang,
        "テープの巻き戻しに失敗しました",
        "Failed to rewind tape",
        "磁带倒带失败"
    )

    fun tapeNotInsertedToast(lang: Int): String = t(
        lang,
        "テープが挿入されていません",
        "No tape inserted",
        "未插入磁带"
    )

    // ---- YM2608 Rhythm Sound & ROM Folder Strings (0=JA / 1=EN / 2=ZH) ----
    fun rhythmStatusText(lang: Int, statusMask: Int): String {
        val wavCount = Integer.bitCount(statusMask and Quasi88Native.RHYTHM_WAV_MASK)
        val hasBin = (statusMask and Quasi88Native.RHYTHM_BINARY_BIT) != 0
        val label = t(lang, "リズム音源", "Rhythm", "节奏音源")
        return when {
            wavCount > 0 && hasBin -> t(
                lang,
                "$label: WAV $wavCount/6 + バイナリ読込済",
                "$label: WAV $wavCount/6 + Binary Loaded",
                "$label: WAV $wavCount/6 + 二进制已加载"
            )
            wavCount > 0 -> t(
                lang,
                "$label: WAV $wavCount/6 読込済",
                "$label: WAV $wavCount/6 Loaded",
                "$label: WAV $wavCount/6 已加载"
            )
            hasBin -> t(
                lang,
                "$label: バイナリ読込済",
                "$label: Binary Loaded",
                "$label: 二进制已加载"
            )
            else -> t(
                lang,
                "$label: 未読込",
                "$label: Not Loaded",
                "$label: 未加载"
            )
        }
    }

    fun romFolderButton(lang: Int): String = t(
        lang,
        "BIOS / FONTフォルダを選択 (N88.ROM / DISK.ROM / FONT.ROM / KANJI1・2 / 2608_*.wav)",
        "Select BIOS / FONT Folder (N88.ROM / DISK.ROM / FONT.ROM / KANJI1-2 / 2608_*.wav)",
        "选择 BIOS / FONT 文件夹 (N88.ROM / DISK.ROM / FONT.ROM / KANJI1-2 / 2608_*.wav)"
    )

    fun gamepadMappingHint(lang: Int, mode: Int): String = when (mode) {
        0 -> t(
            lang,
            "割当: 十字/スティック=Joy方向  A/X=Btn1  B/Y=Btn2  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)",
            "Map: D-Pad/Stick=Joy  A/X=Btn1  B/Y=Btn2  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)",
            "映射: 方向键/摇杆=摇杆方向  A/X=按键1  B/Y=按键2  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)"
        )
        1 -> t(
            lang,
            "割当: 十字/スティック=テンキー8/2/4/6  A=Z  B=X  X=SPACE  Y=RET  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)",
            "Map: D-Pad/Stick=Num 8/2/4/6  A=Z  B=X  X=SPACE  Y=RET  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)",
            "映射: 方向键/摇杆=小键盘8/2/4/6  A=Z  B=X  X=SPACE  Y=RET  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)"
        )
        else -> t(
            lang,
            "割当: 十字/スティック=カーソル↑↓←→  A=SPACE  B=RET  X=ESC  Y=SHIFT  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)",
            "Map: D-Pad/Stick=Arrows  A=SPACE  B=RET  X=ESC  Y=SHIFT  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)",
            "映射: 方向键/摇杆=方向键↑↓←→  A=SPACE  B=RET  X=ESC  Y=SHIFT  (L1=FF / R1=SHIFT / START=RET / SELECT=ESC)"
        )
    }

    fun filterName(info: EmulatorController.FilterInfo, lang: Int): String {
        if (lang == LANG_JA) return info.name
        if (lang == LANG_ZH) {
            return when (info.id) {
                Quasi88Native.FILTER_NEAREST -> "Nearest (原始像素)"
                Quasi88Native.FILTER_SHARP_BILINEAR -> "Sharp Bilinear"
                Quasi88Native.FILTER_SUPER_XBR -> "Super-xBR 2-Pass (超分辨率)"
                Quasi88Native.FILTER_XBR_LV2 -> "xBR-lv2 (超分辨率)"
                Quasi88Native.FILTER_SCALE2X -> "Scale2x / EPX"
                Quasi88Native.FILTER_JINC2_SHARPER -> "Jinc2-Sharper"
                Quasi88Native.FILTER_CRT_GAMMA -> "PC-88 CRT (伽马校正)"
                Quasi88Native.FILTER_CRT_LOTTES -> "CRT-Lottes"
                Quasi88Native.FILTER_CRT_EASYMODE -> "CRT-Easymode"
                Quasi88Native.FILTER_LCD_GRID -> "LCD-Grid"
                else -> info.name
            }
        }
        return when (info.id) {
            Quasi88Native.FILTER_NEAREST -> "Nearest (Pixel)"
            Quasi88Native.FILTER_SHARP_BILINEAR -> "Sharp Bilinear"
            Quasi88Native.FILTER_SUPER_XBR -> "Super-xBR 2-Pass (Hi-Res)"
            Quasi88Native.FILTER_XBR_LV2 -> "xBR-lv2 (Hi-Res)"
            Quasi88Native.FILTER_SCALE2X -> "Scale2x / EPX"
            Quasi88Native.FILTER_JINC2_SHARPER -> "Jinc2-Sharper"
            Quasi88Native.FILTER_CRT_GAMMA -> "PC-88 CRT (Gamma)"
            Quasi88Native.FILTER_CRT_LOTTES -> "CRT-Lottes"
            Quasi88Native.FILTER_CRT_EASYMODE -> "CRT-Easymode"
            Quasi88Native.FILTER_LCD_GRID -> "LCD-Grid"
            else -> info.name
        }
    }

    fun filterDesc(info: EmulatorController.FilterInfo, lang: Int): String {
        if (lang == LANG_JA) return info.shortDesc
        if (lang == LANG_ZH) {
            return when (info.id) {
                Quasi88Native.FILTER_NEAREST -> "无插值锐利像素显示"
                Quasi88Native.FILTER_SHARP_BILINEAR -> "整数预缩放，极低模糊清晰显示"
                Quasi88Native.FILTER_SUPER_XBR -> "双通道斜向插值与边缘增强"
                Quasi88Native.FILTER_XBR_LV2 -> "5x5 邻域边缘检测高清缩放"
                Quasi88Native.FILTER_SCALE2X -> "面向像素画的2倍边缘插值"
                Quasi88Native.FILTER_JINC2_SHARPER -> "高质量窗函数Sinc插值 (汉字/CG)"
                Quasi88Native.FILTER_CRT_GAMMA -> "带 EOTF/OETF 伽马校正的锐利 CRT"
                Quasi88Native.FILTER_CRT_LOTTES -> "高斯扫描线与光栅曲面效果"
                Quasi88Native.FILTER_CRT_EASYMODE -> "文字清晰的 PC 显示器风格 CRT"
                Quasi88Native.FILTER_LCD_GRID -> "掌机风格 RGB 子像素网格"
                else -> info.shortDesc
            }
        }
        return when (info.id) {
            Quasi88Native.FILTER_NEAREST -> "Crisp integer-free raw pixels"
            Quasi88Native.FILTER_SHARP_BILINEAR -> "Integer prescale with minimal blur"
            Quasi88Native.FILTER_SUPER_XBR -> "2-pass diagonal & edge enhancement"
            Quasi88Native.FILTER_XBR_LV2 -> "5x5 edge-directed hi-res scaling"
            Quasi88Native.FILTER_SCALE2X -> "2x pixel-art edge interpolation"
            Quasi88Native.FILTER_JINC2_SHARPER -> "Windowed-Sinc upscale (Kanji/CG)"
            Quasi88Native.FILTER_CRT_GAMMA -> "Sharp CRT with EOTF/OETF gamma"
            Quasi88Native.FILTER_CRT_LOTTES -> "Gaussian scanlines & aperture grille"
            Quasi88Native.FILTER_CRT_EASYMODE -> "Readable sharp PC-monitor CRT"
            Quasi88Native.FILTER_LCD_GRID -> "Handheld-style RGB subpixel grid"
            else -> info.shortDesc
        }
    }
}

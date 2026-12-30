package com.quasi88re.clean

import android.view.KeyEvent

object PC88KeyMatrix {

    enum class KeyStyle {
        NORMAL,
        MODIFIER,
        FUNCTION,
        ACTION,
        TOGGLE,
        SPACEBAR
    }

    data class KeyDef(
        val id: String,
        val port: Int,
        val bit: Int,
        val primary: String,
        val shift: String? = null,
        val kana: String? = null,
        val widthWeight: Float = 1.0f,
        val style: KeyStyle = KeyStyle.NORMAL,
        val isToggle: Boolean = false,
        val isStickyModifier: Boolean = false
    )

    // Helper for quick definition
    private fun k(
        port: Int,
        bit: Int,
        primary: String,
        shift: String? = null,
        kana: String? = null,
        w: Float = 1.0f,
        style: KeyStyle = KeyStyle.NORMAL,
        toggle: Boolean = false,
        sticky: Boolean = false
    ): KeyDef {
        val id = "${port}_${bit}_${primary}"
        return KeyDef(id, port, bit, primary, shift, kana, w, style, toggle, sticky)
    }

    // Full PC-8801mkIISR layout optimized for 16:9 / 16:10 / 4:3 bottom display (5 rows + function strip)
    val FULL_ROWS: List<List<KeyDef>> = listOf(
        // Row 0: System + Function keys (f.1 - f.10, ROLL, INS, DEL, CLR)
        listOf(
            k(0x09, 0, "STOP", w = 1.15f, style = KeyStyle.ACTION),
            k(0x0a, 4, "COPY", w = 1.1f, style = KeyStyle.MODIFIER),
            k(0x09, 1, "f.1", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x09, 2, "f.2", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x09, 3, "f.3", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x09, 4, "f.4", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x09, 5, "f.5", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x0c, 0, "f.6", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x0c, 1, "f.7", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x0c, 2, "f.8", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x0c, 3, "f.9", w = 1.0f, style = KeyStyle.FUNCTION),
            k(0x0c, 4, "f.10", w = 1.05f, style = KeyStyle.FUNCTION),
            k(0x0b, 1, "R.UP", w = 1.0f, style = KeyStyle.MODIFIER),
            k(0x0b, 0, "R.DN", w = 1.0f, style = KeyStyle.MODIFIER),
            k(0x0c, 6, "INS", w = 0.95f, style = KeyStyle.MODIFIER),
            k(0x0c, 7, "DEL", w = 0.95f, style = KeyStyle.MODIFIER),
            k(0x08, 0, "CLR", w = 1.0f, style = KeyStyle.MODIFIER)
        ),
        // Row 1: ESC, 1..0, -, ^, ¥, BS
        listOf(
            k(0x09, 7, "ESC", w = 1.15f, style = KeyStyle.ACTION),
            k(0x06, 1, "1", "!", "ヌ"),
            k(0x06, 2, "2", "\"", "フ"),
            k(0x06, 3, "3", "#", "ア"),
            k(0x06, 4, "4", "$", "ウ"),
            k(0x06, 5, "5", "%", "エ"),
            k(0x06, 6, "6", "&", "オ"),
            k(0x06, 7, "7", "'", "ヤ"),
            k(0x07, 0, "8", "(", "ユ"),
            k(0x07, 1, "9", ")", "ヨ"),
            k(0x06, 0, "0", null, "ワ"),
            k(0x05, 7, "-", "=", "ホ"),
            k(0x05, 6, "^", "~", "ヘ"),
            k(0x05, 4, "¥", "|", "ー"),
            k(0x08, 3, "BS", w = 1.45f, style = KeyStyle.MODIFIER)
        ),
        // Row 2: TAB, Q..P, @, [, RETURN (top/full)
        listOf(
            k(0x0a, 0, "TAB", w = 1.35f, style = KeyStyle.MODIFIER),
            k(0x04, 1, "Q", null, "タ"),
            k(0x04, 7, "W", null, "テ"),
            k(0x02, 5, "E", null, "イ"),
            k(0x04, 2, "R", null, "ス"),
            k(0x04, 4, "T", null, "カ"),
            k(0x05, 1, "Y", null, "ン"),
            k(0x04, 5, "U", null, "ナ"),
            k(0x03, 1, "I", null, "ニ"),
            k(0x03, 7, "O", null, "ラ"),
            k(0x04, 0, "P", null, "セ"),
            k(0x02, 0, "@", "`", "゛"),
            k(0x05, 3, "[", "{", "゜"),
            k(0x0e, 0, "RET", w = 1.85f, style = KeyStyle.ACTION)
        ),
        // Row 3: CTRL, A..L, ;, :, ], HELP
        listOf(
            k(0x08, 7, "CTRL", w = 1.55f, style = KeyStyle.MODIFIER, sticky = true),
            k(0x02, 1, "A", null, "チ"),
            k(0x04, 3, "S", null, "ト"),
            k(0x02, 4, "D", null, "シ"),
            k(0x02, 6, "F", null, "ハ"),
            k(0x02, 7, "G", null, "キ"),
            k(0x03, 0, "H", null, "ク"),
            k(0x03, 2, "J", null, "マ"),
            k(0x03, 3, "K", null, "ノ"),
            k(0x03, 4, "L", null, "リ"),
            k(0x07, 3, ";", "+", "レ"),
            k(0x07, 2, ":", "*", "ケ"),
            k(0x05, 5, "]", "}", "ム"),
            k(0x0a, 3, "HELP", w = 1.35f, style = KeyStyle.MODIFIER)
        ),
        // Row 4: SHIFT, Z..M, ,, ., /, _, SHIFT, ↑
        listOf(
            k(0x0e, 2, "SHIFT", w = 1.75f, style = KeyStyle.MODIFIER, sticky = true),
            k(0x05, 2, "Z", null, "ツ"),
            k(0x05, 0, "X", null, "サ"),
            k(0x02, 3, "C", null, "ソ"),
            k(0x04, 6, "V", null, "ヒ"),
            k(0x02, 2, "B", null, "コ"),
            k(0x03, 6, "N", null, "ミ"),
            k(0x03, 5, "M", null, "モ"),
            k(0x07, 4, ",", "<", "ネ"),
            k(0x07, 5, ".", ">", "ル"),
            k(0x07, 6, "/", "?", "メ"),
            k(0x07, 7, "_", null, "ロ"),
            k(0x0e, 3, "SHIFT", w = 1.25f, style = KeyStyle.MODIFIER, sticky = true),
            k(0x08, 1, "↑", w = 1.15f, style = KeyStyle.MODIFIER)
        ),
        // Row 5: CAPS, カナ, GRPH, 変換, SPACE, 決定, PC, ←, ↓, →
        listOf(
            k(0x0a, 7, "CAPS", w = 1.15f, style = KeyStyle.TOGGLE, toggle = true),
            k(0x08, 5, "カナ", w = 1.15f, style = KeyStyle.TOGGLE, toggle = true),
            k(0x08, 4, "GRPH", w = 1.25f, style = KeyStyle.MODIFIER, sticky = true),
            k(0x0d, 0, "変換", w = 1.1f, style = KeyStyle.MODIFIER),
            k(0x09, 6, "SPACE", w = 4.6f, style = KeyStyle.SPACEBAR),
            k(0x0d, 1, "決定", w = 1.1f, style = KeyStyle.MODIFIER),
            k(0x0d, 2, "PC", w = 0.9f, style = KeyStyle.MODIFIER),
            k(0x0a, 2, "←", w = 1.1f, style = KeyStyle.MODIFIER),
            k(0x0a, 1, "↓", w = 1.1f, style = KeyStyle.MODIFIER),
            k(0x08, 2, "→", w = 1.1f, style = KeyStyle.MODIFIER)
        )
    )

    fun mapAndroidKeyCode(keyCode: Int): KeyDef? {
        return when (keyCode) {
            KeyEvent.KEYCODE_A -> KeyDef("hw_a", 0x02, 1, "A")
            KeyEvent.KEYCODE_B -> KeyDef("hw_b", 0x02, 2, "B")
            KeyEvent.KEYCODE_C -> KeyDef("hw_c", 0x02, 3, "C")
            KeyEvent.KEYCODE_D -> KeyDef("hw_d", 0x02, 4, "D")
            KeyEvent.KEYCODE_E -> KeyDef("hw_e", 0x02, 5, "E")
            KeyEvent.KEYCODE_F -> KeyDef("hw_f", 0x02, 6, "F")
            KeyEvent.KEYCODE_G -> KeyDef("hw_g", 0x02, 7, "G")
            KeyEvent.KEYCODE_H -> KeyDef("hw_h", 0x03, 0, "H")
            KeyEvent.KEYCODE_I -> KeyDef("hw_i", 0x03, 1, "I")
            KeyEvent.KEYCODE_J -> KeyDef("hw_j", 0x03, 2, "J")
            KeyEvent.KEYCODE_K -> KeyDef("hw_k", 0x03, 3, "K")
            KeyEvent.KEYCODE_L -> KeyDef("hw_l", 0x03, 4, "L")
            KeyEvent.KEYCODE_M -> KeyDef("hw_m", 0x03, 5, "M")
            KeyEvent.KEYCODE_N -> KeyDef("hw_n", 0x03, 6, "N")
            KeyEvent.KEYCODE_O -> KeyDef("hw_o", 0x03, 7, "O")
            KeyEvent.KEYCODE_P -> KeyDef("hw_p", 0x04, 0, "P")
            KeyEvent.KEYCODE_Q -> KeyDef("hw_q", 0x04, 1, "Q")
            KeyEvent.KEYCODE_R -> KeyDef("hw_r", 0x04, 2, "R")
            KeyEvent.KEYCODE_S -> KeyDef("hw_s", 0x04, 3, "S")
            KeyEvent.KEYCODE_T -> KeyDef("hw_t", 0x04, 4, "T")
            KeyEvent.KEYCODE_U -> KeyDef("hw_u", 0x04, 5, "U")
            KeyEvent.KEYCODE_V -> KeyDef("hw_v", 0x04, 6, "V")
            KeyEvent.KEYCODE_W -> KeyDef("hw_w", 0x04, 7, "W")
            KeyEvent.KEYCODE_X -> KeyDef("hw_x", 0x05, 0, "X")
            KeyEvent.KEYCODE_Y -> KeyDef("hw_y", 0x05, 1, "Y")
            KeyEvent.KEYCODE_Z -> KeyDef("hw_z", 0x05, 2, "Z")

            KeyEvent.KEYCODE_0 -> KeyDef("hw_0", 0x06, 0, "0")
            KeyEvent.KEYCODE_1 -> KeyDef("hw_1", 0x06, 1, "1")
            KeyEvent.KEYCODE_2 -> KeyDef("hw_2", 0x06, 2, "2")
            KeyEvent.KEYCODE_3 -> KeyDef("hw_3", 0x06, 3, "3")
            KeyEvent.KEYCODE_4 -> KeyDef("hw_4", 0x06, 4, "4")
            KeyEvent.KEYCODE_5 -> KeyDef("hw_5", 0x06, 5, "5")
            KeyEvent.KEYCODE_6 -> KeyDef("hw_6", 0x06, 6, "6")
            KeyEvent.KEYCODE_7 -> KeyDef("hw_7", 0x06, 7, "7")
            KeyEvent.KEYCODE_8 -> KeyDef("hw_8", 0x07, 0, "8")
            KeyEvent.KEYCODE_9 -> KeyDef("hw_9", 0x07, 1, "9")

            KeyEvent.KEYCODE_NUMPAD_0 -> KeyDef("hw_n0", 0x00, 0, "N0")
            KeyEvent.KEYCODE_NUMPAD_1 -> KeyDef("hw_n1", 0x00, 1, "N1")
            KeyEvent.KEYCODE_NUMPAD_2 -> KeyDef("hw_n2", 0x00, 2, "N2")
            KeyEvent.KEYCODE_NUMPAD_3 -> KeyDef("hw_n3", 0x00, 3, "N3")
            KeyEvent.KEYCODE_NUMPAD_4 -> KeyDef("hw_n4", 0x00, 4, "N4")
            KeyEvent.KEYCODE_NUMPAD_5 -> KeyDef("hw_n5", 0x00, 5, "N5")
            KeyEvent.KEYCODE_NUMPAD_6 -> KeyDef("hw_n6", 0x00, 6, "N6")
            KeyEvent.KEYCODE_NUMPAD_7 -> KeyDef("hw_n7", 0x00, 7, "N7")
            KeyEvent.KEYCODE_NUMPAD_8 -> KeyDef("hw_n8", 0x01, 0, "N8")
            KeyEvent.KEYCODE_NUMPAD_9 -> KeyDef("hw_n9", 0x01, 1, "N9")
            KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> KeyDef("hw_nm", 0x01, 2, "N*")
            KeyEvent.KEYCODE_NUMPAD_ADD -> KeyDef("hw_na", 0x01, 3, "N+")
            KeyEvent.KEYCODE_NUMPAD_DOT -> KeyDef("hw_nd", 0x01, 6, "N.")
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> KeyDef("hw_ns", 0x0a, 5, "N-")
            KeyEvent.KEYCODE_NUMPAD_DIVIDE -> KeyDef("hw_nv", 0x0a, 6, "N/")
            KeyEvent.KEYCODE_NUMPAD_ENTER -> KeyDef("hw_ne", 0x0e, 1, "NRET")

            KeyEvent.KEYCODE_ENTER -> KeyDef("hw_ret", 0x0e, 0, "RET")
            KeyEvent.KEYCODE_SPACE -> KeyDef("hw_spc", 0x09, 6, "SPACE")
            KeyEvent.KEYCODE_ESCAPE -> KeyDef("hw_esc", 0x09, 7, "ESC")
            KeyEvent.KEYCODE_TAB -> KeyDef("hw_tab", 0x0a, 0, "TAB")
            KeyEvent.KEYCODE_DEL -> KeyDef("hw_bs", 0x08, 3, "BS")
            KeyEvent.KEYCODE_FORWARD_DEL -> KeyDef("hw_del", 0x0c, 7, "DEL")
            KeyEvent.KEYCODE_INSERT -> KeyDef("hw_ins", 0x0c, 6, "INS")
            KeyEvent.KEYCODE_MOVE_HOME -> KeyDef("hw_clr", 0x08, 0, "CLR")
            KeyEvent.KEYCODE_MOVE_END -> KeyDef("hw_hlp", 0x0a, 3, "HELP")
            KeyEvent.KEYCODE_PAGE_UP -> KeyDef("hw_rup", 0x0b, 1, "RUP")
            KeyEvent.KEYCODE_PAGE_DOWN -> KeyDef("hw_rdn", 0x0b, 0, "RDN")

            KeyEvent.KEYCODE_SHIFT_LEFT -> KeyDef("hw_lsh", 0x0e, 2, "LSHIFT")
            KeyEvent.KEYCODE_SHIFT_RIGHT -> KeyDef("hw_rsh", 0x0e, 3, "RSHIFT")
            KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> KeyDef("hw_ctl", 0x08, 7, "CTRL")
            KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> KeyDef("hw_grph", 0x08, 4, "GRPH")

            KeyEvent.KEYCODE_MINUS -> KeyDef("hw_min", 0x05, 7, "-")
            KeyEvent.KEYCODE_EQUALS -> KeyDef("hw_hat", 0x05, 6, "^")
            KeyEvent.KEYCODE_LEFT_BRACKET -> KeyDef("hw_at", 0x02, 0, "@")
            KeyEvent.KEYCODE_RIGHT_BRACKET -> KeyDef("hw_lb", 0x05, 3, "[")
            KeyEvent.KEYCODE_BACKSLASH -> KeyDef("hw_rb", 0x05, 5, "]")
            KeyEvent.KEYCODE_SEMICOLON -> KeyDef("hw_sc", 0x07, 3, ";")
            KeyEvent.KEYCODE_APOSTROPHE -> KeyDef("hw_cl", 0x07, 2, ":")
            KeyEvent.KEYCODE_COMMA -> KeyDef("hw_cm", 0x07, 4, ",")
            KeyEvent.KEYCODE_PERIOD -> KeyDef("hw_pd", 0x07, 5, ".")
            KeyEvent.KEYCODE_SLASH -> KeyDef("hw_sl", 0x07, 6, "/")

            KeyEvent.KEYCODE_F1 -> KeyDef("hw_f1", 0x09, 1, "F1")
            KeyEvent.KEYCODE_F2 -> KeyDef("hw_f2", 0x09, 2, "F2")
            KeyEvent.KEYCODE_F3 -> KeyDef("hw_f3", 0x09, 3, "F3")
            KeyEvent.KEYCODE_F4 -> KeyDef("hw_f4", 0x09, 4, "F4")
            KeyEvent.KEYCODE_F5 -> KeyDef("hw_f5", 0x09, 5, "F5")
            KeyEvent.KEYCODE_F6 -> KeyDef("hw_f6", 0x0c, 0, "F6")
            KeyEvent.KEYCODE_F7 -> KeyDef("hw_f7", 0x0c, 1, "F7")
            KeyEvent.KEYCODE_F8 -> KeyDef("hw_f8", 0x0c, 2, "F8")
            KeyEvent.KEYCODE_F9 -> KeyDef("hw_f9", 0x0c, 3, "F9")
            KeyEvent.KEYCODE_F10 -> KeyDef("hw_f10", 0x0c, 4, "F10")
            KeyEvent.KEYCODE_F11, KeyEvent.KEYCODE_BREAK -> KeyDef("hw_stop", 0x09, 0, "STOP")
            KeyEvent.KEYCODE_F12 -> KeyDef("hw_copy", 0x0a, 4, "COPY")
            KeyEvent.KEYCODE_CAPS_LOCK -> KeyDef("hw_caps", 0x0a, 7, "CAPS", isToggle = true)
            KeyEvent.KEYCODE_SCROLL_LOCK -> KeyDef("hw_kana", 0x08, 5, "カナ", isToggle = true)

            else -> null
        }
    }
}

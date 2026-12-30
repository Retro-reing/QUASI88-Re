// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

class ControlDeckView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : ScrollView(context, attrs) {

    interface HostCallbacks {
        fun onPickRomFolder()
        fun onPickFddFile(drive: Int)
        fun onPickTapeFile()
        fun onCreateUserDisk()
        fun onPickStateSaveFolder()
        fun onSwapDisplays()
    }

    var callbacks: HostCallbacks? = null

    private val prefs = EmulatorController.getPrefs(context)
    private val container = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(16))
    }

    private val filterButtons = ArrayList<Button>()
    private val aspectButtons = ArrayList<Button>()
    private val basicButtons = ArrayList<Button>()
    private val clockButtons = ArrayList<Button>()
    private val soundButtons = ArrayList<Button>()
    private val monitorButtons = ArrayList<Button>()
    private val gamepadButtons = ArrayList<Button>()
    private val fontButtons = ArrayList<Button>()
    private val languageButtons = ArrayList<Button>()
    private val loadButtons = ArrayList<Button>()
    private val slotLampViews = HashMap<Int, View>()

    private lateinit var stateSaveInfoText: TextView
    private lateinit var stateFolderResetBtn: Button
    private lateinit var biosLoadedBadgeText: TextView
    private lateinit var romStatusText: TextView
    private lateinit var padMappingHintText: TextView
    private lateinit var fdd1StatusText: TextView
    private lateinit var fdd2StatusText: TextView
    private lateinit var tapeStatusText: TextView
    private lateinit var tapeSelectBtn: Button
    private lateinit var tapeRewindBtn: Button
    private lateinit var tapeEjectBtn: Button
    private lateinit var pauseBtn: Button
    private lateinit var ffBtn: Button
    private lateinit var skipBtn: Button
    private lateinit var monoBtn: Button
    private lateinit var warmLpfBtn: Button
    private lateinit var swapBtn: Button

    private lateinit var detailToggleBtn: Button
    private lateinit var detailPanel: LinearLayout
    private var detailExpanded = false
    private var builtLang = -1

    private lateinit var seekScanline: SeekBar
    private lateinit var seekMask: SeekBar
    private lateinit var seekSharpness: SeekBar
    private lateinit var seekCurvature: SeekBar
    private lateinit var seekVignette: SeekBar
    private lateinit var seekAberration: SeekBar
    private lateinit var smoothCb: CheckBox
    private lateinit var scan400Cb: CheckBox
    private var isSyncingUi = false

    init {
        setBackgroundColor(Color.parseColor("#11141B"))
        addView(container, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        buildUi()
        refreshState()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun t(ja: String, en: String, zh: String): String = UiStrings.t(prefs.uiLanguage, ja, en, zh)

    private fun makeCard(title: String): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1F29"))
                cornerRadius = dp(8).toFloat()
                setStroke(1, Color.parseColor("#2E3748"))
            }
        }
        container.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(8) }
        )
        card.addView(TextView(context).apply {
            text = title
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#93C5FD"))
            setPadding(0, 0, 0, dp(6))
        })
        return card
    }

    private fun makeCardWithWarning(title: String, warning: String): LinearLayout {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A1F29"))
                cornerRadius = dp(8).toFloat()
                setStroke(1, Color.parseColor("#2E3748"))
            }
        }
        container.addView(
            card,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(8) }
        )
        val hdrRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(6))
        }
        hdrRow.addView(TextView(context).apply {
            text = title
            textSize = 13f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#93C5FD"))
        })
        hdrRow.addView(TextView(context).apply {
            text = warning
            textSize = 11f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#F87171"))
            setPadding(dp(8), 0, 0, 0)
        })
        card.addView(hdrRow)
        return card
    }

    private fun makeRow(parent: LinearLayout): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        parent.addView(
            row,
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { bottomMargin = dp(6) }
        )
        return row
    }

    private fun makeChipButton(label: String, onClick: () -> Unit): Button = Button(context).apply {
        text = label
        textSize = 11f
        isAllCaps = false
        setTextColor(Color.WHITE)
        setPadding(dp(8), dp(4), dp(8), dp(4))
        minHeight = dp(34)
        minimumHeight = dp(34)
        setOnClickListener { onClick() }
    }

    private fun styleRole(
        btn: Button,
        role: ButtonTheme.Role,
        active: Boolean,
        customBg: String? = null,
        customStroke: String? = null
    ) {
        ButtonTheme.apply(btn, role, active, resources.displayMetrics.density, customBg, customStroke)
    }

    private fun styleSlotLamp(lamp: View, hasData: Boolean) {
        lamp.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.parseColor(if (hasData) "#22C55E" else "#334155"))
            setStroke(dp(1), Color.parseColor(if (hasData) "#BBF7D0" else "#1E293B"))
        }
    }

    private fun addSlider(
        parent: LinearLayout,
        label: String,
        maxSteps: Int,
        initialStep: Int,
        formatValue: (Int) -> String,
        onChanged: (Int) -> Unit
    ): SeekBar {
        val row = makeRow(parent)
        val lbl = TextView(context).apply {
            text = "$label: ${formatValue(initialStep)}"
            textSize = 11f
            setTextColor(Color.parseColor("#E2E8F0"))
            width = dp(165)
        }
        val seek = SeekBar(context).apply {
            max = maxSteps
            progress = initialStep.coerceIn(0, maxSteps)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    lbl.text = "$label: ${formatValue(p)}"
                    if (fromUser) onChanged(p)
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        row.addView(lbl)
        row.addView(seek, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        return seek
    }

    private fun confirmHardwareReboot(onConfirm: () -> Unit, onCancel: (() -> Unit)? = null) {
        AlertDialog.Builder(context)
            .setMessage(t(
                "設定を変更してPC-88を再起動しますか？",
                "Apply hardware change and reboot PC-88?",
                "确定更改硬件设置并重启 PC-88 吗？"
            ))
            .setPositiveButton("Yes") { _, _ ->
                onConfirm()
                EmulatorController.applyHardwareAndReboot(context)
                refreshState()
            }
            .setNegativeButton("No") { _, _ -> onCancel?.invoke() }
            .setOnCancelListener { onCancel?.invoke() }
            .show()
    }

    private fun confirmSave(slot: Int) {
        if (!EmulatorController.hasActiveMediaForState()) {
            Toast.makeText(
                context,
                t(
                    "ステート保存・読込にはディスクまたはテープを1枚以上挿入してください",
                    "Insert at least one disk or tape to save/load states",
                    "请至少插入一张磁盘或磁带后再保存/读取即时存档"
                ),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        AlertDialog.Builder(context)
            .setMessage(t("Save${slot}にセーブしますか？", "Save state to Save${slot}?", "确定要保存到 Save${slot} 吗？"))
            .setPositiveButton("Yes") { _, _ ->
                val ok = EmulatorController.saveSnapshotSlot(context, slot)
                Toast.makeText(
                    context,
                    if (ok) t("Save${slot}に保存しました", "Saved to Save${slot}", "已保存到 Save${slot}")
                    else t("セーブに失敗しました", "Save failed", "保存失败"),
                    Toast.LENGTH_SHORT
                ).show()
                refreshState()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun confirmLoad(slot: Int) {
        if (!EmulatorController.hasActiveMediaForState()) {
            Toast.makeText(
                context,
                t(
                    "ステート保存・読込にはディスクまたはテープを1枚以上挿入してください",
                    "Insert at least one disk or tape to save/load states",
                    "请至少插入一张磁盘或磁带后再保存/读取即时存档"
                ),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        AlertDialog.Builder(context)
            .setMessage(t("Load${slot}を読み込みますか？", "Load state from Load${slot}?", "确定要读取 Load${slot} 吗？"))
            .setPositiveButton("Yes") { _, _ ->
                val ok = EmulatorController.loadSnapshotSlot(context, slot)
                Toast.makeText(
                    context,
                    if (ok) t("Load${slot}を読み込みました", "Loaded Load${slot}", "已读取 Load${slot}")
                    else t("ロードに失敗しました", "Load failed", "读取失败"),
                    Toast.LENGTH_SHORT
                ).show()
                refreshState()
            }
            .setNegativeButton("No", null)
            .show()
    }

    private fun syncSlidersFromPrefs() {
        isSyncingUi = true
        seekScanline.progress = if (prefs.scanlineEnabled) (prefs.scanlineStrength * 100f).roundToInt() else 0
        seekMask.progress = (prefs.maskStrength * 100f).roundToInt()
        seekSharpness.progress = (prefs.sharpness * 100f).roundToInt()
        seekCurvature.progress = (prefs.curvatureAmount * 100f).roundToInt()
        seekVignette.progress = (prefs.vignetteStrength * 100f).roundToInt()
        seekAberration.progress = (prefs.aberrationPx * 10f).roundToInt()
        smoothCb.isChecked = prefs.smoothstepEnabled
        scan400Cb.isChecked = prefs.scanlineEnabled
        isSyncingUi = false
    }

    private fun showLicensesDialog() {
        val text = buildString {
            try {
                append(context.assets.open("licenses/THIRD_PARTY_LICENSES.txt").bufferedReader().use { it.readText() })
                append("\n\n")
                append(context.assets.open("fonts/BIZUDGothic_OFL.txt").bufferedReader().use { it.readText() })
            } catch (e: Exception) {
                append("Failed to load license text: ${e.message}")
            }
        }
        val tv = TextView(context).apply {
            this.text = text
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val scroll = ScrollView(context).apply {
            setBackgroundColor(Color.parseColor("#0F172A"))
            addView(tv)
        }
        AlertDialog.Builder(context)
            .setTitle(t("ライセンス / クレジット", "Licenses / Credits", "许可证 / 致谢"))
            .setView(scroll)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun rebuildForLanguage() {
        container.removeAllViews()
        filterButtons.clear()
        aspectButtons.clear()
        basicButtons.clear()
        clockButtons.clear()
        soundButtons.clear()
        monitorButtons.clear()
        gamepadButtons.clear()
        fontButtons.clear()
        languageButtons.clear()
        loadButtons.clear()
        slotLampViews.clear()
        buildUi()
        refreshState()
    }

    private fun buildUi() {
        val lang = prefs.uiLanguage
        builtLang = lang

        // 1. Operations / Speed / Audio DSP / 5-Slot State Save
        val actCard = makeCard(t("操作 / 速度 / 音声 / ステート保存", "Controls / Speed / Audio / State Saves", "操作 / 速度 / 音频 / 即时存档"))

        val ctrlRow = makeRow(actCard)
        pauseBtn = makeChipButton(t("一時停止", "Pause", "暂停")) {
            EmulatorController.setPaused(!EmulatorController.isPaused)
            refreshState()
        }
        ffBtn = makeChipButton("FF") {
            val next = if (EmulatorController.isFf2xBgm) Quasi88Native.SPEED_NORMAL else Quasi88Native.SPEED_FF_2X_BGM
            EmulatorController.setSpeedMode(next)
            refreshState()
        }
        skipBtn = makeChipButton("SKIP") {
            val next = if (EmulatorController.isSkipMax) Quasi88Native.SPEED_NORMAL else Quasi88Native.SPEED_SKIP_MAX
            EmulatorController.setSpeedMode(next)
            refreshState()
        }
        val resetBtn = makeChipButton(t("↻ リセット", "↻ Reset", "↻ 重置")) {
            EmulatorController.reset()
        }
        swapBtn = makeChipButton(t("上下画面入替", "Swap Screens", "上下屏互换")) {
            callbacks?.onSwapDisplays()
            refreshState()
        }
        val actionWeights = listOf(
            Triple(pauseBtn, 1.0f, ButtonTheme.Role.ACTION_WARN),
            Triple(ffBtn, 0.72f, ButtonTheme.Role.ACTION_WARN),
            Triple(skipBtn, 0.82f, ButtonTheme.Role.ACTION_WARN),
            Triple(resetBtn, 1.05f, ButtonTheme.Role.REBOOT),
            Triple(swapBtn, 1.15f, ButtonTheme.Role.ACTION)
        )
        for ((idx, triple) in actionWeights.withIndex()) {
            val (b, w, role) = triple
            b.textSize = 10.2f
            b.maxLines = 1
            b.setPadding(dp(2), dp(2), dp(2), dp(2))
            styleRole(b, role, false)
            ctrlRow.addView(
                b,
                LinearLayout.LayoutParams(0, dp(36), w).apply {
                    if (idx != actionWeights.lastIndex) marginEnd = dp(4)
                }
            )
        }

        val speedHint = TextView(context).apply {
            text = t(
                "FF: BGM等速 2倍速 / SKIP: 無音 最速スキップ",
                "FF: 2x Speed (1x BGM) / SKIP: Silent Max Speed",
                "FF: 2倍速 (BGM原速) / SKIP: 静音最高速跳过"
            )
            textSize = 10f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 0, 0, dp(4))
        }
        actCard.addView(speedHint)

        // Audio DSP row: Mono on LEFT, Sound Warm on RIGHT (per user preference)
        val dspRow = makeRow(actCard)
        monoBtn = makeChipButton("") {
            prefs.monoAudio = !prefs.monoAudio
            EmulatorController.applyAudioDsp(context)
            refreshState()
        }.apply {
            textSize = 10.5f
            maxLines = 1
        }
        warmLpfBtn = makeChipButton("") {
            prefs.warmLpf = !prefs.warmLpf
            EmulatorController.applyAudioDsp(context)
            refreshState()
        }.apply {
            textSize = 10.5f
            maxLines = 1
        }
        styleRole(monoBtn, ButtonTheme.Role.EXCLUSIVE, prefs.monoAudio)
        styleRole(warmLpfBtn, ButtonTheme.Role.EXCLUSIVE, prefs.warmLpf)
        dspRow.addView(monoBtn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) })
        dspRow.addView(warmLpfBtn, LinearLayout.LayoutParams(0, dp(34), 1.15f))

        // Snapshot Slots 1..6 (matching NP2 KAI | Re 2x3 card layout, Save inactive dark teal)
        for (rowRange in listOf(1..3, 4..6)) {
            val snapRow = makeRow(actCard)
            for (slot in rowRange) {
                val slotBox = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(4), dp(3), dp(4), dp(3))
                    background = GradientDrawable().apply {
                        setColor(Color.parseColor("#131822"))
                        cornerRadius = dp(6).toFloat()
                        setStroke(1, Color.parseColor("#2E3748"))
                    }
                }
                val lamp = View(context)
                styleSlotLamp(lamp, false)
                slotLampViews[slot] = lamp
                slotBox.addView(lamp, LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(4) })

                val saveB = makeChipButton("Save$slot") { confirmSave(slot) }.apply {
                    textSize = 10f; maxLines = 1; setPadding(dp(2), dp(2), dp(2), dp(2))
                }
                val loadB = makeChipButton("Load$slot") { confirmLoad(slot) }.apply {
                    textSize = 10f; maxLines = 1; setPadding(dp(2), dp(2), dp(2), dp(2)); tag = slot
                }
                loadButtons.add(loadB)
                styleRole(saveB, ButtonTheme.Role.ACTION, false)
                styleRole(loadB, ButtonTheme.Role.ACTION, false)
                slotBox.addView(saveB, LinearLayout.LayoutParams(0, dp(32), 1f).apply { marginEnd = dp(3) })
                slotBox.addView(loadB, LinearLayout.LayoutParams(0, dp(32), 1f))

                snapRow.addView(
                    slotBox,
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (slot != rowRange.last) marginEnd = dp(4)
                    }
                )
            }
        }

        stateSaveInfoText = TextView(context).apply {
            textSize = 10.5f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(3), 0, dp(4))
        }
        actCard.addView(stateSaveInfoText)

        val stateFolderRow = makeRow(actCard)
        val stateFolderBtn = makeChipButton(
            t("ステート保存フォルダ選択", "Select State Save Folder", "选择即时存档文件夹")
        ) { callbacks?.onPickStateSaveFolder() }
        stateFolderResetBtn = makeChipButton(t("標準に戻す", "Default", "恢复默认")) {
            EmulatorController.clearStateSaveFolder(context)
            refreshState()
        }
        styleRole(stateFolderBtn, ButtonTheme.Role.SETUP, true)
        styleRole(stateFolderResetBtn, ButtonTheme.Role.SETUP, false)
        stateFolderRow.addView(stateFolderBtn, LinearLayout.LayoutParams(0, dp(34), 2.5f).apply { marginEnd = dp(4) })
        stateFolderRow.addView(stateFolderResetBtn, LinearLayout.LayoutParams(0, dp(34), 1f))

        // 2. Drives: FDD 1 & FDD 2 (.d88/.88d/.d77/.2d) + Cassette Tape (.t88/.cmt)
        val diskCard = makeCard(UiStrings.drivesCardTitle(lang))

        fdd1StatusText = TextView(context).apply { textSize = 11f; setTextColor(Color.parseColor("#E2E8F0")) }
        diskCard.addView(fdd1StatusText)
        val f1Row = makeRow(diskCard)
        val f1Mount = makeChipButton(t("FDD 1 選択 (.d88/.88d/.d77/.2d)", "Select FDD 1 (.d88/.88d/.d77/.2d)", "选择 FDD 1 (.d88/.88d/.d77/.2d)")) {
            callbacks?.onPickFddFile(0)
        }.apply { textSize = 10f }
        val f1Eject = makeChipButton(t("取出し", "Eject", "弹出")) { EmulatorController.unmountFdd(0) }
        styleRole(f1Mount, ButtonTheme.Role.ACTION, true)
        styleRole(f1Eject, ButtonTheme.Role.ACTION_SUB, false)
        f1Row.addView(f1Mount, LinearLayout.LayoutParams(0, dp(36), 2.8f).apply { marginEnd = dp(4) })
        f1Row.addView(f1Eject, LinearLayout.LayoutParams(0, dp(36), 0.9f))

        fdd2StatusText = TextView(context).apply { textSize = 11f; setTextColor(Color.parseColor("#E2E8F0")) }
        diskCard.addView(fdd2StatusText)
        val f2Row = makeRow(diskCard)
        val f2Mount = makeChipButton(t("FDD 2 選択 (.d88/.88d/.d77/.2d)", "Select FDD 2 (.d88/.88d/.d77/.2d)", "选择 FDD 2 (.d88/.88d/.d77/.2d)")) {
            callbacks?.onPickFddFile(1)
        }.apply { textSize = 10f }
        val f2Eject = makeChipButton(t("取出し", "Eject", "弹出")) { EmulatorController.unmountFdd(1) }
        styleRole(f2Mount, ButtonTheme.Role.ACTION, true)
        styleRole(f2Eject, ButtonTheme.Role.ACTION_SUB, false)
        f2Row.addView(f2Mount, LinearLayout.LayoutParams(0, dp(36), 2.8f).apply { marginEnd = dp(4) })
        f2Row.addView(f2Eject, LinearLayout.LayoutParams(0, dp(36), 0.9f))

        tapeStatusText = TextView(context).apply { textSize = 11f; setTextColor(Color.parseColor("#99F6E4")) }
        diskCard.addView(tapeStatusText)
        val tapeRow = makeRow(diskCard)
        tapeSelectBtn = makeChipButton(UiStrings.tapeSelectButton(lang)) {
            callbacks?.onPickTapeFile()
        }.apply { textSize = 10f }
        tapeRewindBtn = makeChipButton(UiStrings.tapeRewindButton(lang)) {
            EmulatorController.rewindTape(context)
        }.apply { textSize = 10f }
        tapeEjectBtn = makeChipButton(UiStrings.tapeEjectButton(lang)) {
            EmulatorController.unmountTape(context)
        }.apply { textSize = 10f }
        styleRole(tapeSelectBtn, ButtonTheme.Role.ACTION, true)
        styleRole(tapeRewindBtn, ButtonTheme.Role.ACTION, false)
        styleRole(tapeEjectBtn, ButtonTheme.Role.ACTION_SUB, false)
        tapeRow.addView(tapeSelectBtn, LinearLayout.LayoutParams(0, dp(36), 2.2f).apply { marginEnd = dp(3) })
        tapeRow.addView(tapeRewindBtn, LinearLayout.LayoutParams(0, dp(36), 0.9f).apply { marginEnd = dp(3) })
        tapeRow.addView(tapeEjectBtn, LinearLayout.LayoutParams(0, dp(36), 0.8f))

        val userDiskBtn = makeChipButton(
            t("空の2Dユーザーディスク作成 (.d88)", "Create Blank 2D User Disk (.d88)", "创建空白 2D 用户磁盘 (.d88)")
        ) { callbacks?.onCreateUserDisk() }
        styleRole(userDiskBtn, ButtonTheme.Role.ACTION, true)
        diskCard.addView(userDiskBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)).apply { topMargin = dp(2) })

        // 3. Shader Filters (10 filters + 4 aspect modes + real-time sliders)
        val filterCard = makeCard(t("高解像度化/シェーダーフィルタ", "Upscaling / Shader Filters", "超分辨率 / 着色器滤镜"))
        for (pair in EmulatorController.FILTERS.chunked(2)) {
            val row = makeRow(filterCard)
            for (info in pair) {
                val btn = makeChipButton("${UiStrings.filterName(info, lang)}\n${UiStrings.filterDesc(info, lang)}") {
                    prefs.filterId = info.id
                    if (prefs.isCrtFilter(info.id) && prefs.maskStrength == 0f) {
                        prefs.resetFilterParamsToDefault(info.id)
                        syncSlidersFromPrefs()
                    } else if (info.id == Quasi88Native.FILTER_LCD_GRID && prefs.maskStrength == 0f) {
                        prefs.maskStrength = 0.50f
                        syncSlidersFromPrefs()
                    }
                    EmulatorController.pushShaderParams()
                    EmulatorController.notifyListeners()
                    refreshState()
                }
                btn.tag = info.id
                btn.gravity = Gravity.START or Gravity.CENTER_VERTICAL
                btn.textSize = 10.5f
                filterButtons.add(btn)
                row.addView(btn, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(4) })
            }
            if (pair.size == 1) row.addView(View(context), LinearLayout.LayoutParams(0, dp(46), 1f))
        }

        val aspectRow = makeRow(filterCard)
        val aspects = listOf(
            Quasi88Native.ASPECT_4_3 to t("4:3 (実機CRT)", "4:3 (CRT)", "4:3 (实机CRT)"),
            Quasi88Native.ASPECT_16_10 to "16:10 (1:1)",
            Quasi88Native.ASPECT_INTEGER to t("整数倍", "Integer", "整数倍"),
            Quasi88Native.ASPECT_STRETCH to t("全画面", "Stretch", "拉伸全屏")
        )
        for ((mode, title) in aspects) {
            val btn = makeChipButton(title) {
                prefs.aspectMode = mode
                EmulatorController.pushShaderParams()
                refreshState()
            }
            btn.tag = mode
            aspectButtons.add(btn)
            aspectRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) })
        }

        detailToggleBtn = makeChipButton(t("画像の詳細設定 ▼", "Display Details ▼", "画面详细设置 ▼")) {
            detailExpanded = !detailExpanded
            detailPanel.visibility = if (detailExpanded) View.VISIBLE else View.GONE
            detailToggleBtn.text = if (detailExpanded) t("画像の詳細設定 ▲", "Display Details ▲", "画面详细设置 ▲")
            else t("画像の詳細設定 ▼", "Display Details ▼", "画面详细设置 ▼")
        }
        styleRole(detailToggleBtn, ButtonTheme.Role.SETUP, false)
        filterCard.addView(detailToggleBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(34)).apply { bottomMargin = dp(4) })

        detailPanel = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        filterCard.addView(detailPanel)

        seekScanline = addSlider(detailPanel, t("走査線 (Scanline)", "Scanline Strength", "扫描线"), 100, if (prefs.scanlineEnabled) (prefs.scanlineStrength * 100f).roundToInt() else 0, { "$it%" }) {
            if (isSyncingUi) return@addSlider
            prefs.scanlineStrength = it / 100f
            prefs.scanlineEnabled = it > 0
            isSyncingUi = true; scan400Cb.isChecked = it > 0; isSyncingUi = false
            EmulatorController.pushShaderParams()
        }
        seekMask = addSlider(detailPanel, t("マスク / グリッド", "Mask / Grid", "遮罩 / 网格"), 100, (prefs.maskStrength * 100f).roundToInt(), { "$it%" }) {
            if (isSyncingUi) return@addSlider
            prefs.maskStrength = it / 100f
            EmulatorController.pushShaderParams()
        }
        seekSharpness = addSlider(detailPanel, t("輪郭シャープネス", "Sharpness", "轮廓锐度"), 100, (prefs.sharpness * 100f).roundToInt(), { "$it%" }) {
            if (isSyncingUi) return@addSlider
            prefs.sharpness = it / 100f
            EmulatorController.pushShaderParams()
        }
        seekCurvature = addSlider(detailPanel, t("画面湾曲", "Curvature", "屏幕曲率"), 30, (prefs.curvatureAmount * 100f).roundToInt(), { "%.2f".format(it / 100f) }) {
            if (isSyncingUi) return@addSlider
            prefs.curvatureAmount = it / 100f
            EmulatorController.pushShaderParams()
        }
        seekVignette = addSlider(detailPanel, t("ビネット", "Vignette", "暗角"), 100, (prefs.vignetteStrength * 100f).roundToInt(), { "$it%" }) {
            if (isSyncingUi) return@addSlider
            prefs.vignetteStrength = it / 100f
            EmulatorController.pushShaderParams()
        }
        seekAberration = addSlider(detailPanel, t("色収差", "Aberration", "色差"), 40, (prefs.aberrationPx * 10f).roundToInt(), { "%.1fpx".format(it / 10f) }) {
            if (isSyncingUi) return@addSlider
            prefs.aberrationPx = it / 10f
            EmulatorController.pushShaderParams()
        }
        val crtRow = makeRow(detailPanel)
        smoothCb = CheckBox(context).apply {
            text = "Smoothstep"; textSize = 11f; setTextColor(Color.WHITE); isChecked = prefs.smoothstepEnabled
            setOnCheckedChangeListener { _, c -> if (!isSyncingUi) { prefs.smoothstepEnabled = c; EmulatorController.pushShaderParams() } }
        }
        scan400Cb = CheckBox(context).apply {
            text = t("200ライン走査線", "200-line Scanlines", "200行扫描线"); textSize = 11f; setTextColor(Color.WHITE); isChecked = prefs.scanlineEnabled
            setOnCheckedChangeListener { _, c ->
                if (isSyncingUi) return@setOnCheckedChangeListener
                prefs.scanlineEnabled = c
                if (c && prefs.scanlineStrength <= 0.01f) prefs.scanlineStrength = 0.30f
                if (!c) prefs.scanlineStrength = 0f
                syncSlidersFromPrefs()
                EmulatorController.pushShaderParams()
            }
        }
        crtRow.addView(smoothCb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        crtRow.addView(scan400Cb, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val sliderResetRow = makeRow(detailPanel)
        val resetSlidersBtn = makeChipButton(t("スライダーをデフォルトに戻す", "Reset Sliders to Default", "恢复默认滑块")) {
            prefs.resetFilterParamsToDefault(prefs.filterId)
            syncSlidersFromPrefs()
            EmulatorController.pushShaderParams()
        }
        val clearEffectsBtn = makeChipButton(t("効果すべてOFF", "All Effects OFF", "关闭全部效果")) {
            prefs.clearFilterEffects()
            syncSlidersFromPrefs()
            EmulatorController.pushShaderParams()
        }
        styleRole(resetSlidersBtn, ButtonTheme.Role.SETUP, false)
        styleRole(clearEffectsBtn, ButtonTheme.Role.SETUP, false)
        sliderResetRow.addView(resetSlidersBtn, LinearLayout.LayoutParams(0, dp(34), 1.6f).apply { marginEnd = dp(4) })
        sliderResetRow.addView(clearEffectsBtn, LinearLayout.LayoutParams(0, dp(34), 1f))

        // 4. PC-88 Hardware Settings (Red REBOOT role with ↻, live OPNA/OPN toggle in Blue EXCLUSIVE)
        val sysCard = makeCardWithWarning(
            t("PC-88本体設定", "PC-88 Hardware Settings", "PC-88 主机设置"),
            t("↻の項目を変えると再起動します。", "↻ items reboot PC-88.", "带有 ↻ 的设置会重启主机。")
        )

        val basicRow = makeRow(sysCard)
        val basics = listOf(
            Triple(Quasi88Native.BASIC_V2, "↻ V2", 0.85f),
            Triple(Quasi88Native.BASIC_V1H, "↻ V1H", 0.90f),
            Triple(Quasi88Native.BASIC_V1S, "↻ V1S", 0.90f),
            Triple(Quasi88Native.BASIC_N, "↻ N-BASIC", 1.35f)
        )
        for ((idx, item) in basics.withIndex()) {
            val (bMode, label, weight) = item
            val btn = makeChipButton(label) {
                if (prefs.basicMode == bMode) return@makeChipButton
                confirmHardwareReboot({ prefs.basicMode = bMode })
            }.apply {
                maxLines = 1
                textSize = 10.5f
            }
            btn.tag = bMode
            basicButtons.add(btn)
            basicRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), weight).apply {
                if (idx != basics.lastIndex) marginEnd = dp(3)
            })
        }

        val clkRow = makeRow(sysCard)
        val clocks = listOf(
            Quasi88Native.CLOCK_4MHZ to "↻ 4MHz",
            Quasi88Native.CLOCK_8MHZ_S to "↻ 8MHzS",
            Quasi88Native.CLOCK_8MHZ_H to "↻ 8MHzH"
        )
        for ((idx, pair) in clocks.withIndex()) {
            val (cMode, label) = pair
            val btn = makeChipButton(label) {
                if (prefs.clockMode == cMode) return@makeChipButton
                confirmHardwareReboot({ prefs.clockMode = cMode })
            }
            btn.tag = cMode
            clockButtons.add(btn)
            clkRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                if (idx != clocks.lastIndex) marginEnd = dp(3)
            })
        }
        val clkHint = TextView(context).apply {
            text = t(
                "4MHz: 標準 / 8MHzS: FH・MHウェイト有 / 8MHzH: FE2・MCノーウェイト最速",
                "4MHz: Standard / 8MHzS: FH/MH wait / 8MHzH: FE2/MC no-wait",
                "4MHz: 标准 / 8MHzS: FH・MH含等待 / 8MHzH: FE2・MC无等待最快"
            )
            textSize = 9.8f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 0, 0, dp(4))
        }
        sysCard.addView(clkHint)

        val monRow = makeRow(sysCard)
        for ((is15k, label) in listOf(false to "↻ 24kHz (400L)", true to "↻ 15kHz (200L)")) {
            val btn = makeChipButton(label) {
                if (prefs.monitor15kHz == is15k) return@makeChipButton
                confirmHardwareReboot({ prefs.monitor15kHz = is15k })
            }
            btn.tag = is15k
            monitorButtons.add(btn)
            monRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) })
        }

        val sndLabel = TextView(context).apply {
            text = t(
                "サウンド音源 (ライブ切替・再起動不要)",
                "Sound Board (Live Switch, No Reboot)",
                "声卡 (实时切换・无需重启)"
            )
            textSize = 11f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(2), 0, dp(4))
        }
        sysCard.addView(sndLabel)

        val sndRow = makeRow(sysCard)
        for ((sb, label) in listOf(Quasi88Native.SOUND_II to "OPNA (SB II)", Quasi88Native.SOUND_I to "OPN (SB I)")) {
            val btn = makeChipButton(label) {
                if (prefs.soundBoard == sb) return@makeChipButton
                prefs.soundBoard = sb
                EmulatorController.applySoundBoardLive(context)
                Toast.makeText(
                    context,
                    t(
                        "音源を $label に切り替えました（再起動不要）",
                        "Switched sound board to $label (no reboot)",
                        "已切换声卡为 $label（无需重启）"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                refreshState()
            }
            btn.tag = sb
            soundButtons.add(btn)
            sndRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(4) })
        }

        // 5. Gamepad / BIOS & FONT
        val padRomCard = makeCard(t("ゲームパッド / BIOS・FONT", "Gamepad / BIOS & FONT", "手柄 / BIOS・字体"))
        val padRow = makeRow(padRomCard)
        val padModes = listOf(
            0 to t("Pad: ジョイスティック", "Pad: Joystick", "手柄: 摇杆"),
            1 to t("Pad: テンキー+ZX", "Pad: Numpad+ZX", "手柄: 小键盘+ZX"),
            2 to t("Pad: カーソル+SPC/RET", "Pad: Cursor+SPC/RET", "手柄: 方向键+空格/回车")
        )
        for ((pm, label) in padModes) {
            val btn = makeChipButton(label) {
                prefs.gamepadMode = pm
                EmulatorController.onGamepadModeChanged()
                refreshState()
            }
            btn.tag = pm
            btn.textSize = 10f
            btn.maxLines = 1
            btn.setPadding(dp(2), dp(2), dp(2), dp(2))
            gamepadButtons.add(btn)
            padRow.addView(btn, LinearLayout.LayoutParams(0, dp(34), 1f).apply { marginEnd = dp(3) })
        }

        padMappingHintText = TextView(context).apply {
            textSize = 9.8f
            setTextColor(Color.parseColor("#94A3B8"))
            setPadding(0, 0, 0, dp(4))
        }
        padRomCard.addView(padMappingHintText)

        val fontLabel = TextView(context).apply {
            text = t(
                "表示フォント切替 (英数カナ即時・漢字は次回描画から反映)",
                "Display Font (ANK instant / Kanji on next draw)",
                "显示字体切换 (英数假名即时 / 汉字下次绘制生效)"
            )
            textSize = 11f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(2), 0, dp(4))
        }
        padRomCard.addView(fontLabel)

        val fontRow = makeRow(padRomCard)
        val fontOptions = listOf(
            Quasi88Native.FONT_SOURCE_BIOS to t("BIOSフォント", "BIOS Font", "BIOS 字体"),
            Quasi88Native.FONT_SOURCE_BIZUD to t("UDゴシック (BIZ UDGothic)", "UD Gothic (BIZ UDGothic)", "UD 黑体 (BIZ UDGothic)")
        )
        for ((fid, label) in fontOptions) {
            val btn = makeChipButton(label) {
                prefs.fontSource = fid
                EmulatorController.applyFontSource(context)
                refreshState()
            }
            btn.tag = fid
            btn.textSize = 10.5f
            fontButtons.add(btn)
            fontRow.addView(btn, LinearLayout.LayoutParams(0, dp(36), 1f).apply {
                if (fid == Quasi88Native.FONT_SOURCE_BIOS) marginEnd = dp(4)
            })
        }

        biosLoadedBadgeText = TextView(context).apply {
            textSize = 11.5f
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), dp(3), dp(8), dp(3))
        }
        padRomCard.addView(biosLoadedBadgeText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(4); bottomMargin = dp(2)
        })
        romStatusText = TextView(context).apply {
            textSize = 11f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(2), 0, dp(6))
        }
        padRomCard.addView(romStatusText)

        val romBtn = makeChipButton(UiStrings.romFolderButton(lang)) { callbacks?.onPickRomFolder() }
        romBtn.textSize = 10.5f
        styleRole(romBtn, ButtonTheme.Role.SETUP, true)
        padRomCard.addView(romBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))

        // 6. Language & Licenses
        val infoCard = makeCard(t("言語 / ライセンス", "Language / Licenses", "语言 / 许可证"))
        val langRow = makeRow(infoCard)
        for ((idx, pair) in listOf(0 to "日本語", 1 to "English", 2 to "简体中文").withIndex()) {
            val (lid, label) = pair
            val btn = makeChipButton(label) {
                if (prefs.uiLanguage != lid) {
                    prefs.uiLanguage = lid
                    EmulatorController.notifyListeners()
                    rebuildForLanguage()
                }
            }
            btn.tag = lid
            languageButtons.add(btn)
            langRow.addView(btn, LinearLayout.LayoutParams(0, dp(36), 1f).apply { if (idx < 2) marginEnd = dp(4) })
        }
        val licenseBtn = makeChipButton(t("ライセンス / クレジット", "Licenses / Credits", "许可证 / 致谢")) {
            showLicensesDialog()
        }
        styleRole(licenseBtn, ButtonTheme.Role.SETUP, false)
        infoCard.addView(licenseBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)).apply { topMargin = dp(2) })
    }

    fun refreshState() {
        if (builtLang != prefs.uiLanguage) {
            rebuildForLanguage()
            return
        }
        filterButtons.forEach { styleRole(it, ButtonTheme.Role.EXCLUSIVE, (it.tag as Int) == prefs.filterId) }
        aspectButtons.forEach { styleRole(it, ButtonTheme.Role.EXCLUSIVE, (it.tag as Int) == prefs.aspectMode) }
        basicButtons.forEach { styleRole(it, ButtonTheme.Role.REBOOT, (it.tag as Int) == prefs.basicMode) }
        clockButtons.forEach { styleRole(it, ButtonTheme.Role.REBOOT, (it.tag as Int) == prefs.clockMode) }
        soundButtons.forEach { styleRole(it, ButtonTheme.Role.EXCLUSIVE, (it.tag as Int) == prefs.soundBoard) }
        monitorButtons.forEach { styleRole(it, ButtonTheme.Role.REBOOT, (it.tag as Boolean) == prefs.monitor15kHz) }
        gamepadButtons.forEach { styleRole(it, ButtonTheme.Role.EXCLUSIVE, (it.tag as Int) == prefs.gamepadMode) }
        padMappingHintText.text = UiStrings.gamepadMappingHint(prefs.uiLanguage, prefs.gamepadMode)
        val effFont = EmulatorController.getEffectiveFontSource(context)
        fontButtons.forEach { styleRole(it, ButtonTheme.Role.EXCLUSIVE, (it.tag as Int) == effFont) }
        languageButtons.forEach { styleRole(it, ButtonTheme.Role.EXCLUSIVE, (it.tag as Int) == prefs.uiLanguage) }

        for (btn in loadButtons) {
            val slot = btn.tag as Int
            val exists = EmulatorController.hasSnapshotSlot(context, slot)
            styleRole(btn, ButtonTheme.Role.ACTION, exists, customBg = "#059669", customStroke = "#6EE7B7")
            slotLampViews[slot]?.let { styleSlotLamp(it, exists) }
        }
        stateSaveInfoText.text =
            "${t("対象ROM", "Target", "目标")}: ${EmulatorController.getActiveRomDisplayName(context)}\n" +
            "${t("保存先", "Save Path", "保存路径")}: ${EmulatorController.getStateSaveLocationDisplay(context)}"
        styleRole(stateFolderResetBtn, ButtonTheme.Role.SETUP, EmulatorController.hasCustomStateSaveFolder(context))

        styleRole(pauseBtn, ButtonTheme.Role.ACTION_WARN, EmulatorController.isPaused, "#DC2626", "#FCA5A5")
        pauseBtn.text = if (EmulatorController.isPaused) t("再開", "Resume", "继续") else t("一時停止", "Pause", "暂停")
        styleRole(ffBtn, ButtonTheme.Role.ACTION_WARN, EmulatorController.isFf2xBgm, "#D97706", "#FCD34D")
        styleRole(skipBtn, ButtonTheme.Role.ACTION_WARN, EmulatorController.isSkipMax, "#DC2626", "#FCA5A5")
        styleRole(swapBtn, ButtonTheme.Role.ACTION, false)

        styleRole(monoBtn, ButtonTheme.Role.EXCLUSIVE, prefs.monoAudio)
        monoBtn.text = if (prefs.monoAudio) t("モノラル: ON (実機SP)", "Mono: ON (PC-88 SP)", "单声道: 开 (实机SP)") else t("モノラル: OFF", "Mono: OFF", "单声道: 关")
        styleRole(warmLpfBtn, ButtonTheme.Role.EXCLUSIVE, prefs.warmLpf)
        warmLpfBtn.text = if (prefs.warmLpf) t("サウンド・ウォーム: ON", "Warm Sound: ON", "暖色调音效: 开") else t("サウンド・ウォーム: OFF", "Warm Sound: OFF", "暖色调音效: 关")

        val empty = t("(空)", "(Empty)", "(空)")
        val f1 = EmulatorController.getFddInfo(0)
        fdd1StatusText.text = if (f1.path != null) "FDD 1: ${f1.fileName}" else "FDD 1: $empty"

        val f2 = EmulatorController.getFddInfo(1)
        fdd2StatusText.text = if (f2.path != null) "FDD 2: ${f2.fileName}" else "FDD 2: $empty"

        val tape = EmulatorController.getTapeInfo()
        val hasTape = tape.path != null
        tapeStatusText.text = UiStrings.tapeStatusLabel(prefs.uiLanguage, if (hasTape) tape.fileName else null)
        if (hasTape) {
            styleRole(tapeSelectBtn, ButtonTheme.Role.ACTION, true, customBg = "#059669", customStroke = "#6EE7B7")
        } else {
            styleRole(tapeSelectBtn, ButtonTheme.Role.ACTION, true)
        }
        styleRole(tapeRewindBtn, ButtonTheme.Role.ACTION, hasTape)
        styleRole(tapeEjectBtn, ButtonTheme.Role.ACTION_SUB, false)

        val mask = EmulatorController.getRomStatusMask()
        val hasBios = (mask and Quasi88Native.ROM_N88) != 0
        if (hasBios) {
            biosLoadedBadgeText.text = t("✓ BIOS読込済", "✓ BIOS Loaded", "✓ BIOS 已加载")
            biosLoadedBadgeText.setTextColor(Color.parseColor("#EF4444"))
            biosLoadedBadgeText.background = GradientDrawable().apply {
                setColor(Color.parseColor("#2A1418"))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.parseColor("#EF4444"))
            }
        } else {
            biosLoadedBadgeText.text = t("・BIOS未読込 (SAFで選択)", "· BIOS Not Loaded (Select via SAF)", "· 未加载 BIOS (通过 SAF 选择)")
            biosLoadedBadgeText.setTextColor(Color.parseColor("#94A3B8"))
            biosLoadedBadgeText.background = GradientDrawable().apply {
                setColor(Color.parseColor("#161C26"))
                cornerRadius = dp(6).toFloat()
                setStroke(dp(1), Color.parseColor("#334155"))
            }
        }
        fun mark(bit: Int, n: String) = if ((mask and bit) != 0) "✓$n" else "・$n"
        val rhyText = UiStrings.rhythmStatusText(prefs.uiLanguage, EmulatorController.getRhythmStatus())
        romStatusText.text =
            "${mark(Quasi88Native.ROM_N88, "N88")} ${mark(Quasi88Native.ROM_EXT, "EXT")} " +
            "${mark(Quasi88Native.ROM_N88N, "N")} ${mark(Quasi88Native.ROM_DISK, "DISK")} " +
            "${mark(Quasi88Native.ROM_FONT, "FONT")} ${mark(Quasi88Native.ROM_KANJI1, "KANJI1")} " +
            "${mark(Quasi88Native.ROM_KANJI2, "KANJI2")} ${mark(Quasi88Native.ROM_RHYTHM, "ADPCM")}\n" +
            "$rhyText\n" +
            "${t("BIOS元", "BIOS Source", "BIOS 来源")}: ${EmulatorController.getBiosFolderDisplay(context)}"
    }
}

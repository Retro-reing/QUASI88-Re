// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity(), EmulatorController.StateListener {

    private lateinit var prefs: AppPrefs
    private lateinit var glView: Quasi88GLView
    private lateinit var rootLayout: LinearLayout
    private lateinit var screenContainer: FrameLayout
    private lateinit var bottomPane: LinearLayout
    private lateinit var romNoticeOverlay: TextView

    private var singleKeyboardView: PC88KeyboardView? = null
    private var singleTouchpadView: PC88TouchpadView? = null
    private var singleControlDeck: ControlDeckView? = null
    private val singleTabButtons = ArrayList<Button>()
    private lateinit var hudBar: LinearLayout
    private lateinit var speedHudBadge: TextView
    private lateinit var toggleBottomBtn: ImageButton
    private lateinit var driveLampView: DriveLampView

    private var pendingPickKind = 0 // 0=FDD1, 1=FDD2, 2=TAPE
    private var launchedDualDisplayId: Int? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    private val romFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            EmulatorController.importRomFolderAsync(this, uri) {
                singleControlDeck?.refreshState()
                refreshRomNotice()
            }
        }
    }

    private val mediaPicker = registerForActivityResult(EmulatorController.OpenDocumentWithInitialUri()) { uri ->
        if (uri != null) {
            if (pendingPickKind == 2) {
                EmulatorController.importAndMountTapeAsync(this, uri)
            } else {
                EmulatorController.importAndMountMediaAsync(this, uri, pendingPickKind)
            }
        }
    }

    private val userDiskFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) EmulatorController.createBlank2dDisk(this, uri)
    }

    private val stateSaveFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val ok = EmulatorController.setStateSaveFolder(this, uri)
            val lang = prefs.uiLanguage
            Toast.makeText(
                this,
                if (ok) UiStrings.t(lang, "ステート保存先フォルダを設定しました", "State save folder updated", "已设置即时存档文件夹")
                else UiStrings.t(lang, "書込権限を取得できませんでした", "Failed to get write permission", "无法获取写入权限"),
                Toast.LENGTH_SHORT
            ).show()
            singleControlDeck?.refreshState()
        }
    }

    private val statusPoller = object : Runnable {
        override fun run() {
            if (EmulatorController.isCoreInitialized) {
                val st = Quasi88Native.nativeGetStatusFlags()
                singleKeyboardView?.updateLockLeds(
                    (st and Quasi88Native.STATUS_CAPS_LED) != 0,
                    (st and Quasi88Native.STATUS_KANA_LED) != 0
                )
                driveLampView.updateFromStatusFlags(st)
                val speedLabel = EmulatorController.getActualSpeedLabel()
                if (speedLabel.isNotEmpty()) {
                    speedHudBadge.text = speedLabel
                    speedHudBadge.setTextColor(Color.parseColor(if (EmulatorController.isSkipMax) "#FCA5A5" else "#FCD34D"))
                    speedHudBadge.visibility = View.VISIBLE
                } else {
                    speedHudBadge.visibility = View.GONE
                }
            }
            uiHandler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        prefs = EmulatorController.getPrefs(this)
        EmulatorController.ensureInit(this)

        buildLayout()
        enableImmersiveMode()
        refreshRomNotice()

        DualDisplayManager.registerListener(this) {
            uiHandler.post { updateDisplayTopology() }
        }
        updateDisplayTopology()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun buildLayout() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
        }

        screenContainer = FrameLayout(this)
        glView = Quasi88GLView(this)
        screenContainer.addView(glView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        romNoticeOverlay = TextView(this).apply {
            textSize = 14f
            setTextColor(Color.parseColor("#E2E8F0"))
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(16), dp(20), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.argb(215, 15, 23, 42))
                cornerRadius = dp(12).toFloat()
                setStroke(1, Color.parseColor("#3B82F6"))
            }
            visibility = View.GONE
        }
        screenContainer.addView(
            romNoticeOverlay,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER)
                .apply { marginStart = dp(24); marginEnd = dp(24) }
        )

        hudBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.argb(175, 16, 20, 28))
                cornerRadius = dp(8).toFloat()
            }
        }
        speedHudBadge = TextView(this).apply {
            text = ""; textSize = 11f; setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#FCD34D")); visibility = View.GONE; setPadding(dp(2), 0, dp(6), 0)
        }
        driveLampView = DriveLampView(this)
        toggleBottomBtn = ImageButton(this).apply {
            setImageResource(R.drawable.ic_keyboard)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            contentDescription = "Keyboard"
            setPadding(dp(6), dp(4), dp(6), dp(4))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#2563EB"))
                cornerRadius = dp(6).toFloat()
            }
            setOnClickListener {
                val secId = DualDisplayManager.getSecondaryDisplayId(this@MainActivity)
                if (secId != null && prefs.dualScreenEnabled) {
                    DualDisplayManager.launchKeyboardOnDisplay(this@MainActivity, secId)
                } else {
                    prefs.singleScreenShowKeyboard = !prefs.singleScreenShowKeyboard
                    updateDisplayTopology()
                }
            }
        }
        hudBar.addView(speedHudBadge)
        hudBar.addView(driveLampView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        hudBar.addView(toggleBottomBtn, LinearLayout.LayoutParams(dp(34), dp(28)))

        screenContainer.addView(
            hudBar,
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END)
                .apply { topMargin = dp(6); marginEnd = dp(8) }
        )

        bottomPane = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#14171D"))
            visibility = View.GONE
        }
        rootLayout.addView(screenContainer, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        rootLayout.addView(bottomPane, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(rootLayout)
    }

    private fun refreshRomNotice() {
        val lang = prefs.uiLanguage
        romNoticeOverlay.text = UiStrings.t(
            lang,
            "PC-8801 BIOS ROM が未設定です\n\n" +
                "「DISK・設定」タブ → 「BIOS / FONTフォルダを選択」から\n" +
                "N88.ROM / DISK.ROM（任意: FONT.ROM / KANJI1.ROM / KANJI2.ROM）が\n" +
                "入ったフォルダを選択すると自動的に起動します。",
            "PC-8801 BIOS ROMs are not configured.\n\n" +
                "Go to \"DISK / Settings\" -> \"Select BIOS / FONT Folder\" and choose a folder\n" +
                "containing N88.ROM / DISK.ROM (optional: FONT.ROM, KANJI1/2.ROM).",
            "尚未配置 PC-8801 BIOS ROM。\n\n" +
                "请进入“磁盘 / 设置” -> “选择 BIOS / FONT 文件夹”，\n" +
                "选择包含 N88.ROM / DISK.ROM 的文件夹即可自动启动。"
        )
        romNoticeOverlay.visibility = if (EmulatorController.hasRequiredBios()) View.GONE else View.VISIBLE
    }

    private fun ensureSingleBottomContent() {
        if (singleKeyboardView != null) return
        val tabStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0F1218"))
            setPadding(dp(6), dp(3), dp(6), dp(3))
        }
        val kbView = PC88KeyboardView(this).apply {
            hapticEnabled = prefs.hapticFeedback
            stickyModifiersEnabled = prefs.stickyModifiers
        }
        val tpView = PC88TouchpadView(this)
        val deck = ControlDeckView(this).apply {
            callbacks = object : ControlDeckView.HostCallbacks {
                override fun onPickRomFolder() = romFolderPicker.launch(EmulatorController.getBiosFolderInitialUri(this@MainActivity))
                override fun onPickFddFile(drive: Int) {
                    pendingPickKind = drive
                    mediaPicker.launch(EmulatorController.OpenDocRequest(arrayOf("*/*"), EmulatorController.getLastRomFolderInitialUri(this@MainActivity)))
                }
                override fun onPickTapeFile() {
                    pendingPickKind = 2
                    mediaPicker.launch(EmulatorController.OpenDocRequest(arrayOf("*/*"), EmulatorController.getLastRomFolderInitialUri(this@MainActivity)))
                }
                override fun onCreateUserDisk() = userDiskFolderPicker.launch(EmulatorController.getFdd1InitialFolderUri(this@MainActivity))
                override fun onPickStateSaveFolder() = stateSaveFolderPicker.launch(EmulatorController.getStateFolderInitialUri(this@MainActivity))
                override fun onSwapDisplays() {
                    prefs.swapDisplays = !prefs.swapDisplays
                    DualDisplayManager.relaunchForSwap(this@MainActivity, prefs.swapDisplays)
                }
            }
        }
        singleKeyboardView = kbView
        singleTouchpadView = tpView
        singleControlDeck = deck

        val contentFrame = FrameLayout(this).apply {
            addView(kbView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(tpView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            addView(deck, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }

        val tabs = listOf(0 to "キーボード", 1 to "タッチパッド", 2 to "DISK・設定")
        for ((idx, label) in tabs) {
            val b = Button(this).apply {
                text = label; textSize = 11f; isAllCaps = false; setTextColor(Color.WHITE)
                setOnClickListener { selectSingleTab(idx) }
            }
            singleTabButtons.add(b)
            tabStrip.addView(b, LinearLayout.LayoutParams(0, dp(30), 1f).apply { if (idx < 2) marginEnd = dp(4) })
        }
        bottomPane.addView(tabStrip, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(36)))
        bottomPane.addView(contentFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        selectSingleTab(prefs.bottomTab)
    }

    private fun selectSingleTab(tab: Int) {
        prefs.bottomTab = tab
        singleKeyboardView?.visibility = if (tab == 0) View.VISIBLE else View.GONE
        singleTouchpadView?.visibility = if (tab == 1) View.VISIBLE else View.GONE
        singleControlDeck?.visibility = if (tab == 2) View.VISIBLE else View.GONE
        EmulatorController.setTouchpadMouseActive(tab == 1)
        if (tab == 2) singleControlDeck?.refreshState()

        val lang = prefs.uiLanguage
        val names = listOf(
            UiStrings.t(lang, "キーボード", "Keyboard", "键盘"),
            UiStrings.t(lang, "タッチパッド", "Touchpad", "触控板"),
            UiStrings.t(lang, "DISK・設定", "DISK / Settings", "磁盘 / 设置")
        )
        singleTabButtons.forEachIndexed { idx, b ->
            b.text = names[idx]
            ButtonTheme.apply(b, ButtonTheme.Role.EXCLUSIVE, idx == tab, resources.displayMetrics.density)
        }
    }

    private fun updateDisplayTopology() {
        val secId = DualDisplayManager.getSecondaryDisplayId(this)
        if (secId != null && prefs.dualScreenEnabled) {
            bottomPane.visibility = View.GONE
            if (launchedDualDisplayId != secId || DualDisplayManager.keyboardAutoHiddenByMain) {
                launchedDualDisplayId = secId
                DualDisplayManager.launchKeyboardOnDisplay(this, secId)
            }
        } else {
            launchedDualDisplayId = null
            if (prefs.singleScreenShowKeyboard) {
                ensureSingleBottomContent()
                bottomPane.visibility = View.VISIBLE
            } else {
                bottomPane.visibility = View.GONE
            }
        }
    }

    override fun onEmulatorStateChanged() {
        uiHandler.post {
            refreshRomNotice()
            singleControlDeck?.refreshState()
            singleTouchpadView?.invalidate()
            selectSingleTab(prefs.bottomTab)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enableImmersiveMode()
            EmulatorController.ensureAudioRunning(this)
        }
    }

    override fun onStart() {
        super.onStart()
        EmulatorController.addListener(this)
        EmulatorController.onMainActivityStarted(this)
        glView.onResume()
        uiHandler.post(statusPoller)
        updateDisplayTopology()
        refreshRomNotice()
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveMode()
        EmulatorController.ensureAudioRunning(this)
    }

    override fun onPause() {
        super.onPause()
    }

    override fun onStop() {
        uiHandler.removeCallbacks(statusPoller)
        glView.onPause()
        singleKeyboardView?.releaseAllTouchKeys()
        singleTouchpadView?.releaseAll()
        EmulatorController.removeListener(this)
        if (!isChangingConfigurations && !DualDisplayManager.isSwappingDisplays) {
            EmulatorController.onMainActivityStopped()
            DualDisplayManager.moveKeyboardToBackgroundIfVisible()
        }
        super.onStop()
    }

    override fun onDestroy() {
        DualDisplayManager.unregisterListener()
        super.onDestroy()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (EmulatorController.handleKeyEvent(event)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if (EmulatorController.handleMotionEvent(ev)) return true
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun enableImmersiveMode() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.insetsController?.let { ctrl ->
                ctrl.hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                ctrl.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            )
        }
    }
}

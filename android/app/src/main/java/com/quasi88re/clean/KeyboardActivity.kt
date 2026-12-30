// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KeyboardActivity : AppCompatActivity(), EmulatorController.StateListener {

    private lateinit var prefs: AppPrefs
    private lateinit var keyboardView: PC88KeyboardView
    private lateinit var touchpadView: PC88TouchpadView
    private lateinit var controlDeck: ControlDeckView
    private lateinit var driveLampView: DriveLampView
    private lateinit var filterBadgeLabel: TextView
    private lateinit var tabKbBtn: Button
    private lateinit var tabPadBtn: Button
    private lateinit var tabDeckBtn: Button
    private lateinit var clockText: TextView
    private lateinit var batteryText: TextView

    private val clockFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private var lastSysInfoUpdateMs = 0L
    private var pendingPickKind = 0 // 0=FDD1, 1=FDD2, 2=TAPE
    private val uiHandler = Handler(Looper.getMainLooper())

    private val romFolderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) EmulatorController.importRomFolderAsync(this, uri) { controlDeck.refreshState() }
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
            Toast.makeText(
                this,
                if (ok) UiStrings.t(prefs.uiLanguage, "ステート保存先を設定しました", "State folder updated", "已设置即时存档文件夹")
                else UiStrings.t(prefs.uiLanguage, "書込権限取得失敗", "Permission failed", "获取权限失败"),
                Toast.LENGTH_SHORT
            ).show()
            controlDeck.refreshState()
        }
    }

    private val statusPoller = object : Runnable {
        override fun run() {
            if (EmulatorController.isCoreInitialized) {
                val st = Quasi88Native.nativeGetStatusFlags()
                keyboardView.updateLockLeds(
                    (st and Quasi88Native.STATUS_CAPS_LED) != 0,
                    (st and Quasi88Native.STATUS_KANA_LED) != 0
                )
                driveLampView.updateFromStatusFlags(st)
                updateSpeedIndicator()
            }
            updateClockAndBattery(false)
            uiHandler.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        DualDisplayManager.registerKeyboardActivity(this)
        prefs = EmulatorController.getPrefs(this)
        EmulatorController.ensureInit(this)

        buildLayout()
        enableImmersiveMode()
        selectTab(prefs.bottomTab)
        refreshTopBar()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun makeTopBtn(text: String, onClick: () -> Unit): Button = Button(this).apply {
        this.text = text; textSize = 11f; isAllCaps = false; setTextColor(Color.WHITE)
        setPadding(dp(8), dp(2), dp(8), dp(2)); minHeight = dp(30); minimumHeight = dp(30)
        setOnClickListener { onClick() }
    }

    private fun buildLayout() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#0F1218"))
        }
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            setBackgroundColor(Color.parseColor("#0B0D12"))
        }
        driveLampView = DriveLampView(this)
        filterBadgeLabel = TextView(this).apply {
            text = ""; textSize = 10.5f; setTextColor(Color.parseColor("#93C5FD")); setPadding(0, 0, dp(8), 0)
        }
        val lang = prefs.uiLanguage
        tabKbBtn = makeTopBtn(UiStrings.t(lang, "キーボード", "Keyboard", "键盘")) { selectTab(0) }
        tabPadBtn = makeTopBtn(UiStrings.t(lang, "タッチパッド", "Touchpad", "触控板")) { selectTab(1) }
        tabDeckBtn = makeTopBtn(UiStrings.t(lang, "DISK・設定", "DISK / Settings", "磁盘 / 设置")) { selectTab(2) }

        topBar.addView(driveLampView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
            marginStart = dp(4); marginEnd = dp(8)
        })
        topBar.addView(filterBadgeLabel)
        topBar.addView(tabKbBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(4) })
        topBar.addView(tabPadBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(4) })
        topBar.addView(tabDeckBtn, LinearLayout.LayoutParams(0, dp(30), 1f).apply { marginEnd = dp(6) })

        val sysInfoBox = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(2))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#131822")); cornerRadius = dp(6).toFloat()
                setStroke(1, Color.parseColor("#2E3748"))
            }
        }
        clockText = TextView(this).apply {
            text = "--:--"; textSize = 11.5f; typeface = Typeface.MONOSPACE
            setTypeface(Typeface.MONOSPACE, Typeface.BOLD); setTextColor(Color.parseColor("#E2E8F0"))
        }
        batteryText = TextView(this).apply {
            text = "BAT --%"; textSize = 11f; setTypeface(Typeface.DEFAULT_BOLD); setTextColor(Color.parseColor("#4ADE80"))
        }
        sysInfoBox.addView(clockText, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(8) })
        sysInfoBox.addView(batteryText)
        topBar.addView(sysInfoBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(30)))
        updateClockAndBattery(true)

        val contentFrame = FrameLayout(this)
        keyboardView = PC88KeyboardView(this).apply {
            hapticEnabled = prefs.hapticFeedback
            stickyModifiersEnabled = prefs.stickyModifiers
        }
        touchpadView = PC88TouchpadView(this)
        controlDeck = ControlDeckView(this).apply {
            callbacks = object : ControlDeckView.HostCallbacks {
                override fun onPickRomFolder() = romFolderPicker.launch(EmulatorController.getBiosFolderInitialUri(this@KeyboardActivity))
                override fun onPickFddFile(drive: Int) {
                    pendingPickKind = drive
                    mediaPicker.launch(EmulatorController.OpenDocRequest(arrayOf("*/*"), EmulatorController.getLastRomFolderInitialUri(this@KeyboardActivity)))
                }
                override fun onPickTapeFile() {
                    pendingPickKind = 2
                    mediaPicker.launch(EmulatorController.OpenDocRequest(arrayOf("*/*"), EmulatorController.getLastRomFolderInitialUri(this@KeyboardActivity)))
                }
                override fun onCreateUserDisk() = userDiskFolderPicker.launch(EmulatorController.getFdd1InitialFolderUri(this@KeyboardActivity))
                override fun onPickStateSaveFolder() = stateSaveFolderPicker.launch(EmulatorController.getStateFolderInitialUri(this@KeyboardActivity))
                override fun onSwapDisplays() {
                    prefs.swapDisplays = !prefs.swapDisplays
                    DualDisplayManager.relaunchForSwap(this@KeyboardActivity, prefs.swapDisplays)
                }
            }
        }
        contentFrame.addView(keyboardView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        contentFrame.addView(touchpadView, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        contentFrame.addView(controlDeck, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        root.addView(topBar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(38)))
        root.addView(contentFrame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
    }

    private fun selectTab(tab: Int) {
        prefs.bottomTab = tab
        keyboardView.visibility = if (tab == 0) View.VISIBLE else View.GONE
        touchpadView.visibility = if (tab == 1) View.VISIBLE else View.GONE
        controlDeck.visibility = if (tab == 2) View.VISIBLE else View.GONE
        EmulatorController.setTouchpadMouseActive(tab == 1)
        if (tab == 2) controlDeck.refreshState()
        val d = resources.displayMetrics.density
        ButtonTheme.apply(tabKbBtn, ButtonTheme.Role.EXCLUSIVE, tab == 0, d)
        ButtonTheme.apply(tabPadBtn, ButtonTheme.Role.EXCLUSIVE, tab == 1, d)
        ButtonTheme.apply(tabDeckBtn, ButtonTheme.Role.EXCLUSIVE, tab == 2, d)
    }

    private fun updateClockAndBattery(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastSysInfoUpdateMs < 2000L) return
        lastSysInfoUpdateMs = now
        clockText.text = clockFormat.format(Date())
        val intent = try { registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) } catch (_: Exception) { null }
        val lvl = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        var pct = if (lvl >= 0 && scale > 0) (lvl * 100) / scale else -1
        if (pct < 0) {
            val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val prop = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            if (prop in 0..100) pct = prop
        }
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val chg = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        batteryText.text = if (pct >= 0) (if (chg) "⚡$pct%" else "BAT $pct%") else "BAT --%"
    }

    private fun updateSpeedIndicator() {
        val label = EmulatorController.getActualSpeedLabel()
        if (label.isNotEmpty()) {
            filterBadgeLabel.text = label
            filterBadgeLabel.setTextColor(Color.parseColor(if (EmulatorController.isSkipMax) "#F87171" else "#FBBF24"))
        } else {
            val f = EmulatorController.FILTERS.firstOrNull { it.id == prefs.filterId }
            filterBadgeLabel.text = f?.let { UiStrings.filterName(it, prefs.uiLanguage).substringBefore(" (") } ?: ""
            filterBadgeLabel.setTextColor(Color.parseColor("#93C5FD"))
        }
    }

    private fun refreshTopBar() {
        val lang = prefs.uiLanguage
        tabKbBtn.text = UiStrings.t(lang, "キーボード", "Keyboard", "键盘")
        tabPadBtn.text = UiStrings.t(lang, "タッチパッド", "Touchpad", "触控板")
        tabDeckBtn.text = UiStrings.t(lang, "DISK・設定", "DISK / Settings", "磁盘 / 设置")
        updateSpeedIndicator()
        updateClockAndBattery(true)
        touchpadView.invalidate()
        controlDeck.refreshState()
    }

    override fun onEmulatorStateChanged() { uiHandler.post { refreshTopBar() } }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            enableImmersiveMode()
            EmulatorController.ensureAudioRunning(this)
        }
    }

    override fun onStart() {
        super.onStart()
        DualDisplayManager.isKeyboardInForeground = true
        EmulatorController.addListener(this)
        EmulatorController.onKeyboardActivityStarted(this)
        uiHandler.post(statusPoller)
        refreshTopBar()
    }

    override fun onResume() {
        super.onResume()
        enableImmersiveMode()
        EmulatorController.ensureAudioRunning(this)
    }

    override fun onStop() {
        DualDisplayManager.isKeyboardInForeground = false
        uiHandler.removeCallbacks(statusPoller)
        keyboardView.releaseAllTouchKeys()
        touchpadView.releaseAll()
        EmulatorController.removeListener(this)
        EmulatorController.onKeyboardActivityStopped(this)
        super.onStop()
    }

    override fun onDestroy() {
        DualDisplayManager.unregisterKeyboardActivity(this)
        EmulatorController.onSecondaryClosed(this)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { moveTaskToBack(true) }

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

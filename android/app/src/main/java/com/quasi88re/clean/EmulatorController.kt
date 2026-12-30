// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
package com.quasi88re.clean

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContract
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.zip.Inflater

object EmulatorController {

    interface StateListener {
        fun onEmulatorStateChanged()
    }

    data class FilterInfo(val id: Int, val name: String, val shortDesc: String)
    data class MediaInfo(
        val path: String? = null,
        val fileName: String = "",
        val imageIndex: Int = 0,
        val gameKey: String = "",
        val gameTitle: String = ""
    )
    data class OpenDocRequest(val mimeTypes: Array<String>, val initialUri: Uri?)

    class OpenDocumentWithInitialUri : ActivityResultContract<OpenDocRequest, Uri?>() {
        override fun createIntent(context: Context, input: OpenDocRequest): Intent {
            return Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = if (input.mimeTypes.size == 1) input.mimeTypes[0] else "*/*"
                if (input.mimeTypes.size > 1) {
                    putExtra(Intent.EXTRA_MIME_TYPES, input.mimeTypes)
                }
                if (input.initialUri != null) {
                    putExtra(DocumentsContract.EXTRA_INITIAL_URI, input.initialUri)
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
            }
        }
        override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
            if (resultCode == Activity.RESULT_OK) intent?.data else null
    }

    val FILTERS = listOf(
        FilterInfo(Quasi88Native.FILTER_NEAREST, "Nearest (ドット)", "補間なしのシャープなピクセル表示"),
        FilterInfo(Quasi88Native.FILTER_SHARP_BILINEAR, "Sharp Bilinear", "整数プリスケールで滲みを最小化"),
        FilterInfo(Quasi88Native.FILTER_SUPER_XBR, "Super-xBR 2-Pass (超解像)", "2パス斜め補間と輪郭強調"),
        FilterInfo(Quasi88Native.FILTER_XBR_LV2, "xBR-lv2 (超解像)", "5x5エッジ検出による高解像度化"),
        FilterInfo(Quasi88Native.FILTER_SCALE2X, "Scale2x / EPX", "ドット絵向け2倍エッジ補間"),
        FilterInfo(Quasi88Native.FILTER_JINC2_SHARPER, "Jinc2-Sharper", "高品質Sinc窓補間 (漢字/CG向け)"),
        FilterInfo(Quasi88Native.FILTER_CRT_GAMMA, "PC-88 CRT (ガンマ補正)", "EOTF/OETFガンマ補正CRT"),
        FilterInfo(Quasi88Native.FILTER_CRT_LOTTES, "CRT-Lottes", "ガウス走査線とシャドウマスク"),
        FilterInfo(Quasi88Native.FILTER_CRT_EASYMODE, "CRT-Easymode", "文字が読みやすいPCモニターCRT"),
        FilterInfo(Quasi88Native.FILTER_LCD_GRID, "LCD-Grid", "携帯機風RGBサブピクセル格子")
    )

    private val listeners = CopyOnWriteArraySet<StateListener>()
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var prefsInstance: AppPrefs? = null
    @Volatile private var appContext: Context? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    @Volatile var isCoreInitialized = false
        private set
    @Volatile var isPaused = false
        private set
    @Volatile var speedMode = Quasi88Native.SPEED_NORMAL
        private set
    val isFf2xBgm: Boolean get() = speedMode == Quasi88Native.SPEED_FF_2X_BGM
    val isSkipMax: Boolean get() = speedMode == Quasi88Native.SPEED_SKIP_MAX

    private val fddInfo = arrayOf(MediaInfo(), MediaInfo())
    private var tapeInfo = MediaInfo()
    @Volatile private var touchpadMouseActive = false
    fun setTouchpadMouseActive(active: Boolean) {
        if (touchpadMouseActive != active) {
            touchpadMouseActive = active
            if (isCoreInitialized) {
                Quasi88Native.nativeSetMouseActive(active)
            }
        }
    }

    private var mainStarted = false
    private var kbStarted = false
    private var joyBits = 0xFF
    private var padDirDpad = 0
    private var padDirAxis = 0
    private var padBtnMask = 0
    private var gpUp = false
    private var gpDown = false
    private var gpLeft = false
    private var gpRight = false
    private var gpBtnA = false
    private var gpBtnB = false
    private var gpBtnX = false
    private var gpBtnY = false
    private val prevPadKeyStates = HashMap<Int, Boolean>()
    private var appBaseDir = ""

    fun getPrefs(context: Context): AppPrefs {
        var p = prefsInstance
        if (p == null) {
            p = AppPrefs(context.applicationContext)
            prefsInstance = p
        }
        return p
    }

    fun addListener(l: StateListener) { listeners.add(l) }
    fun removeListener(l: StateListener) { listeners.remove(l) }
    fun notifyListeners() {
        mainHandler.post { listeners.forEach { it.onEmulatorStateChanged() } }
    }

    fun ensureInit(context: Context) {
        val appCtx = context.applicationContext
        appContext = appCtx
        val prefs = getPrefs(appCtx)
        if (!isCoreInitialized) {
            appBaseDir = File(appCtx.filesDir, "quasi88").absolutePath
            File(appBaseDir, "rom").mkdirs()
            File(appBaseDir, "disk").mkdirs()
            File(appBaseDir, "state").mkdirs()

            Quasi88Native.nativeApplyHardwareConfig(
                prefs.basicMode,
                prefs.clockMode,
                prefs.soundBoard,
                prefs.monitor15kHz
            )
            Quasi88Native.nativeSetAudioDsp(prefs.warmLpf, prefs.monoAudio)
            loadUdFontAsset(appCtx)
            Quasi88Native.nativeSetFontSource(prefs.fontSource)
            requestGameAudioFocus(appCtx)
            Quasi88Native.nativeInit(appBaseDir)
            isCoreInitialized = true
            applyFontSource(appCtx)
            pushShaderParams()
        }
    }

    private fun loadUdFontAsset(context: Context) {
        try {
            val raw = context.assets.open("fonts/pc88_bizud_font.zbin").use { it.readBytes() }
            if (raw.size < 32) return
            val magic = String(raw, 0, 8, Charsets.US_ASCII)
            if (magic != "PC88UD01") return
            val bb = ByteBuffer.wrap(raw, 8, 24).order(ByteOrder.LITTLE_ENDIAN)
            val ankSize = bb.int
            val k1Size = bb.int
            val k2Size = bb.int
            val amSize = bb.int
            val k1mSize = bb.int
            val k2mSize = bb.int
            val total = ankSize + k1Size + k2Size + amSize + k1mSize + k2mSize

            val inflater = Inflater()
            inflater.setInput(raw, 32, raw.size - 32)
            val out = ByteArray(total)
            var off = 0
            while (!inflater.finished() && off < total) {
                val n = inflater.inflate(out, off, total - off)
                if (n <= 0) break
                off += n
            }
            inflater.end()
            if (off != total) return

            var pos = 0
            val ank = out.copyOfRange(pos, pos + ankSize); pos += ankSize
            val k1 = out.copyOfRange(pos, pos + k1Size); pos += k1Size
            val k2 = out.copyOfRange(pos, pos + k2Size); pos += k2Size
            val am = out.copyOfRange(pos, pos + amSize); pos += amSize
            val k1m = out.copyOfRange(pos, pos + k1mSize); pos += k1mSize
            val k2m = out.copyOfRange(pos, pos + k2mSize)

            Quasi88Native.nativeSetUdFontData(ank, k1, k2, am, k1m, k2m)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun applyFontSource(context: Context) {
        if (!isCoreInitialized) return
        Quasi88Native.nativeSetFontSource(getEffectiveFontSource(context))
    }

    fun getEffectiveFontSource(context: Context): Int {
        val prefs = getPrefs(context)
        val mask = getRomStatusMask()
        val hasReal = (mask and (Quasi88Native.ROM_FONT or Quasi88Native.ROM_KANJI1)) != 0
        if (!hasReal) return Quasi88Native.FONT_SOURCE_BIZUD
        return if (prefs.isFontSourceUserSet) prefs.fontSource else Quasi88Native.FONT_SOURCE_BIOS
    }

    fun getRomStatusMask(): Int = if (isCoreInitialized) Quasi88Native.nativeGetRomStatusMask() else 0
    fun getRhythmStatus(): Int = if (isCoreInitialized) Quasi88Native.nativeGetRhythmStatus() else 0
    fun hasRequiredBios(): Boolean = (getRomStatusMask() and Quasi88Native.ROM_N88) != 0

    fun pushShaderParams() {
        val p = prefsInstance ?: return
        val scanStr = if (p.scanlineEnabled) p.scanlineStrength else 0f
        Quasi88Native.nativeSetShaderParams(
            p.filterId,
            p.aspectMode,
            scanStr,
            p.vignetteStrength,
            p.aberrationPx,
            p.curvatureAmount,
            p.sharpness,
            p.maskStrength,
            p.smoothstepEnabled,
            p.scanlineNativeHeight
        )
    }

    fun setPaused(pause: Boolean) {
        isPaused = pause
        if (isCoreInitialized) Quasi88Native.nativeSetPaused(pause)
        notifyListeners()
    }

    fun setSpeedMode(mode: Int) {
        speedMode = mode
        if (isCoreInitialized) Quasi88Native.nativeSetSpeedMode(mode)
        notifyListeners()
    }

    fun getActualSpeedLabel(): String {
        if (!isCoreInitialized || speedMode == Quasi88Native.SPEED_NORMAL) return ""
        return when (speedMode) {
            Quasi88Native.SPEED_FF_2X_BGM -> "FF 2.0x"
            Quasi88Native.SPEED_SKIP_MAX -> {
                val x100 = Quasi88Native.nativeGetActualSpeedX100()
                String.format(java.util.Locale.US, "SKIP %.1fx", x100 / 100.0)
            }
            else -> ""
        }
    }

    fun applyAudioDsp(context: Context) {
        val p = getPrefs(context)
        if (isCoreInitialized) Quasi88Native.nativeSetAudioDsp(p.warmLpf, p.monoAudio)
    }

    fun applyHardwareAndReboot(context: Context) {
        val p = getPrefs(context)
        if (isCoreInitialized) {
            Quasi88Native.nativeApplyHardwareConfig(
                p.basicMode, p.clockMode, p.soundBoard, p.monitor15kHz
            )
            applyFontSource(context)
        }
        notifyListeners()
    }

    fun applySoundBoardLive(context: Context) {
        val p = getPrefs(context)
        if (isCoreInitialized) {
            Quasi88Native.nativeSetSoundBoardLive(p.soundBoard)
        }
        notifyListeners()
    }

    fun reset() {
        if (isCoreInitialized) {
            Log.w("Quasi88AudioDiag", "KT reset()")
            setPaused(false)
            setSpeedMode(Quasi88Native.SPEED_NORMAL)
            Quasi88Native.nativeReset()
            appContext?.let { ctx ->
                ensureAudioRunning(ctx)
            }
        }
        notifyListeners()
    }

    private fun requestGameAudioFocus(context: Context) {
        try {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (audioFocusRequest == null) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                audioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(attrs)
                    .setWillPauseWhenDucked(false)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener { focusChange ->
                        Log.e(
                            "Quasi88AudioDiag",
                            "KT audioFocusChange=$focusChange main=$mainStarted kb=$kbStarted paused=$isPaused"
                        )
                        if (focusChange == AudioManager.AUDIOFOCUS_GAIN ||
                            focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
                        ) {
                            if (mainStarted && isCoreInitialized && !isPaused) {
                                mainHandler.post {
                                    appContext?.let { ctx ->
                                        audioFocusRequest?.let { req ->
                                            val audioMgr = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                                            audioMgr.requestAudioFocus(req)
                                        }
                                    }
                                    Quasi88Native.nativeEnsureAudioRunning()
                                }
                            }
                        }
                    }
                    .build()
            }
            audioFocusRequest?.let { am.requestAudioFocus(it) }
        } catch (_: Exception) {
        }
    }

    fun ensureAudioRunning(context: Context) {
        if (!mainStarted || !isCoreInitialized || isPaused) return
        requestGameAudioFocus(context)
        Quasi88Native.nativeEnsureAudioRunning()
    }

    fun reopenAudioAfterSwap(context: Context) {
        if (!isCoreInitialized || isPaused) return
        requestGameAudioFocus(context)
        Quasi88Native.nativeReopenAudioStream()
    }

    fun onMainActivityStarted(context: Context) {
        appContext = context.applicationContext
        mainStarted = true
        requestGameAudioFocus(context)
        if (isCoreInitialized && !isPaused) {
            Quasi88Native.nativeSetPaused(false)
            Quasi88Native.nativeEnsureAudioRunning()
        }
    }

    fun onMainActivityStopped() {
        mainStarted = false
        if (isCoreInitialized) {
            Quasi88Native.nativeSetPaused(true)
        }
    }

    fun onKeyboardActivityStarted(context: Context) {
        appContext = context.applicationContext
        kbStarted = true
        ensureAudioRunning(context)
    }

    fun onKeyboardActivityStopped(context: Context) {
        kbStarted = false
        onSecondaryClosed(context)
    }

    fun onSecondaryClosed(context: Context) {
        val appCtx = context.applicationContext
        if (mainStarted && isCoreInitialized && !isPaused) {
            ensureAudioRunning(appCtx)
            mainHandler.postDelayed({ ensureAudioRunning(appCtx) }, 120L)
            mainHandler.postDelayed({ ensureAudioRunning(appCtx) }, 400L)
        }
    }

    // ---- Media & Multi-image D88 ----

    fun getFddInfo(drive: Int): MediaInfo = if (drive in 0..1) fddInfo[drive] else MediaInfo()

    fun getDiskImageCount(drive: Int): Int =
        if (isCoreInitialized && drive in 0..1) Quasi88Native.nativeGetDiskImageCount(drive) else 0

    fun getDiskImageName(drive: Int, idx: Int): String =
        if (isCoreInitialized && drive in 0..1) Quasi88Native.nativeGetDiskImageName(drive, idx) else ""

    fun getCurrentDiskImage(drive: Int): Int =
        if (isCoreInitialized && drive in 0..1) Quasi88Native.nativeGetCurrentDiskImage(drive) else -1

    fun cycleDiskImage(drive: Int): Boolean {
        if (!isCoreInitialized || drive !in 0..1) return false
        val count = Quasi88Native.nativeGetDiskImageCount(drive)
        if (count <= 1) return false
        val cur = Quasi88Native.nativeGetCurrentDiskImage(drive).coerceAtLeast(0)
        val next = (cur + 1) % count
        val ok = Quasi88Native.nativeSelectDiskImage(drive, next)
        if (ok) {
            fddInfo[drive] = fddInfo[drive].copy(imageIndex = next)
            notifyListeners()
        }
        return ok
    }

    private fun getBaseDir(context: Context): File {
        if (appBaseDir.isEmpty()) {
            appBaseDir = File(context.applicationContext.filesDir, "quasi88").absolutePath
        }
        return File(appBaseDir).apply { mkdirs() }
    }

    private fun getDisksDir(context: Context): File =
        File(getBaseDir(context), "disk").apply { mkdirs() }

    private fun getTapeDir(context: Context): File =
        File(getBaseDir(context), "tape").apply { mkdirs() }

    private fun getStateDir(context: Context): File =
        File(getBaseDir(context), "state").apply { mkdirs() }

    private fun queryFileName(context: Context, uri: Uri, fallback: String): String {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        } catch (_: Exception) {}
        try {
            val docName = DocumentFile.fromSingleUri(context, uri)?.name
            if (!docName.isNullOrBlank()) return docName
        } catch (_: Exception) {}
        val seg = uri.lastPathSegment?.substringAfterLast('/')
        return if (!seg.isNullOrBlank()) seg else fallback
    }

    private fun sanitizeFileName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_").trim().ifEmpty { "disk.d88" }

    private fun readLeUint32(buf: ByteArray, offset: Int): Long =
        (buf[offset].toLong() and 0xFFL) or
        ((buf[offset + 1].toLong() and 0xFFL) shl 8) or
        ((buf[offset + 2].toLong() and 0xFFL) shl 16) or
        ((buf[offset + 3].toLong() and 0xFFL) shl 24)

    private fun writeConvertedRaw2dToD88(src: File, trackCount: Int, diskType: Byte): File {
        val headerSize = 0x2B0
        val sectorBytes = 256
        val sectorCount = 16
        val trackSize = sectorCount * (16 + sectorBytes)
        val totalSize = headerSize + trackCount * trackSize
        val dst = File(src.parentFile, "${src.nameWithoutExtension}_conv.d88")

        FileInputStream(src).use { input ->
            FileOutputStream(dst).use { output ->
                val header = ByteArray(headerSize)
                val label = src.nameWithoutExtension.take(16).toByteArray(Charsets.US_ASCII)
                System.arraycopy(label, 0, header, 0, label.size)
                header[0x1A] = 0x00 // unprotected
                header[0x1B] = diskType
                val hbb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                hbb.putInt(0x1C, totalSize)
                for (t in 0 until trackCount) {
                    hbb.putInt(0x20 + t * 4, headerSize + t * trackSize)
                }
                output.write(header)

                val secHdr = ByteArray(16)
                val secData = ByteArray(sectorBytes)
                val sbb = ByteBuffer.wrap(secHdr).order(ByteOrder.LITTLE_ENDIAN)
                for (t in 0 until trackCount) {
                    val cyl = t / 2
                    val head = t % 2
                    for (s in 1..sectorCount) {
                        var read = 0
                        while (read < sectorBytes) {
                            val r = input.read(secData, read, sectorBytes - read)
                            if (r <= 0) {
                                secData.fill(0, read, sectorBytes)
                                break
                            }
                            read += r
                        }
                        secHdr.fill(0)
                        secHdr[0] = cyl.toByte()
                        secHdr[1] = head.toByte()
                        secHdr[2] = s.toByte()
                        secHdr[3] = 0x01 // 256 bytes/sector
                        sbb.putShort(4, sectorCount.toShort())
                        secHdr[6] = 0x00 // MFM
                        secHdr[7] = 0x00 // normal data mark
                        secHdr[8] = 0x00 // OK
                        sbb.putShort(14, sectorBytes.toShort())
                        output.write(secHdr)
                        output.write(secData)
                    }
                }
                output.flush()
            }
        }
        return dst
    }

    private fun prepareFddImageForMount(file: File): File {
        val size = file.length()
        if (size < 32L) return file
        val ext = file.extension.lowercase()
        val hdr = ByteArray(32)
        FileInputStream(file).use { input ->
            var off = 0
            while (off < 32) {
                val r = input.read(hdr, off, 32 - off)
                if (r <= 0) break
                off += r
            }
        }
        val d88Size = readLeUint32(hdr, 0x1C)
        val d88Type = hdr[0x1B].toInt() and 0xFF
        val looksLikeD88 = d88Size in 0x2B0L..size && d88Type in intArrayOf(0x00, 0x10, 0x20, 0x30)

        if (!looksLikeD88) {
            if (ext == "2d" || size == 327_680L || size == 344_064L) {
                val tracks = if (size >= 344_064L) 84 else 80
                Log.i("Quasi88Core", "Converting raw 2D image ${file.name} ($size bytes) -> D88 ($tracks tracks)")
                return writeConvertedRaw2dToD88(file, tracks, 0x00)
            }
            if (size == 655_360L) {
                Log.i("Quasi88Core", "Converting raw 2DD image ${file.name} ($size bytes) -> D88 (160 tracks)")
                return writeConvertedRaw2dToD88(file, 160, 0x10)
            }
            // Handle slightly truncated D88 trailing padding (1..65536 bytes short)
            if ((ext == "d88" || ext == "88d" || ext == "d77") &&
                d88Type in intArrayOf(0x00, 0x10, 0x20, 0x30) &&
                d88Size > size && (d88Size - size) <= 65_536L
            ) {
                val padded = File(file.parentFile, "${file.nameWithoutExtension}_pad.d88")
                Log.i("Quasi88Core", "Padding truncated D88 ${file.name}: $size -> $d88Size bytes")
                file.inputStream().use { input ->
                    FileOutputStream(padded).use { output ->
                        input.copyTo(output)
                        val padRemaining = (d88Size - size).toInt()
                        output.write(ByteArray(padRemaining))
                        output.flush()
                    }
                }
                return padded
            }
        }
        return file
    }

    fun importAndMountMediaAsync(context: Context, uri: Uri, drive: Int) {
        val appCtx = context.applicationContext
        val prefs = getPrefs(appCtx)
        ioExecutor.execute {
            try {
                try {
                    appCtx.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                val parentUri = resolveParentFolderUri(appCtx, uri)
                prefs.lastMediaFolderUri = (parentUri ?: uri).toString()

                val displayName = queryFileName(appCtx, uri, "disk_${drive + 1}.d88")
                val safeName = sanitizeFileName(displayName)
                val (gameKey, gameTitle) = resolveGameIdentity(appCtx, uri, displayName)
                val diskDir = File(getDisksDir(appCtx), gameKey).apply { mkdirs() }
                val dest = File(diskDir, safeName)
                val tmp = File(diskDir, "${safeName}.tmp")

                val stream = appCtx.contentResolver.openInputStream(uri)
                if (stream == null) {
                    Log.e("Quasi88Core", "openInputStream returned null for FDD${drive + 1} uri=$uri")
                    mainHandler.post {
                        Toast.makeText(
                            appCtx,
                            UiStrings.t(prefs.uiLanguage, "ファイルを開けませんでした: $displayName", "Cannot open file: $displayName", "无法打开文件: $displayName"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    return@execute
                }
                stream.use { input ->
                    FileOutputStream(tmp).use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                if (tmp.length() <= 0L) {
                    tmp.delete()
                    Log.e("Quasi88Core", "Imported FDD${drive + 1} file is empty: $displayName")
                    mainHandler.post {
                        Toast.makeText(
                            appCtx,
                            UiStrings.t(prefs.uiLanguage, "空のファイルです: $displayName", "Empty file: $displayName", "文件为空: $displayName"),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                    return@execute
                }

                // Unmount before replacing target file to avoid truncating an open FILE*
                if (isCoreInitialized) {
                    Quasi88Native.nativeUnmountFdd(drive)
                }
                if (dest.exists()) dest.delete()
                if (!tmp.renameTo(dest)) {
                    tmp.copyTo(dest, overwrite = true)
                    tmp.delete()
                }

                val mountFile = prepareFddImageForMount(dest)
                Log.i("Quasi88Core", "Mounting FDD${drive + 1}: display=$displayName path=${mountFile.absolutePath} size=${mountFile.length()}")
                val ok = Quasi88Native.nativeMountFdd(drive, mountFile.absolutePath, 0, false)
                if (ok) {
                    fddInfo[drive] = MediaInfo(mountFile.absolutePath, displayName, 0, gameKey, gameTitle)
                    if (drive == 0) {
                        prefs.fdd1FolderUri = (parentUri ?: uri).toString()
                    }
                } else {
                    Log.e("Quasi88Core", "nativeMountFdd failed for FDD${drive + 1}: ${mountFile.absolutePath} (${mountFile.length()} bytes)")
                }
                mainHandler.post {
                    val lang = prefs.uiLanguage
                    Toast.makeText(
                        appCtx,
                        if (ok) UiStrings.t(lang, "FDD${drive + 1}: $displayName をセットしました（起動時は↻リセット）", "FDD${drive + 1}: Mounted $displayName (Press ↻ Reset to boot)", "FDD${drive + 1}: 已挂载 $displayName (按 ↻ 重置启动)")
                        else UiStrings.t(lang, "マウントに失敗しました（未対応形式または破損）: $displayName", "Failed to mount (unsupported or corrupted): $displayName", "挂载失败（不支持的格式或文件已损坏）: $displayName"),
                        Toast.LENGTH_LONG
                    ).show()
                    ensureAudioRunning(appCtx)
                    notifyListeners()
                }
            } catch (e: Exception) {
                Log.e("Quasi88Core", "importAndMountMediaAsync failed", e)
                mainHandler.post {
                    val lang = prefs.uiLanguage
                    Toast.makeText(
                        appCtx,
                        UiStrings.t(lang, "ディスク読込エラー: ${e.message}", "Disk load error: ${e.message}", "磁盘读取错误: ${e.message}"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun unmountFdd(drive: Int) {
        if (drive !in 0..1) return
        if (isCoreInitialized) Quasi88Native.nativeUnmountFdd(drive)
        fddInfo[drive] = MediaInfo()
        notifyListeners()
    }

    // ---- Cassette Tape (.t88 / .cmt) ----

    fun getTapeInfo(): MediaInfo = tapeInfo

    fun importAndMountTapeAsync(context: Context, uri: Uri) {
        val appCtx = context.applicationContext
        val prefs = getPrefs(appCtx)
        ioExecutor.execute {
            try {
                try {
                    appCtx.contentResolver.takePersistableUriPermission(
                        uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                prefs.lastMediaFolderUri = uri.toString()

                val doc = DocumentFile.fromSingleUri(appCtx, uri)
                val name = doc?.name ?: "tape.t88"
                val lower = name.lowercase()
                if (!lower.endsWith(".t88") && !lower.endsWith(".cmt")) {
                    mainHandler.post {
                        Toast.makeText(
                            appCtx,
                            UiStrings.tapeUnsupportedExtToast(prefs.uiLanguage, name),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@execute
                }

                val (gameKey, gameTitle) = resolveGameIdentity(appCtx, uri, name)
                val tapeDir = File(getTapeDir(appCtx), gameKey).apply { mkdirs() }
                val dest = File(tapeDir, sanitizeFileName(name))
                appCtx.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                } ?: return@execute

                val ok = Quasi88Native.nativeMountTape(dest.absolutePath)
                if (ok) {
                    tapeInfo = MediaInfo(dest.absolutePath, name, 0, gameKey, gameTitle)
                }
                mainHandler.post {
                    val lang = prefs.uiLanguage
                    Toast.makeText(
                        appCtx,
                        if (ok) UiStrings.tapeMountedToast(lang, name)
                        else UiStrings.tapeMountFailedToast(lang, name),
                        Toast.LENGTH_SHORT
                    ).show()
                    ensureAudioRunning(appCtx)
                    notifyListeners()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun unmountTape(context: Context) {
        val lang = getPrefs(context).uiLanguage
        if (isCoreInitialized) Quasi88Native.nativeUnmountTape()
        tapeInfo = MediaInfo()
        Toast.makeText(context, UiStrings.tapeEjectedToast(lang), Toast.LENGTH_SHORT).show()
        notifyListeners()
    }

    fun rewindTape(context: Context) {
        val lang = getPrefs(context).uiLanguage
        if (tapeInfo.path == null) {
            Toast.makeText(context, UiStrings.tapeNotInsertedToast(lang), Toast.LENGTH_SHORT).show()
            return
        }
        val ok = isCoreInitialized && Quasi88Native.nativeRewindTape()
        Toast.makeText(
            context,
            if (ok) UiStrings.tapeRewoundToast(lang) else UiStrings.tapeRewindFailedToast(lang),
            Toast.LENGTH_SHORT
        ).show()
        notifyListeners()
    }

    /** Create a blank 2D `.d88` disk image (348,848 bytes) directly in the user-chosen SAF folder. */
    fun createBlank2dDisk(context: Context, treeUri: Uri) {
        val appCtx = context.applicationContext
        val prefs = getPrefs(appCtx)
        ioExecutor.execute {
            try {
                try {
                    appCtx.contentResolver.takePersistableUriPermission(
                        treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                val dir = DocumentFile.fromTreeUri(appCtx, treeUri) ?: return@execute
                val fileName = "USERDISK_${System.currentTimeMillis() % 10000}.d88"
                val file = dir.createFile("application/octet-stream", fileName) ?: return@execute
                val d88Bytes = buildBlank2dD88("USERDISK")
                appCtx.contentResolver.openOutputStream(file.uri)?.use { it.write(d88Bytes) }
                mainHandler.post {
                    Toast.makeText(
                        appCtx,
                        UiStrings.t(prefs.uiLanguage, "空の2Dディスクを作成: $fileName", "Created blank 2D disk: $fileName", "已创建空白 2D 磁盘: $fileName"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun buildBlank2dD88(label: String): ByteArray {
        val headerSize = 0x2B0
        val sectorBytes = 256
        val sectorCount = 16
        val trackCount = 80
        val trackSize = sectorCount * (16 + sectorBytes)
        val totalSize = headerSize + trackCount * trackSize
        val buf = ByteArray(totalSize)
        val nameBytes = label.toByteArray(Charsets.US_ASCII)
        System.arraycopy(nameBytes, 0, buf, 0, nameBytes.size.coerceAtMost(16))
        val bb = ByteBuffer.wrap(buf).order(ByteOrder.LITTLE_ENDIAN)
        buf[0x1B] = 0x00 // 2D
        bb.putInt(0x1C, totalSize)
        var off = headerSize
        for (t in 0 until trackCount) {
            bb.putInt(0x20 + t * 4, off)
            val cyl = t / 2
            val head = t % 2
            for (s in 1..sectorCount) {
                buf[off + 0] = cyl.toByte()
                buf[off + 1] = head.toByte()
                buf[off + 2] = s.toByte()
                buf[off + 3] = 0x01 // 256 bytes/sector
                bb.putShort(off + 4, sectorCount.toShort())
                buf[off + 6] = 0x00 // MFM
                buf[off + 7] = 0x00
                buf[off + 8] = 0x00
                bb.putShort(off + 14, sectorBytes.toShort())
                off += 16 + sectorBytes
            }
        }
        return buf
    }

    // ---- SAF ROM Folder Import ----

    fun importRomFolderAsync(context: Context, treeUri: Uri, onDone: (() -> Unit)? = null) {
        val appCtx = context.applicationContext
        val prefs = getPrefs(appCtx)
        ioExecutor.execute {
            var copied = 0
            try {
                try {
                    appCtx.contentResolver.takePersistableUriPermission(
                        treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {}
                prefs.biosFolderTreeUri = treeUri.toString()

                val romDir = File(appBaseDir, "rom").apply { mkdirs() }
                val root = DocumentFile.fromTreeUri(appCtx, treeUri)
                val targetNames = setOf(
                    "n88.rom", "n88ext0.rom", "n88ext1.rom", "n88ext2.rom", "n88ext3.rom",
                    "n88_0.rom", "n88_1.rom", "n88_2.rom", "n88_3.rom",
                    "n88n.rom", "n80.rom", "n88sub.rom", "disk.rom",
                    "n88knj1.rom", "kanji1.rom", "n88knj2.rom", "kanji2.rom",
                    "n88jisho.rom", "jisyo.rom", "font.rom", "font2.rom",
                    "ym2608_adpcm_rom.bin", "2608_adpcm.bin", "rhythm.rom",
                    "2608_bd.wav", "2608_sd.wav", "2608_top.wav",
                    "2608_hh.wav", "2608_tom.wav", "2608_rim.wav"
                )
                root?.listFiles()?.forEach { f ->
                    if (!f.isFile) return@forEach
                    val fn = f.name ?: return@forEach
                    if (fn.lowercase() in targetNames) {
                        val dest = File(romDir, fn)
                        appCtx.contentResolver.openInputStream(f.uri)?.use { input ->
                            FileOutputStream(dest).use { output -> input.copyTo(output) }
                        }
                        copied++
                    }
                }
                if (isCoreInitialized) {
                    Quasi88Native.nativeRescanRoms()
                    applyFontSource(appCtx)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
            mainHandler.post {
                val lang = prefs.uiLanguage
                val msg = if (hasRequiredBios()) {
                    UiStrings.t(lang, "ROM取込完了 ($copied ファイル) - 起動しました", "ROM import complete ($copied files) - Booted", "ROM 导入完成 ($copied 个文件) - 已启动")
                } else {
                    UiStrings.t(lang, "N88.ROM が見つかりません ($copied ファイル取込)", "N88.ROM not found ($copied files copied)", "未找到 N88.ROM (已导入 $copied 个文件)")
                }
                Toast.makeText(appCtx, msg, Toast.LENGTH_LONG).show()
                if (hasRequiredBios()) {
                    reopenAudioAfterSwap(appCtx)
                }
                notifyListeners()
                onDone?.invoke()
            }
        }
    }

    private fun resolveParentFolderUri(context: Context, uri: Uri?): Uri? {
        val target = uri ?: return null
        return try {
            if (target.authority == "com.android.externalstorage.documents" && DocumentsContract.isDocumentUri(context, target)) {
                val docId = DocumentsContract.getDocumentId(target)
                val parentDocId = when {
                    docId.contains('/') -> docId.substringBeforeLast('/')
                    docId.contains(':') -> docId.substringBefore(':') + ":"
                    else -> docId
                }
                DocumentsContract.buildDocumentUri(target.authority, parentDocId)
            } else {
                target
            }
        } catch (_: Exception) {
            target
        }
    }

    private fun toInitialDocumentUri(uri: Uri?): Uri? {
        val target = uri ?: return null
        return try {
            if (DocumentsContract.isTreeUri(target)) {
                val treeDocId = DocumentsContract.getTreeDocumentId(target)
                DocumentsContract.buildDocumentUri(target.authority, treeDocId)
            } else {
                target
            }
        } catch (_: Exception) {
            target
        }
    }

    fun getBiosFolderInitialUri(context: Context): Uri? =
        toInitialDocumentUri(getPrefs(context).biosFolderTreeUri?.let { Uri.parse(it) })

    fun getLastRomFolderInitialUri(context: Context): Uri? {
        val p = getPrefs(context)
        val raw = p.lastMediaFolderUri?.let { Uri.parse(it) }
            ?: p.fdd1FolderUri?.let { Uri.parse(it) }
            ?: p.stateSaveTreeUri?.let { Uri.parse(it) }
            ?: p.biosFolderTreeUri?.let { Uri.parse(it) }
        return toInitialDocumentUri(raw)
    }

    fun getFdd1InitialFolderUri(context: Context): Uri? {
        val p = getPrefs(context)
        val raw = p.fdd1FolderUri?.let { Uri.parse(it) }
            ?: p.lastMediaFolderUri?.let { Uri.parse(it) }
        return toInitialDocumentUri(raw)
    }

    fun getStateFolderInitialUri(context: Context): Uri? {
        val p = getPrefs(context)
        val raw = p.stateSaveTreeUri?.let { Uri.parse(it) }
            ?: p.lastMediaFolderUri?.let { Uri.parse(it) }
        return toInitialDocumentUri(raw)
    }

    fun getBiosFolderDisplay(context: Context): String {
        val u = getPrefs(context).biosFolderTreeUri ?: return "(未設定 / Not set)"
        return Uri.parse(u).lastPathSegment?.substringAfter(':') ?: u
    }

    // ---- 6-slot State Save / Load (strictly scoped per game title / ROM folder) ----

    private val GENERIC_FOLDER_NAMES = setOf(
        "", "primary", "home", "download", "downloads", "document", "documents",
        "pc88", "pc-88", "pc8801", "pc-8801", "rom", "roms", "disk", "disks",
        "fdd", "game", "games", "m88", "quasi88", "quasi88re", "tape", "tapes", "bios"
    )

    private fun shortHash10(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(10)
        for (i in 0 until 5) {
            sb.append(String.format("%02x", digest[i].toInt() and 0xFF))
        }
        return sb.toString()
    }

    private fun makeSafeGameKey(displayTitle: String, canonicalIdentity: String): String {
        val prefix = displayTitle.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_', '.').take(24)
            .ifEmpty { "rom" }
        return "${prefix}_${shortHash10(canonicalIdentity)}"
    }

    private fun extractParentFolderIdentity(context: Context, uri: Uri): Pair<String, String>? {
        return try {
            if (uri.authority == "com.android.externalstorage.documents" && DocumentsContract.isDocumentUri(context, uri)) {
                val docId = DocumentsContract.getDocumentId(uri)
                if (docId.contains('/')) {
                    val parentPath = docId.substringBeforeLast('/')
                    val leaf = parentPath.substringAfterLast('/').substringAfterLast(':').trim()
                    if (leaf.isNotEmpty() && leaf.lowercase() !in GENERIC_FOLDER_NAMES) {
                        parentPath.lowercase() to leaf
                    } else {
                        null
                    }
                } else {
                    null
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun normalizeTitleForDisplay(fileName: String): String {
        var s = fileName.substringBeforeLast('.').trim()
        val trailingRoleRe = Regex(
            """(?i)(?:[\s_-]*(?:\(|\[)?(?:disk|disc|fd|side|vol|no\.?|demo|opening|open|op|main|game|program|prog|sys|system|scenario|scen|data|user|title|boot|play)\s*[a-z0-9._-]*(?:\)|\])?)+$"""
        )
        val trailingJpRoleRe = Regex(
            """[\s_-]*[（(]?(?:ディスク|デモ|本編|起動|ゲーム|システム|シナリオ|データ|ユーザー|オープニング|面)[0-9０-９a-zA-ZＡ-Ｚ一二三四五]*[）)]?$"""
        )
        val trailingUnitRe = Regex("""(?i)[\s_-]+(?:[a-d]|[1-9])(?:of[1-9])?$""")
        repeat(4) {
            val prev = s
            s = s.replace(trailingRoleRe, "")
                 .replace(trailingJpRoleRe, "")
                 .replace(trailingUnitRe, "")
                 .trim(' ', '_', '-', '(', ')', '[', ']', '（', '）')
            if (s == prev) return@repeat
        }
        return s.ifEmpty { fileName.substringBeforeLast('.').trim() }
    }

    private fun resolveGameIdentity(context: Context, uri: Uri, displayName: String): Pair<String, String> {
        extractParentFolderIdentity(context, uri)?.let { (canonicalFolderId, leafFolderName) ->
            return makeSafeGameKey(leafFolderName, "folder:$canonicalFolderId") to leafFolderName
        }
        val title = normalizeTitleForDisplay(displayName).ifEmpty { displayName.substringBeforeLast('.') }
        return makeSafeGameKey(title, "title:${title.lowercase()}") to title
    }

    private fun resolveActiveGame(): Pair<String, String>? {
        if (fddInfo[0].path != null && fddInfo[0].gameKey.isNotEmpty()) {
            return fddInfo[0].gameKey to fddInfo[0].gameTitle
        }
        if (fddInfo[1].path != null && fddInfo[1].gameKey.isNotEmpty()) {
            return fddInfo[1].gameKey to fddInfo[1].gameTitle
        }
        if (tapeInfo.path != null && tapeInfo.gameKey.isNotEmpty()) {
            return tapeInfo.gameKey to tapeInfo.gameTitle
        }
        return null
    }

    fun hasActiveMediaForState(): Boolean = resolveActiveGame() != null

    private fun stateDir(): File = File(appBaseDir, "state").apply { mkdirs() }

    private fun slotFile(slot: Int, gameKey: String): File =
        File(stateDir(), "${gameKey}.slot${slot}.q88")

    private fun slotMetaFile(stateFile: File): File =
        File(stateFile.parentFile, "${stateFile.name}.meta")

    private fun writeStateMediaMeta(stateFile: File, gameKey: String, gameTitle: String) {
        try {
            val props = Properties()
            props.setProperty("version", "2")
            props.setProperty("game.key", gameKey)
            props.setProperty("game.title", gameTitle)
            for (d in 0..1) {
                val info = fddInfo[d]
                val path = info.path ?: Quasi88Native.nativeGetMountedFddPath(d)
                val liveIdx = if (path.isNotEmpty()) {
                    Quasi88Native.nativeGetCurrentDiskImage(d).let { if (it >= 0) it else info.imageIndex }
                } else {
                    0
                }
                props.setProperty("fdd$d.path", path)
                props.setProperty("fdd$d.name", if (path.isNotEmpty()) info.fileName.ifEmpty { File(path).name } else "")
                props.setProperty("fdd$d.index", liveIdx.coerceAtLeast(0).toString())
                props.setProperty("fdd$d.gameKey", if (path.isNotEmpty()) info.gameKey.ifEmpty { gameKey } else "")
                props.setProperty("fdd$d.gameTitle", if (path.isNotEmpty()) info.gameTitle.ifEmpty { gameTitle } else "")
            }
            val tPath = tapeInfo.path ?: Quasi88Native.nativeGetMountedTapePath()
            props.setProperty("tape.path", tPath)
            props.setProperty("tape.name", if (tPath.isNotEmpty()) tapeInfo.fileName.ifEmpty { File(tPath).name } else "")
            props.setProperty("tape.gameKey", if (tPath.isNotEmpty()) tapeInfo.gameKey.ifEmpty { gameKey } else "")
            props.setProperty("tape.gameTitle", if (tPath.isNotEmpty()) tapeInfo.gameTitle.ifEmpty { gameTitle } else "")
            slotMetaFile(stateFile).bufferedWriter(Charsets.UTF_8).use { writer ->
                props.store(writer, "QUASI88 | Re state media metadata")
            }
        } catch (e: Exception) {
            Log.w("Quasi88Core", "Failed to write state metadata for ${stateFile.name}", e)
        }
    }

    private fun readStateMediaMeta(stateFile: File): Properties? {
        val meta = slotMetaFile(stateFile)
        if (!meta.exists() || !meta.isFile) return null
        return try {
            val props = Properties()
            meta.bufferedReader(Charsets.UTF_8).use { reader -> props.load(reader) }
            props
        } catch (e: Exception) {
            Log.w("Quasi88Core", "Failed to read state metadata for ${stateFile.name}", e)
            null
        }
    }

    private fun copySafFileIfPresent(context: Context, dir: DocumentFile, name: String, dest: File): Boolean {
        return try {
            val safFile = dir.findFile(name)
            if (safFile != null && safFile.isFile) {
                context.contentResolver.openInputStream(safFile.uri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                dest.exists() && dest.length() > 0L
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun syncFileToSaf(context: Context, dir: DocumentFile, src: File) {
        if (!src.exists() || !src.isFile) return
        val existing = dir.findFile(src.name)
        val target = existing ?: dir.createFile("application/octet-stream", src.name) ?: return
        context.contentResolver.openOutputStream(target.uri, "wt")?.use { out ->
            src.inputStream().use { it.copyTo(out) }
        }
    }

    private fun resolveExistingMediaFile(
        savedPath: String,
        scopedDir: File,
        legacyDir: File
    ): File? {
        if (savedPath.isEmpty()) return null
        val direct = File(savedPath)
        if (direct.exists() && direct.isFile) return direct
        val inScoped = File(scopedDir, direct.name)
        if (inScoped.exists() && inScoped.isFile) return inScoped
        val inLegacy = File(legacyDir, direct.name)
        if (inLegacy.exists() && inLegacy.isFile) return inLegacy
        return null
    }

    private fun restoreAndSyncMediaAfterStateLoad(
        context: Context,
        stateFile: File,
        activeKey: String,
        activeTitle: String
    ) {
        val meta = readStateMediaMeta(stateFile)
        val missingFiles = mutableListOf<String>()
        val legacyDiskDir = getDisksDir(context)
        val scopedDiskDir = File(legacyDiskDir, activeKey)
        val legacyTapeDir = getTapeDir(context)
        val scopedTapeDir = File(legacyTapeDir, activeKey)

        if (meta != null) {
            for (d in 0..1) {
                val savedPath = meta.getProperty("fdd$d.path", "")
                val savedName = meta.getProperty("fdd$d.name", "")
                val savedIdx = meta.getProperty("fdd$d.index", "0").toIntOrNull()?.coerceAtLeast(0) ?: 0
                val savedGKey = meta.getProperty("fdd$d.gameKey", "").ifEmpty { activeKey }
                val savedGTitle = meta.getProperty("fdd$d.gameTitle", "").ifEmpty { activeTitle }
                val curNativePath = Quasi88Native.nativeGetMountedFddPath(d)
                val curNativeIdx = Quasi88Native.nativeGetCurrentDiskImage(d)

                if (savedPath.isEmpty()) {
                    if (curNativePath.isNotEmpty()) {
                        Quasi88Native.nativeUnmountFdd(d)
                    }
                    fddInfo[d] = MediaInfo()
                } else {
                    val resolved = resolveExistingMediaFile(savedPath, scopedDiskDir, legacyDiskDir)
                    if (resolved != null) {
                        val displayName = savedName.ifEmpty { resolved.name }
                        if (curNativePath != resolved.absolutePath) {
                            val ok = Quasi88Native.nativeMountFdd(d, resolved.absolutePath, savedIdx, false)
                            if (ok) {
                                fddInfo[d] = MediaInfo(resolved.absolutePath, displayName, savedIdx, savedGKey, savedGTitle)
                            } else {
                                fddInfo[d] = MediaInfo()
                                missingFiles.add(displayName)
                            }
                        } else {
                            val count = Quasi88Native.nativeGetDiskImageCount(d)
                            if (curNativeIdx != savedIdx && savedIdx in 0 until count) {
                                Quasi88Native.nativeSelectDiskImage(d, savedIdx)
                            }
                            val finalIdx = Quasi88Native.nativeGetCurrentDiskImage(d).let { if (it >= 0) it else savedIdx }
                            fddInfo[d] = MediaInfo(resolved.absolutePath, displayName, finalIdx, savedGKey, savedGTitle)
                        }
                    } else {
                        if (curNativePath.isNotEmpty()) {
                            Quasi88Native.nativeUnmountFdd(d)
                        }
                        fddInfo[d] = MediaInfo()
                        missingFiles.add(savedName.ifEmpty { File(savedPath).name })
                    }
                }
            }

            val savedTapePath = meta.getProperty("tape.path", "")
            val savedTapeName = meta.getProperty("tape.name", "")
            val savedTapeGKey = meta.getProperty("tape.gameKey", "").ifEmpty { activeKey }
            val savedTapeGTitle = meta.getProperty("tape.gameTitle", "").ifEmpty { activeTitle }
            val curTapePath = Quasi88Native.nativeGetMountedTapePath()
            if (savedTapePath.isEmpty()) {
                if (curTapePath.isNotEmpty()) {
                    Quasi88Native.nativeUnmountTape()
                }
                tapeInfo = MediaInfo()
            } else {
                val resolvedTape = resolveExistingMediaFile(savedTapePath, scopedTapeDir, legacyTapeDir)
                if (resolvedTape != null) {
                    val displayName = savedTapeName.ifEmpty { resolvedTape.name }
                    if (curTapePath != resolvedTape.absolutePath) {
                        val ok = Quasi88Native.nativeMountTape(resolvedTape.absolutePath)
                        if (ok) {
                            tapeInfo = MediaInfo(resolvedTape.absolutePath, displayName, 0, savedTapeGKey, savedTapeGTitle)
                        } else {
                            tapeInfo = MediaInfo()
                            missingFiles.add(displayName)
                        }
                    } else {
                        tapeInfo = MediaInfo(resolvedTape.absolutePath, displayName, 0, savedTapeGKey, savedTapeGTitle)
                    }
                } else {
                    if (curTapePath.isNotEmpty()) {
                        Quasi88Native.nativeUnmountTape()
                    }
                    tapeInfo = MediaInfo()
                    missingFiles.add(savedTapeName.ifEmpty { File(savedTapePath).name })
                }
            }
        } else {
            // Legacy state file without sidecar .meta: sync UI from native state restored by core
            for (d in 0..1) {
                val nativePath = Quasi88Native.nativeGetMountedFddPath(d)
                if (nativePath.isNotEmpty()) {
                    val displayName = if (fddInfo[d].path == nativePath && fddInfo[d].fileName.isNotEmpty()) {
                        fddInfo[d].fileName
                    } else {
                        File(nativePath).name
                    }
                    val idx = Quasi88Native.nativeGetCurrentDiskImage(d).coerceAtLeast(0)
                    fddInfo[d] = MediaInfo(nativePath, displayName, idx, activeKey, activeTitle)
                } else {
                    fddInfo[d] = MediaInfo()
                }
            }
            val nativeTapePath = Quasi88Native.nativeGetMountedTapePath()
            tapeInfo = if (nativeTapePath.isNotEmpty()) {
                val displayName = if (tapeInfo.path == nativeTapePath && tapeInfo.fileName.isNotEmpty()) {
                    tapeInfo.fileName
                } else {
                    File(nativeTapePath).name
                }
                MediaInfo(nativeTapePath, displayName, 0, activeKey, activeTitle)
            } else {
                MediaInfo()
            }
        }

        notifyListeners()
        if (missingFiles.isNotEmpty()) {
            val joined = missingFiles.joinToString(", ")
            val lang = getPrefs(context).uiLanguage
            mainHandler.post {
                Toast.makeText(
                    context.applicationContext,
                    UiStrings.t(
                        lang,
                        "元のメディアが見つかりません: $joined",
                        "Original media not found: $joined",
                        "未找到原始媒体文件: $joined"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun hasSnapshotSlot(context: Context, slot: Int): Boolean {
        val active = resolveActiveGame() ?: return false
        return slotFile(slot, active.first).exists()
    }

    fun saveSnapshotSlot(context: Context, slot: Int): Boolean {
        if (!isCoreInitialized || !hasRequiredBios()) return false
        val active = resolveActiveGame() ?: return false
        val (activeKey, activeTitle) = active
        val local = slotFile(slot, activeKey)
        val ok = Quasi88Native.nativeSaveState(local.absolutePath)
        if (ok) {
            writeStateMediaMeta(local, activeKey, activeTitle)
            val metaFile = slotMetaFile(local)
            val treeStr = getPrefs(context).stateSaveTreeUri
            if (!treeStr.isNullOrEmpty()) {
                ioExecutor.execute {
                    try {
                        val dir = DocumentFile.fromTreeUri(context.applicationContext, Uri.parse(treeStr))
                        if (dir != null) {
                            syncFileToSaf(context.applicationContext, dir, local)
                            syncFileToSaf(context.applicationContext, dir, metaFile)
                        }
                    } catch (_: Exception) {}
                }
            }
        }
        return ok
    }

    fun loadSnapshotSlot(context: Context, slot: Int): Boolean {
        if (!isCoreInitialized || !hasRequiredBios()) return false
        val active = resolveActiveGame() ?: return false
        val (activeKey, activeTitle) = active
        val target = slotFile(slot, activeKey)
        var local: File? = if (target.exists()) target else null
        val treeStr = getPrefs(context).stateSaveTreeUri
        if (local == null) {
            if (!treeStr.isNullOrEmpty()) {
                try {
                    val targetName = target.name
                    val dir = DocumentFile.fromTreeUri(context.applicationContext, Uri.parse(treeStr))
                    if (dir != null) {
                        if (copySafFileIfPresent(context, dir, targetName, target)) {
                            copySafFileIfPresent(context, dir, "${targetName}.meta", slotMetaFile(target))
                            local = target
                        }
                    }
                } catch (_: Exception) {}
            }
        } else if (!slotMetaFile(local).exists() && !treeStr.isNullOrEmpty()) {
            try {
                val dir = DocumentFile.fromTreeUri(context.applicationContext, Uri.parse(treeStr))
                if (dir != null) {
                    copySafFileIfPresent(context, dir, "${local.name}.meta", slotMetaFile(local))
                }
            } catch (_: Exception) {}
        }
        if (local == null || !local.exists()) return false
        // Hard guard: refuse to load a state whose metadata belongs to a different game
        val meta = readStateMediaMeta(local)
        val savedKey = meta?.getProperty("game.key", "") ?: ""
        if (savedKey.isNotEmpty() && savedKey != activeKey) {
            Log.w("Quasi88Core", "Blocked cross-title state load: active=$activeKey saved=$savedKey")
            return false
        }
        val ok = Quasi88Native.nativeLoadState(local.absolutePath)
        if (ok) {
            restoreAndSyncMediaAfterStateLoad(context, local, activeKey, activeTitle)
        }
        return ok
    }

    fun setStateSaveFolder(context: Context, treeUri: Uri): Boolean {
        return try {
            context.contentResolver.takePersistableUriPermission(
                treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            getPrefs(context).stateSaveTreeUri = treeUri.toString()
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clearStateSaveFolder(context: Context) {
        getPrefs(context).stateSaveTreeUri = null
    }

    fun hasCustomStateSaveFolder(context: Context): Boolean =
        !getPrefs(context).stateSaveTreeUri.isNullOrEmpty()

    fun getStateSaveLocationDisplay(context: Context): String {
        val custom = getPrefs(context).stateSaveTreeUri
        return if (!custom.isNullOrEmpty()) {
            Uri.parse(custom).lastPathSegment?.substringAfter(':') ?: custom
        } else {
            "App Private / state"
        }
    }

    fun getActiveRomDisplayName(context: Context): String {
        resolveActiveGame()?.let { return it.second }
        val lang = getPrefs(context).uiLanguage
        return UiStrings.t(lang, "(ディスク未挿入)", "(No disk inserted)", "(未插入磁盘)")
    }

    // ---- Physical Keyboard / Gamepad Input Routing (3 modes matching NP2 KAI | Re) ----

    private fun emitPadKey(port: Int, bit: Int, pressed: Boolean) {
        val keyId = (port shl 8) or bit
        val prev = prevPadKeyStates[keyId] ?: false
        if (prev != pressed) {
            prevPadKeyStates[keyId] = pressed
            Quasi88Native.nativeSetKeyMatrix(port, bit, pressed)
        }
    }

    private fun clearAllPadKeys() {
        val snapshot = prevPadKeyStates.entries.toList()
        prevPadKeyStates.clear()
        for ((keyId, wasPressed) in snapshot) {
            if (wasPressed) {
                Quasi88Native.nativeSetKeyMatrix(keyId ushr 8, keyId and 0xFF, false)
            }
        }
    }

    fun onGamepadModeChanged() {
        padDirDpad = 0
        padDirAxis = 0
        padBtnMask = 0
        gpUp = false
        gpDown = false
        gpLeft = false
        gpRight = false
        gpBtnA = false
        gpBtnB = false
        gpBtnX = false
        gpBtnY = false
        joyBits = 0xFF
        if (isCoreInitialized) {
            Quasi88Native.nativeSetJoyState(0xFF)
            clearAllPadKeys()
        }
    }

    private fun syncPadState() {
        val mode = prefsInstance?.gamepadMode ?: 0
        val dir = padDirDpad or padDirAxis
        val up = (dir and 1) != 0 || gpUp
        val down = (dir and 2) != 0 || gpDown
        val left = (dir and 4) != 0 || gpLeft
        val right = (dir and 8) != 0 || gpRight

        when (mode) {
            0 -> {
                clearAllPadKeys()
                var bits = 0
                if (up) bits = bits or (1 shl 0)
                if (down) bits = bits or (1 shl 1)
                if (left) bits = bits or (1 shl 2)
                if (right) bits = bits or (1 shl 3)
                if (gpBtnA || gpBtnX) bits = bits or (1 shl 4)
                if (gpBtnB || gpBtnY) bits = bits or (1 shl 5)
                joyBits = bits.inv() and 0xFF
                Quasi88Native.nativeSetJoyState(joyBits)
            }
            1 -> {
                // Numpad 8/2/4/6 + Z(A) / X(B) / SPACE(X) / RET(Y)
                Quasi88Native.nativeSetJoyState(0xFF)
                emitPadKey(0x01, 0, up)      // KP_8
                emitPadKey(0x00, 2, down)    // KP_2
                emitPadKey(0x00, 4, left)    // KP_4
                emitPadKey(0x00, 6, right)   // KP_6
                emitPadKey(0x05, 2, gpBtnA)  // Z
                emitPadKey(0x05, 0, gpBtnB)  // X
                emitPadKey(0x09, 6, gpBtnX)  // SPACE
                emitPadKey(0x0E, 0, gpBtnY)  // RET
            }
            else -> {
                // Cursor keys + SPACE(A) / RET(B) / ESC(X) / LSHIFT(Y)
                Quasi88Native.nativeSetJoyState(0xFF)
                emitPadKey(0x08, 1, up)      // UP
                emitPadKey(0x0A, 1, down)    // DOWN
                emitPadKey(0x0A, 2, left)    // LEFT
                emitPadKey(0x08, 2, right)   // RIGHT
                emitPadKey(0x09, 6, gpBtnA)  // SPACE
                emitPadKey(0x0E, 0, gpBtnB)  // RET
                emitPadKey(0x09, 7, gpBtnX)  // ESC
                emitPadKey(0x0E, 2, gpBtnY)  // LSHIFT
            }
        }
    }

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (!isCoreInitialized) return false
        val keyCode = event.keyCode
        val pressed = (event.action == KeyEvent.ACTION_DOWN)
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) return false

        val src = event.source
        val isGamepadSrc =
            (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK ||
            (src and InputDevice.SOURCE_DPAD) == InputDevice.SOURCE_DPAD

        // Hardware gamepad action buttons (always routed as gamepad regardless of source)
        when (keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> { gpBtnA = pressed; syncPadState(); return true }
            KeyEvent.KEYCODE_BUTTON_B -> { gpBtnB = pressed; syncPadState(); return true }
            KeyEvent.KEYCODE_BUTTON_X -> { gpBtnX = pressed; syncPadState(); return true }
            KeyEvent.KEYCODE_BUTTON_Y -> { gpBtnY = pressed; syncPadState(); return true }
            KeyEvent.KEYCODE_BUTTON_L1 -> {
                if (pressed && event.repeatCount == 0) {
                    val next = if (isFf2xBgm) Quasi88Native.SPEED_NORMAL else Quasi88Native.SPEED_FF_2X_BGM
                    setSpeedMode(next)
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_R1 -> {
                Quasi88Native.nativeSetKeyMatrix(0x0E, 2, pressed) // LSHIFT
                return true
            }
            KeyEvent.KEYCODE_BUTTON_START -> {
                Quasi88Native.nativeSetKeyMatrix(0x0E, 0, pressed) // RET
                return true
            }
            KeyEvent.KEYCODE_BUTTON_SELECT -> {
                Quasi88Native.nativeSetKeyMatrix(0x09, 7, pressed) // ESC
                return true
            }
        }

        // D-pad directional keys
        when (keyCode) {
            KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (isGamepadSrc) {
                    when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> {
                            padDirDpad = if (pressed) (padDirDpad or 1) else (padDirDpad and 1.inv())
                            gpUp = pressed
                        }
                        KeyEvent.KEYCODE_DPAD_DOWN -> {
                            padDirDpad = if (pressed) (padDirDpad or 2) else (padDirDpad and 2.inv())
                            gpDown = pressed
                        }
                        KeyEvent.KEYCODE_DPAD_LEFT -> {
                            padDirDpad = if (pressed) (padDirDpad or 4) else (padDirDpad and 4.inv())
                            gpLeft = pressed
                        }
                        KeyEvent.KEYCODE_DPAD_RIGHT -> {
                            padDirDpad = if (pressed) (padDirDpad or 8) else (padDirDpad and 8.inv())
                            gpRight = pressed
                        }
                    }
                    syncPadState()
                } else {
                    // Pure external keyboard arrow keys -> PC-88 cursor keys
                    val arrow = when (keyCode) {
                        KeyEvent.KEYCODE_DPAD_UP -> Pair(0x08, 1)
                        KeyEvent.KEYCODE_DPAD_DOWN -> Pair(0x0A, 1)
                        KeyEvent.KEYCODE_DPAD_LEFT -> Pair(0x0A, 2)
                        else -> Pair(0x08, 2)
                    }
                    Quasi88Native.nativeSetKeyMatrix(arrow.first, arrow.second, pressed)
                }
                return true
            }
        }

        val mapped = PC88KeyMatrix.mapAndroidKeyCode(keyCode) ?: return false
        if (mapped.isToggle) {
            if (pressed && event.repeatCount == 0) {
                Quasi88Native.nativeToggleLockKey(mapped.port, mapped.bit)
            }
        } else {
            Quasi88Native.nativeSetKeyMatrix(mapped.port, mapped.bit, pressed)
        }
        return true
    }

    fun handleMotionEvent(ev: MotionEvent): Boolean {
        if (!isCoreInitialized) return false
        val src = ev.source
        if ((src and InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK &&
            (src and InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD
        ) return false
        if (ev.action != MotionEvent.ACTION_MOVE) return false

        val hatX = ev.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hatY = ev.getAxisValue(MotionEvent.AXIS_HAT_Y)
        val stickX = ev.getAxisValue(MotionEvent.AXIS_X)
        val stickY = ev.getAxisValue(MotionEvent.AXIS_Y)
        val ax = if (kotlin.math.abs(hatX) > 0.4f) hatX else stickX
        val ay = if (kotlin.math.abs(hatY) > 0.4f) hatY else stickY

        var mask = 0
        if (ay < -0.45f) mask = mask or 1
        if (ay > 0.45f) mask = mask or 2
        if (ax < -0.45f) mask = mask or 4
        if (ax > 0.45f) mask = mask or 8

        if (mask != padDirAxis) {
            padDirAxis = mask
            syncPadState()
        }
        return true
    }
}

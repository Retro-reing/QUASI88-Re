# QUASI88 | Re User Manual (English)

> **Language**: [日本語](manual_ja.md) | **English** | [简体中文](manual_zh.md) | [← Back to README](../README.md)

**QUASI88 | Re** (`v1.0.0`) is a **dual-screen / single-screen NEC PC-8801 emulator for Android** built with a 100% permissive license stack.  
Based on `QUASI88 0.7.4` (BSD-3-Clause), it completely removes all MAME / XMAME / FMGen / GPL / LGPL code and replaces the sound generator with **`ymfm` (BSD-3-Clause)**.

---

## 1. Overview & System Requirements

- **OS**: Android 9.0 (API 28) or higher
- **ABI**: `arm64-v8a`
- **Graphics**: OpenGL ES 3.0 required
- **Package ID**: `com.quasi88re.clean`
- **Verified Device**: Retroid Pocket Duo Lite (Android 15 dual-screen handheld)
- **License Stack**: Original Work ([LICENSE](../LICENSE)) + `QUASI88 0.7.4` (BSD-3-Clause) + `ymfm` (BSD-3-Clause) + `BIZ UDGothic` (SIL OFL 1.1)

---

## 2. Initial Setup (ROM / BIOS / FONT / Rhythm WAV via SAF)

### No ROMs Bundled
This app and its APK contain **zero** NEC PC-8801 **IPL ROMs, BIOS, FONTs, pseudo-BIOS, `2608_*.wav`, or game/disk/tape images**.  
Place your own lawfully obtained files in a folder on your device and select that folder via Android SAF (Storage Access Framework).

### How to Select Your BIOS / ROM Folder
1. Open the **`DISK・Settings`** tab on the lower screen (or use the keyboard toggle icon on single-screen devices).
2. In the **`Gamepad / BIOS・FONT`** card, tap **`Select BIOS / FONT Folder`**.
3. Pick the folder containing your PC-88 ROM files and grant access.
4. Once imported, the status badge turns red (**`✓ BIOS Loaded`**) and detected ROM chips (`N88` / `EXT` / `N` / `DISK` / `FONT` / `KANJI1` / `KANJI2` / `ADPCM`) light up.

### Supported Files (Case-Insensitive)

| Requirement | Filename(s) | Purpose |
| :--- | :--- | :--- |
| **Required** | `N88.ROM` | Main BIOS (the emulator shows a guide overlay and will not boot without it) |
| **Recommended** | `DISK.ROM` (`N88SUB.ROM`) | Disk BIOS (required for FDD booting & access) |
| **Recommended** | `N88EXT0.ROM`–`N88EXT3.ROM` (`N88_0.ROM`–`N88_3.ROM`) | Extended ROMs (for V2 / V1H modes) |
| **Recommended** | `N88N.ROM` (`N80.ROM`) | N-BASIC compatibility ROM |
| **Optional** | `FONT.ROM` / `FONT2.ROM` | Hardware ANK font ROM |
| **Optional** | `KANJI1.ROM` (`N88KNJ1.ROM`) | JIS Level 1 Kanji ROM |
| **Optional** | `KANJI2.ROM` (`N88KNJ2.ROM`) | JIS Level 2 Kanji ROM |
| **Optional** | `N88JISHO.ROM` / `JISYO.ROM` | Dictionary ROM |
| **Optional** | `2608_bd.wav`, `2608_sd.wav`, `2608_top.wav`, `2608_hh.wav`, `2608_tom.wav`, `2608_rim.wav` | Individual YM2608 rhythm WAVs (compatible with `NP2 KAI | Re`) |
| **Optional** | `ym2608_adpcm_rom.bin`, `2608_adpcm.bin`, `rhythm.rom` | Single 8 KB YM2608 rhythm ROM binary |

### YM2608 Rhythm Sound WAVs (PC-98 Compatible)
- Place the six `2608_*.wav` files in the same SAF BIOS/ROM folder for automatic detection.
- When both a binary ROM and individual WAVs exist, **individual WAVs take priority per channel**.
- Supports PCM (8 / 16 / 24 / 32-bit) and IEEE float 32-bit WAVs with automatic resampling.
- Missing or corrupted WAV channels safely fall back to **silence** without crashing. Status is displayed as `Rhythm: WAV X/6 Loaded` / `Binary Loaded` / `Not Loaded`.

### Fresh-Install Font Behavior
- When no real font ROM is loaded, **`UD Gothic (BIZ UDGothic)`** (SIL OFL 1.1) is used by default.
- On first import of `FONT.ROM` or `KANJI1.ROM` after a fresh install, the display font automatically switches to **`BIOS Font`** (unless you already chose a font manually). You can toggle freely afterwards.

---

## 3. Screen Layout, HUD & Unified 5-Category Button Theme

### Dual-Screen Layout & Single-Screen Fallback
- **Upper Screen**: PC-88 CRT display with top-right HUD (speed badge, FDD 1 / FDD 2 access lamps, keyboard icon button).
- **Lower Screen**: Control & input panel with 3 tabs:
  - **`Keyboard`**: Full 6-row PC-8801mkIISR touch keyboard
  - **`Touchpad`**: PC-88 bus mouse touchpad
  - **`DISK・Settings`**: Controls, drives, shaders, hardware settings, gamepad/BIOS, language & licenses
- The lower top bar also shows the current clock (`HH:mm`) and battery level (`BAT XX%` / `⚡XX%`).
- Tap **`Swap Screens`** to flip upper and lower displays at any time. Single-screen devices automatically use a fallback layout with full feature access.

### Upper-Screen HUD & Drive Lamps
- **Speed Badge**: Amber `FF 2.0x` when FF is active; red `SKIP X.Xx` when SKIP is active.
- **FDD 1 / FDD 2 Access Lamps**:
  - Dark gray: Empty
  - Dark red (`#5C1818`): Mounted (idle)
  - Bright red glow (`#FF2424`): Accessing (read / write)

### Unified 5-Category Button Color Theme (`ButtonTheme.kt`)
Shared with `NP2 KAI | Re` and `X68K | Re`:

| Color | Category | Meaning / Examples |
| :--- | :--- | :--- |
| **Blue (`#2563EB`)** | Exclusive Options | Live switches with no reboot (shaders, aspect ratio, gamepad mode, display font, language, Mono / Warm Sound, OPNA / OPN, tabs) |
| **Red (`#DC2626`) + `↻`** | Reboot / Reset | Confirmed reboot settings (`↻ V2 / V1H / V1S / N-BASIC`, `↻ 4MHz / 8MHzS / 8MHzH`, `↻ 24kHz / 15kHz`). `↻ Reset` executes immediately without confirmation |
| **Teal (`#0D9488`)** | Session Actions | Frequent actions (`Swap Screens`, `Save1..6`, `Load1..6`, FDD/Tape select & rewind, blank 2D disk creator). Populated `Load` turns green **`#059669`** with a green lamp; active Pause/SKIP is red **`#DC2626`**, FF is amber **`#D97706`** |
| **Slate (`#475569`)** | Setup / Aux | Infrequent setup & eject controls (BIOS folder, state folder/default, Display Details, slider reset, Licenses, Eject) |
| **Purple (`#7C3AED` ⇄ `#9333EA`) + `⇄`** | Dual-Press Toggle | Series-shared dual-press mode toggle role (not used in the standard PC-88 control deck) |

---

## 4. Basic Operations (FDD, Cassette Tape & Per-Title State Saves)

### Floppy Disk Drives (FDD 1 / FDD 2)
- **Formats**: `.d88`, `.88d`, `.d77`, `.2d` (case-insensitive)
- Raw 2D (327,680 / 344,064 B) and 2DD (655,360 B) images are automatically converted to `*_conv.d88`; truncated D88 images are padded to `*_pad.d88`.
- Use the **`Drives (FDD 1・2 / Cassette Tape)`** card to **Select** or **Eject** media per drive.
- **`Create Blank 2D Disk`** generates a formatted 2D user disk (`USERDISK_XXXX.d88`, 348,848 B).

### Cassette Tape (`.t88` / `.cmt`)
- **Formats**: `.t88`, `.cmt` (case-insensitive)
- Supports **Select**, **Rewind**, and **Eject**, displaying the currently mounted filename.
- Common loading commands inside PC-88 BASIC:
  - BASIC program: `CLOAD` then `RUN` (or `CLOAD "NAME"`)
  - Machine-code tape: `MON` then `L` (displays `*L` while loading)

### Per-Title State Saves (6 Slots + Automatic Disk / Tape Restore)
- Provides 6 slots: **`Save1`–`Save6`** and **`Load1`–`Load6`**.
- States are **scoped per ROM folder (game title)**. At least **one disk or tape must be mounted** so the emulator can identify the active title.
- **Automatic Disk / Tape Configuration Restore**: If you save on a demo/opening disk and later swap to the game disk, loading that slot **automatically restores the exact FDD 1 / FDD 2 / Tape combination** from when you saved.
- Metadata guards (`.q88.meta`) prevent accidentally loading another title's state.
- Occupied `Load` buttons turn green (`#059669`) and prompt for confirmation before loading.
- Use **`Select Folder`** / **`Reset Default`** to store states in an external SAF folder or internal app storage.

---

## 5. Hardware, Sound & Video Settings

### PC-88 Hardware (`PC-88 Hardware` Card)

| Setting | Options | Applied | Notes |
| :--- | :--- | :--- | :--- |
| **BASIC Mode** | `↻ V2` (default), `↻ V1H`, `↻ V1S`, `↻ N-BASIC` | Reboot | V2: mkIISR+, V1H: V1 High-speed, V1S: V1 Standard, N-BASIC: PC-8001 compat |
| **CPU Clock** | `↻ 4MHz`, `↻ 8MHzS` (default), `↻ 8MHzH` | Reboot | 4MHz: standard, 8MHzS: FH/MH with wait, 8MHzH: FE2/MC no-wait fastest |
| **Monitor** | `↻ 24kHz (400L)` (default), `↻ 15kHz (200L)` | Reboot | 24kHz: 640×400 high-res, 15kHz: 640×200 standard |
| **Sound Board** | `OPNA (SB II)` (default), `OPN (SB I)` | **Live** | Switch between YM2608 and YM2203 without rebooting |

### Audio DSP & Background Handling
Two live DSP toggles sit in the **`Controls / Speed / Audio / Savestates`** card:
- **Left — `Mono (PC-88 SP)`** (default OFF): 280 Hz HPF + 950 Hz (`Q=1.10`) cabinet resonance BPF + 2.9 kHz (`Q=0.78`) paper-cone LPF (loudness-matched).
- **Right — `Warm Sound`** (default ON): 360 Hz warm low-mid shelf + 4-pole 24 dB/oct 3.6 kHz analog-style LPF + soft saturation.
- Uses low-latency AAudio (with automatic fallback to standard performance mode), a lock-free SPSC ring buffer, 4-point Hermite DRC, DC blocker, soft-knee clipper, and 128-sample fade-in.
- Automatically pauses audio and releases AudioFocus when backgrounded, sleeping, or closing a clamshell dual-screen lid, and cleanly resumes on return (no audio conflict when switching with `NP2 KAI | Re` or `X68K | Re`).

### OpenGL ES 3.0 Shaders & Display Details
- **10 Shaders**: `Nearest`, `Sharp Bilinear`, **`Super-xBR 2-Pass` (default)**, `xBR-lv2`, `Scale2x`, `Jinc2-Sharper`, `PC-88 CRT`, `CRT-Lottes`, `CRT-Easymode`, `LCD-Grid`
- **4 Aspect Modes**: `4:3 (CRT)` (default), `16:10 (1:1)`, `Integer Scale`, `Full Screen`
- **Collapsible Display Details**: Scanline intensity (0%), Aperture Mask (10%), Sharpness (65%), Curvature (0.00), Vignette (8%), Chromatic Aberration (0.2 px), **`Smoothstep`** (ON), **`200-Line Scanlines`** (OFF — tailored for PC-88 640×200 color mode), `Reset Sliders`, and `All Effects OFF`.

---

## 6. Input & Convenience Features

### Speed Controls & Reset
- **`Pause`**: Pauses emulation (highlighted red)
- **`FF`**: **Locked 2.0×** fast-forward (BGM keeps 1× speed/pitch)
- **`SKIP`**: Silent max-speed skip
- **`↻ Reset`**: Immediate reset **without** a confirmation dialog

### Touch Keyboard (`Keyboard` Tab)
- Full 6-row PC-8801mkIISR layout (`STOP`, `COPY`, `f.1`–`f.10`, `R.UP`, `R.DN`, `INS`, `DEL`, `CLR`, `変換`, `決定`, `PC`).
- Sticky `CTRL` / `SHIFT` / `GRPH` modifiers and LED-backed `CAPS` / `カナ` toggles.

### Touchpad (`Touchpad` Tab — PC-88 Bus Mouse)
- Active only while the `Touchpad` tab is visible.
- Drag to move, 1-finger tap = Left click, 2-finger tap = Right click.
- Includes dedicated Left/Right hold buttons and 3 sensitivity presets (`Low 0.75x`, **`Med 1.25x` default**, `High 2.0x`).

### Android Gamepad (3 Modes)
Switch modes in the **`Gamepad / BIOS・FONT`** card. A **live key-mapping caption** updates directly beneath the buttons in all 3 languages.

- **All modes**: `L1` = `FF`, `R1` = `SHIFT`, `START` = `RET`, `SELECT` = `ESC`

| Mode | D-Pad / Left Stick | `A` | `B` | `X` | `Y` |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **`Pad: Joystick`** | Joystick | `Btn1` | `Btn2` | `Btn1` | `Btn2` |
| **`Pad: Numpad+ZX`** | Numpad `8 / 2 / 4 / 6` | `Z` | `X` | `SPACE` | `RET` |
| **`Pad: Cursor+SPC/RET`** | Arrows `↑ / ↓ / ← / →` | `SPACE` | `RET` | `ESC` | `SHIFT` |

### External USB / Bluetooth Keyboard
- Maps `F1`–`F10`, `F11`/`Break` (`STOP`), `F12` (`COPY`), `Home` (`CLR`), `End` (`HELP`), `PgUp`/`PgDn` (`R.UP`/`R.DN`), `Ins`/`Del`, `Shift`/`Ctrl`/`Alt` (`GRPH`), `CapsLock`/`ScrollLock` (`カナ`), and cursor keys directly to the PC-88 matrix.

### Display Font, Language & Licenses
- **Font**: `BIOS Font` ⇄ `UD Gothic (BIZ UDGothic)` (ANK updates immediately; Kanji on next redraw).
- **UI Language**: `日本語` / `English` / `简体中文`.
- **`Licenses / Credits`**: View full [LICENSE](../LICENSE), `THIRD_PARTY_LICENSES.txt`, and `BIZUDGothic_OFL.txt` in-app.

---

## 7. Troubleshooting / FAQ

- **"BIOS not loaded" overlay on startup**: Verify `N88.ROM` is inside your selected folder and re-select it via `Select BIOS / FONT Folder`.
- **A game fails to boot or runs too fast/slow**: Try **`↻ V1S` / `↻ V1H` with `↻ 4MHz`** for older PC-88 titles, or **`↻ N-BASIC`** for PC-8001 software.
- **YM2608 rhythm drums are silent**: Ensure `2608_bd.wav`–`2608_rim.wav` are in the BIOS folder (`WAV 6/6 Loaded`) and the sound board is set to `OPNA (SB II)`.
- **State Save / Load buttons are disabled**: Mount at least one FDD image or cassette tape so the app can scope slots to that title.
- **Scanlines look too dense on 640×200 color games**: Enable **`200-Line Scanlines`** under Display Details.

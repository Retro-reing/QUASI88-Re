# QUASI88 | Re

> 📖 **[日本語マニュアル](docs/manual_ja.md)** | **[English Manual](docs/manual_en.md)** | **[中文说明](docs/manual_zh.md)**

Android 向けの **2画面 / 1画面対応 NEC PC-8801 エミュレータ**（クリーン構成・100% パーミッシブライセンス専用フォーク）。  
Clean, 100% permissive-licensed dual-screen / single-screen NEC PC-8801 emulator for Android.  
面向 Android 的纯净 100% 宽松许可双屏 / 单屏 NEC PC-8801 模拟器。

[![Support on Ko-fi](https://img.shields.io/badge/Ko--fi-Support%20Retro--reing-ff5c9a?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/retro_reing)

**Version**: `1.0.0` | **Package**: `com.quasi88re.clean` (`arm64-v8a` / `minSdk 28` / `targetSdk 36`) | **Developer**: **Retro-reing** — <retro@nextwired.com>  
**姉妹プロジェクト (Retro-reing Clean Series)**: [**NP2 KAI | Re** (PC-9801 / PC-9821)](https://github.com/Retro-reing/NP2-KAI-Re) | [**X68K | Re** (Sharp X68000)](https://github.com/Retro-reing/X68K-Re)

---

## 日本語 (Japanese)

### 主な特徴
- **100% パーミッシブライセンス構成（MAME / XMAME / FMGen / GPL 完全排除）**
  - `QUASI88 0.7.4`（BSD-3-Clause）をベースに、`snddrv`（MAME/XMAME/FMGen）・`icooon-mono`・`shinonome` 等の混入箇所を完全削除。
  - 音源コアは **`ymfm`（BSD-3-Clause）** へ全面置換し、個人利用・メーカー商用同梱ともに同一のクリーン構成です。
- **OPN / OPNA ライブ切替 ＆ PC-98 互換 YM2608 リズム WAV ローダー**
  - `OPNA (SB II)` ⇄ `OPN (SB I)` を**再起動不要でライブ切替**可能。
  - PC-98 版（`NP2 KAI | Re`）と同じ個別リズム WAV（`2608_bd/sd/top/hh/tom/rim.wav`）および単一バイナリ（`ym2608_adpcm_rom.bin` / `2608_adpcm.bin` / `rhythm.rom`）を SAF フォルダから自動検出（未配置音色は無音フォールバック）。
- **高音質 AAudio 48kHz 出力 ＆ オーディオ DSP（ライブ切替）**
  - **サウンド・ウォーム（ウォーム LPF）**: 360Hz 低中域ウォームシェルフ ＋ 4次 24dB/oct 3.6kHz アナログ風 LPF ＋ アナログ飽和
  - **モノラル（実機SP）**: 280Hz HPF ＋ 950Hz Q=1.10 筐体共鳴 BPF ＋ 2.9kHz Q=0.78 紙コーン LPF（ON/OFF 聴感音量均一化）
  - ロックフリー SPSC リングバッファ ＋ 4点 Hermite 補間 DRC ＋ アンダーラン・ヒステリシス、DC ブロッカー、ソフトニークリッパー、128サンプルフェードイン
  - Qualcomm Android 15 端末を含む幅広い環境で安定動作する低遅延 AAudio 経路（`LOW_LATENCY` 優先・非対応時 `PERFORMANCE_MODE_NONE` へ自動フォールバック）を採用。
  - バックグラウンド遷移・スリープ・2画面端末の画面クローズ時の自動一時停止・AudioFocus 解放と、復帰時の自動復元に対応（他エミュレータとの同時切替も干渉なし）。
- **3モードクロック・FF 2.0倍速固定・OpenGL ES 3.0 シェーダー**
  - クロック: `4MHz` / `8MHzS`（FH・MH ウェイト有）/ `8MHzH`（FE2・MC ノーウェイト最速）
  - **`FF`（2.0倍速固定・BGM等速）** / **`SKIP`（無音・最速スキップ）**
  - OpenGL ES 3.0 シェーダー 10種（Nearest / Sharp Bilinear / Super-xBR 2-Pass / xBR-lv2 / Scale2x / Jinc2-Sharper / PC-88 CRT / CRT-Lottes / CRT-Easymode / LCD-Grid）、**200ライン走査線**対応。
- **2画面ネイティブ UI ＆ 統一 5カテゴリ ボタンカラーテーマ**
  - 上画面: PC-88 ディスプレイ / 下画面: フルキーボード・タッチパッド・ドライブ／設定パネル（上下画面入替・1画面フォールバック対応）
  - `NP2 KAI | Re` / `X68K | Re` と共通の 5カテゴリ配色（Blue / Red `↻` / Teal / Slate / Purple `⇄`）
  - **3言語 UI**: **日本語 / English / 简体中文**
- **快適なメディア・タイトル別ステートセーブ・フォント・ゲームパッド**
  - **FDD（2ドライブ）**: `.d88` / `.88d` / `.d77` / `.2d`（フォーマット済 2D USERDISK 自動作成対応）
  - **カセットテープ**: `.t88` / `.cmt`（挿入 / 巻戻し / 取出し）
  - **タイトル別ステートセーブ（6スロット）**: ROM フォルダ単位で独立管理し、デモディスク等でセーブした後にディスク入替を行っても、ロード時に**セーブ当時のディスク／テープ構成を自動復帰**（別タイトル間の誤ロード防止ガード付き、SAF 外部フォルダ保存対応）
  - **BIZ UDGothic フォント（SIL OFL 1.1）**: BIOS / FONT 未読込時はデフォルトで使用。実機フォント読込時はライブ切替可能
  - **ゲームパッド 3モード**: ジョイスティック / テンキー+ZX / カーソル+SPC/RET（ボタン直下に選択モードのキー割り当てを 3言語で動的表示）

### 動作環境・確認済み端末
- **OS**: Android 9.0 (API 28) 以上
- **ABI**: `arm64-v8a`
- **グラフィックス**: OpenGL ES 3.0 必須
- **動作確認済み端末 (Verified)**: Retroid Pocket Duo Lite（2画面 UI、FDD / `.t88` テープ、OPN / OPNA 音声、タイトル別ステートセーブ＋ディスク自動復帰、バックグラウンド切替確認済み）

### 操作説明書・クイックスタート
- 詳しい操作手順・5色ボタンの意味・キー割り当て・トラブルシューティングは [**日本語マニュアル (`docs/manual_ja.md`)**](docs/manual_ja.md) をご覧ください。
- 初回起動時は `DISK・設定` タブ → `ゲームパッド / BIOS・FONT` カード → **`BIOS / FONTフォルダを選択`** から、`N88.ROM` 等を配置したフォルダを SAF 経由で指定してください。

### ROM / メディアに関する注意
本アプリおよびリポジトリには NEC PC-8801 の **IPL ROM / BIOS / FONT / 疑似 BIOS / `2608_*.wav` / ゲームイメージ等は一切同梱されていません**。  
正当に入手した以下のファイルを端末内の任意フォルダに配置し、アプリ内の「BIOS / FONTフォルダを選択」から SAF 経由で指定してください。
- 必須: `N88.ROM`（推奨: `DISK.ROM` / `N88EXT0.ROM` / `N88N.ROM`）
- 任意: `FONT.ROM` / `KANJI1.ROM` / `KANJI2.ROM` / `2608_*.wav` または `ym2608_adpcm_rom.bin`

### ビルド方法（開発者向け）
```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
gradle -p android assembleDebug
```
本番用署名付き Release APK の作成には、以下の4つの環境変数を設定して `assembleRelease` を実行します（リポジトリ外のビルドスクリプト利用推奨）:
- `QUASI88_RE_KEYSTORE_PATH`
- `QUASI88_RE_KEYSTORE_PASSWORD`
- `QUASI88_RE_KEY_ALIAS`
- `QUASI88_RE_KEY_PASSWORD`

### ライセンス・メーカー向け商用同梱（第4条）
- **独自開発部分**: [LICENSE](LICENSE) を参照してください。個人・非商用利用は公式 GitHub Releases からの直接ダウンロードに限り無料です。
- **サードパーティ**: [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES) / `android/app/src/main/assets/licenses/THIRD_PARTY_LICENSES.txt` / `android/app/src/main/assets/fonts/BIZUDGothic_OFL.txt`
- **メーカー・販売者向け商用同梱ライセンス（契約書不要・自動付与 / 第4条）**:
  - **単体（1タイトル）**: 実機 2台提供（送料・関税送付元負担・返却不要） または USD $1,000
  - **シリーズバンドル 2タイトル（例: PC-88 + PC-98 / X68000）**: 実機 2台 ＋ USD $750 または USD $1,800
  - **シリーズバンドル 3タイトル（PC-98 + PC-88 + X68000）**: 実機 2台 ＋ USD $1,500 または USD $2,500
  - 同一モデルに対する実機提供は Retro-reing シリーズ全体で**上限 2台**までです（提供済みモデルに追加同梱する場合は送金オプションまたは差額）。商用出荷前に <retro@nextwired.com> までご連絡ください。

### 姉妹プロジェクト (Retro-reing Clean Series)
- [**NP2 KAI | Re**](https://github.com/Retro-reing/NP2-KAI-Re) — Android 向け 2画面対応 NEC PC-9801 / PC-9821 エミュレータ
- [**X68K | Re**](https://github.com/Retro-reing/X68K-Re) — Android 向け 2画面対応 Sharp X68000 エミュレータ

---

## English

### Highlights
- **100% Permissive Clean Core**: Built on `QUASI88 0.7.4` (BSD-3-Clause) with all MAME / XMAME / FMGen / `icooon-mono` / `shinonome` / GPL / LGPL code completely removed. Audio synthesis uses **`ymfm` (BSD-3-Clause)** exclusively.
- **Live OPNA / OPN Switching & PC-98-Compatible Rhythm WAV Loader**: Switch between `OPNA (SB II)` and `OPN (SB I)` without rebooting. Auto-detects user-supplied `2608_bd/sd/top/hh/tom/rim.wav` (and binary rhythm ROM fallback) from the SAF BIOS folder.
- **AAudio 48 kHz DSP Audio Engine**: Warm Analog LPF (360 Hz warm shelf + 4-pole 3.6 kHz LPF), internal mono speaker voicing, lock-free SPSC ring buffer with 4-point Hermite DRC, DC blocker, soft-knee clipper, and clickless fade-in. Uses low-latency AAudio (`LOW_LATENCY` with automatic `NONE` fallback) and cleanly pauses & releases AudioFocus on backgrounding, sleep, and dual-screen lid close.
- **Dual-Screen Native UI & Shaders**: Upper PC-88 display + lower full keyboard / touchpad / control deck (with screen swap & single-screen fallback), 10 OpenGL ES 3.0 shaders with **200-line scanlines**, 3 clock modes (`4MHz` / `8MHzS` / `8MHzH`), locked **`FF 2.0×`**, silent **`SKIP`**, unified 5-category button theme, and 3-language UI (**Japanese / English / Simplified Chinese**).
- **Media, Per-Title State Saves & Accessibility**:
  - FDD (`.d88`/`.88d`/`.d77`/`.2d` + blank 2D USERDISK creator) and Cassette Tape (`.t88`/`.cmt` load/rewind/eject)
  - Per-title 6-slot state saves with **automatic disk/tape configuration restore** and cross-title load guard (optional external SAF folder)
  - Default **BIZ UDGothic** font overlay (`SIL OFL 1.1`) with live switching to user-supplied PC-88 font ROMs
  - 3 gamepad modes (Joystick / Numpad+ZX / Cursor+SPC/RET) with live key-mapping caption directly beneath the buttons

### Quick Start & Manual
- See the [**English User Manual (`docs/manual_en.md`)**](docs/manual_en.md) for full setup instructions, the 5-category button guide, media/savestate usage, gamepad mappings, and FAQ.
- On first launch, open `DISK・Settings` → `Gamepad / BIOS・FONT` → **`Select BIOS / FONT Folder`** to import your ROM folder via SAF.

### Requirements & ROM Notice
- **OS**: Android 9.0+ (`minSdk 28`), `arm64-v8a`, OpenGL ES 3.0 required
- **Verified**: Retroid Pocket Duo Lite
- **No ROMs / BIOS / Fonts / `2608_*.wav` / Game Images Bundled**: Provide your own lawfully obtained files via SAF (`N88.ROM` required; `DISK.ROM`, `N88EXT0.ROM`, `N88N.ROM`, `FONT.ROM`, `KANJI1/2.ROM`, `2608_*.wav` optional).

### License & Commercial Bundling (Section 4)
- **Original Work**: Free for personal, non-commercial use via official GitHub Releases only. See [LICENSE](LICENSE) and [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES).
- **Manufacturer & Seller Bundling License (Automatic, No Contract — Section 4)**:
  - **Single Title (1 Title)**: **2 retail units** (shipping/duties prepaid, non-returnable) OR **USD $1,000**
  - **Series Bundle (2 Titles)**: **2 retail units + USD $750** OR **USD $1,800**
  - **Series Bundle (3 Titles: PC-98 + PC-88 + X68000)**: **2 retail units + USD $1,500** OR **USD $2,500**
  - Maximum 2 retail units per Covered Model across the entire Retro-reing series. Contact <retro@nextwired.com> before commercial shipment.

### Related Projects
- [**NP2 KAI | Re**](https://github.com/Retro-reing/NP2-KAI-Re) — Dual-screen NEC PC-9801 / PC-9821 emulator for Android
- [**X68K | Re**](https://github.com/Retro-reing/X68K-Re) — Dual-screen Sharp X68000 emulator for Android

---

## 简体中文 (Simplified Chinese)

### 主要特性
- **100% 宽松许可纯净内核**：基于 `QUASI88 0.7.4`（BSD-3-Clause），彻底移除 MAME / XMAME / FMGen / `icooon-mono` / `shinonome` 及 GPL / LGPL 代码，音源全面替换为 **`ymfm`（BSD-3-Clause）**。
- **OPNA / OPN 实时切换与 2608 节奏 WAV 加载**：无需重启即可切换声卡；支持从 SAF 目录自动加载与 PC-98 版兼容的 `2608_bd/sd/top/hh/tom/rim.wav`。
- **AAudio 48kHz 音频 DSP 与后台释放**：暖色调 LPF、实机单声道扬声器模拟、无锁 SPSC 环形缓冲 + Hermite DRC；采用低延迟 AAudio（不支持时自动回退至标准模式），切到后台、休眠或合盖时自动暂停并释放音频焦点，返回前台自动恢复。
- **双屏原生 UI 与着色器**：支持上下屏互换、10 种 OpenGL ES 3.0 着色器（200 行扫描线）、`4MHz` / `8MHzS` / `8MHzH` 时钟、`FF 2.0x` / `SKIP`、**日 / 英 / 简中**三语界面及统一五色按钮主题。
- **媒体、按游戏标题即时存档与字体**：支持 FDD（`.d88/.88d/.d77/.2d` + 空白 2D 磁盘创建）与磁带（`.t88/.cmt` 插入/倒带/弹出）；按游戏独立管理 6 个即时存档槽位并**自动恢复存档时的磁盘/磁带配置**；默认内置 **BIZ UDGothic** 字体（SIL OFL 1.1），支持与实机字体实时切换；手柄按钮下方实时显示当前模式键位映射。

### 快速开始与使用手册
- 完整安装说明、五色按钮说明、存档/媒体操作、手柄键位表与 FAQ 请查看 [**简体中文使用手册 (`docs/manual_zh.md`)**](docs/manual_zh.md)。
- 首次启动请在 `DISK・设置` 标签页 → `手柄 / BIOS・FONT` 卡片 → **`选择 BIOS / FONT 文件夹`** 中通过 SAF 指定存放 `N88.ROM` 的文件夹。

### ROM 声明与商用授权（第4条）
- 本应用**不包含任何 NEC PC-8801 ROM / BIOS / 字体 / `2608_*.wav` / 游戏镜像**，请通过 SAF 自行指定合法备份的文件。
- **个人非商用免费**；硬件厂商/销售商可通过 [LICENSE](LICENSE) 第 4 条免签合同自动取得预装/捆绑授权（单标题：2台样机或 USD $1,000；2标题捆绑：2台样机 + USD $750 或 USD $1,800；3标题捆绑：2台样机 + USD $1,500 或 USD $2,500；同一型号在全系列最多提供 2 台样机）。联系邮箱：<retro@nextwired.com>。

### 姐妹项目 (Retro-reing Clean Series)
- [**NP2 KAI | Re**](https://github.com/Retro-reing/NP2-KAI-Re)（PC-9801 / PC-9821）
- [**X68K | Re**](https://github.com/Retro-reing/X68K-Re)（Sharp X68000）

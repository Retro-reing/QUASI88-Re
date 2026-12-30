# QUASI88 | Re v1.0.0 — Release Notes

> 📖 **[日本語マニュアル](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_ja.md)** | **[English Manual](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_en.md)** | **[中文说明](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_zh.md)**

- **Version**: `1.0.0` (`versionCode = 1`)
- **Package ID**: `com.quasi88re.clean`
- **ABI / SDK**: `arm64-v8a` / `minSdk 28` (Android 9.0+) / `targetSdk 36` / OpenGL ES 3.0
- **Asset**: `QUASI88-Re-v1.0.0.apk`
- **SHA-256**: `7443A33158FF6CE4B8671FB47E30BFCF6E10B5081143B8A71CE38C47C783A4BF`
- **Size**: `7,194,209 bytes (6.86 MB)`

---

## 日本語 (Japanese)

`QUASI88 | Re` 初回正式リリース（`v1.0.0`）です。  
`QUASI88 0.7.4`（BSD-3-Clause）をベースに MAME / XMAME / FMGen / GPL / LGPL 関連コードを完全排除し、音源を **`ymfm`（BSD-3-Clause）** へ全面置換した、100% パーミッシブライセンス構成の Android 向け 2画面対応 PC-8801 エミュレータです。

### 主な搭載機能
- **100% クリーン構成**: `ymfm` OPN / OPNA + PC-88 BEEP / CMD SING 実装（ROM / BIOS / FONT / 疑似 BIOS / `2608_*.wav` / ゲームイメージ同梱 **0 件**）
- **OPNA / OPN ライブ切替 ＆ YM2608 個別 WAV リズム音源**: 再起動不要の音源切替、`NP2 KAI | Re` 互換 `2608_bd/sd/top/hh/tom/rim.wav` 自動検出
- **高音質 AAudio 48kHz DSP 出力**: サウンド・ウォーム LPF、実機モノラル SP 特性、ロックフリー SPSC リングバッファ + 4点 Hermite 補間 DRC、低遅延 AAudio（非対応時 `PERFORMANCE_MODE_NONE` 自動フォールバック）＋バックグラウンド・スリープ・画面クローズ時の自動一時停止／AudioFocus 解放・復帰に対応
- **2画面ネイティブ UI / 10種シェーダー**: 上下画面入替、バックグラウンド自動一時停止・AudioFocus 解放／復帰、OpenGL ES 3.0 シェーダー 10種、**200ライン走査線**対応
- **3クロック ＆ 2倍速モード**: `4MHz` / `8MHzS` / `8MHzH`（ノーウェイト）、`FF`（2.0倍速固定・BGM等速） / `SKIP`（無音最速）
- **FDD / カセットテープ / タイトル別ステートセーブ**: `.d88`/`.88d`/`.d77`/`.2d`（空 2D ディスク作成対応）、`.t88`/`.cmt`（挿入 / 巻戻し / 取出し）、ROM フォルダ別 6スロット（セーブ時のディスク・テープ構成を自動復帰、SAF 外部保存対応）
- **BIZ UDGothic（SIL OFL 1.1）＆ 3言語 UI**: BIOS 未読込時は UD ゴシック標準・実機フォントとライブ切替可、日本語 / English / 简体中文、統一 5カテゴリ ボタンテーマ
- **ゲームパッド 3モード**: ジョイスティック / テンキー+ZX / カーソル+SPC/RET（選択中モードの各ボタン割り当てを直下に表示）

### 初回導入の要点
- ROM / BIOS / FONT / `2608_*.wav` / ゲームイメージは**一切同梱されていません**。
- ご自身で用意した `N88.ROM`（必須）や `DISK.ROM` / `N88EXT0.ROM`〜`3.ROM` / `FONT.ROM` / `KANJI1.ROM` / `2608_*.wav`（任意）を端末内のフォルダに配置し、**`DISK・設定` → `ゲームパッド / BIOS・FONT` → `BIOS / FONTフォルダを選択`** から SAF 経由で指定してください。
- 詳しい操作手順・5色ボタン・キー割り当て・FAQ は [**日本語マニュアル**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_ja.md) をご覧ください。

### 動作確認済み端末
- **Retroid Pocket Duo Lite**（Android 15 2画面端末）

### ライセンス・商用同梱について
- 個人・非商用利用は公式 GitHub Releases からの直接ダウンロードに限り無料です。
- 独自開発部分（タイトル別ステートセーブおよびディスク／テープ構成自動復帰機能を含む）およびメーカー・販売者向け商用同梱ライセンス（第4条：単体 / 2タイトルバンドル / 3タイトルバンドル・実機上限 2台ルール）は [LICENSE](https://github.com/Retro-reing/QUASI88-Re/blob/main/LICENSE) をご確認ください。

### 姉妹プロジェクト (Retro-reing Clean Series)
- [NP2 KAI | Re](https://github.com/Retro-reing/NP2-KAI-Re) (PC-9801 / PC-9821)
- [X68K | Re](https://github.com/Retro-reing/X68K-Re) (Sharp X68000)

---

## English

Initial official release (`v1.0.0`) of **QUASI88 | Re**, a clean, 100% permissive-licensed dual-screen NEC PC-8801 emulator for Android powered by `QUASI88 0.7.4` (BSD-3-Clause) and **`ymfm` (BSD-3-Clause)**. All MAME / XMAME / FMGen / GPL / LGPL code has been removed.

### Key Highlights
- **100% Permissive & Zero Bundled Assets**: No ROM, BIOS, FONT, pseudo-BIOS, `2608_*.wav`, or game images included; user files are loaded via SAF.
- **Live OPNA / OPN Switch & `2608_*.wav` Rhythm Loader**: Switch sound boards without rebooting; compatible with `NP2 KAI | Re` individual rhythm WAVs.
- **48 kHz AAudio DSP & Clean Background Handling**: Warm LPF, mono speaker voicing, lock-free SPSC + 4-point Hermite DRC, low-latency AAudio with automatic `NONE` fallback, and clean pause / AudioFocus release & recovery across backgrounding, sleep, and dual-screen lid close.
- **Dual-Screen UI, Shaders & Speed Modes**: Upper/lower screen swap, 10 OpenGL ES 3.0 shaders with **200-line scanlines**, `4MHz` / `8MHzS` / `8MHzH`, locked `FF 2.0×`, silent `SKIP`.
- **Media & Per-Title State Saves**: FDD (`.d88`/`.88d`/`.d77`/`.2d` + blank 2D disk creator), Tape (`.t88`/`.cmt` load/rewind/eject), and per-title 6-slot state saves with **automatic disk/tape configuration restore**.
- **Accessibility & Localization**: Default **BIZ UDGothic** overlay (`SIL OFL 1.1`) with live font switching, 3-language UI (**JA / EN / ZH**), unified 5-category button theme, and 3 gamepad modes with live key-mapping caption.

### First-Time Setup
- No ROM, BIOS, FONT, `2608_*.wav`, or game images are bundled.
- Place your lawfully obtained `N88.ROM` (required) and optional `DISK.ROM` / `N88EXT0–3.ROM` / `FONT.ROM` / `KANJI1.ROM` / `2608_*.wav` files in a folder and select it via **`DISK・Settings` → `Gamepad / BIOS・FONT` → `Select BIOS / FONT Folder`**.
- Full documentation: [**English Manual**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_en.md) | [**日本語マニュアル**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_ja.md) | [**中文说明**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_zh.md)

### Verified Device
- **Retroid Pocket Duo Lite** (Android 15 dual-screen handheld)

### License & Commercial Bundling
- Free for personal, non-commercial use via official GitHub Releases.
- Commercial bundling terms (Section 4 — 1 / 2 / 3-title bundles, 2-unit cap across the Retro-reing series) are documented in [LICENSE](https://github.com/Retro-reing/QUASI88-Re/blob/main/LICENSE). Contact: <retro@nextwired.com>

---

## 简体中文 (Simplified Chinese)

`QUASI88 | Re` 首个正式版本（`v1.0.0`），基于 `QUASI88 0.7.4`（BSD-3-Clause）与 **`ymfm`（BSD-3-Clause）** 的 100% 宽松许可双屏 NEC PC-8801 模拟器。已彻底移除所有 MAME / XMAME / FMGen / GPL / LGPL 代码，不捆绑任何 ROM / BIOS / `2608_*.wav` / 游戏镜像。

- **首次使用**：请将合法备份的 `N88.ROM`（必需）及可选的 `DISK.ROM` / `FONT.ROM` / `KANJI1.ROM` / `2608_*.wav` 放入同一文件夹，通过 **`DISK・设置` → `手柄 / BIOS・FONT` → `选择 BIOS / FONT 文件夹`** 导入。
- **使用手册**：[**中文说明**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_zh.md) | [**日本語マニュアル**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_ja.md) | [**English Manual**](https://github.com/Retro-reing/QUASI88-Re/blob/main/docs/manual_en.md)

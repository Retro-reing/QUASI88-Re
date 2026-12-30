// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
#include "AndroidCore.h"
#include "Quasi88YmfmSound.h"

#include <android/log.h>
#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <dirent.h>
#include <strings.h>
#include <sys/resource.h>
#include <sys/stat.h>

extern "C" {
#include "quasi88.h"
#include "initval.h"
#include "fname.h"
#include "file-op.h"
#include "memory.h"
#include "pc88main.h"
#include "pc88sub.h"
#include "pc88cpu.h"
#include "intr.h"
#include "emu.h"
#include "drive.h"
#include "fdc.h"
#include "screen.h"
#include "keyboard.h"
#include "soundbd.h"
#include "suspend.h"
#include "snddrv.h"
#include "event.h"

int  quasi88_is_started(void);
void quasi88_android_step_frame(int do_draw);
void q88_intr_update_sound_timers_for_scale(int scale);
void pc88main_update_sound_port(void);
extern int q88_sound_timer_scale;
extern unsigned char key_scan[0x12];
}

namespace {

uint64_t NowUs()
{
	auto now = std::chrono::steady_clock::now().time_since_epoch();
	return static_cast<uint64_t>(
		std::chrono::duration_cast<std::chrono::microseconds>(now).count());
}

struct UiVmLock
{
	std::recursive_mutex& m;
	std::atomic<int>& waiters;
	UiVmLock(std::recursive_mutex& mtx, std::atomic<int>& w) : m(mtx), waiters(w)
	{
		waiters.fetch_add(1, std::memory_order_acq_rel);
		m.lock();
		waiters.fetch_sub(1, std::memory_order_acq_rel);
	}
	~UiVmLock() { m.unlock(); }
};

void CopyBounded(char* dst, size_t dstSize, const std::string& src)
{
	if (!dst || dstSize == 0) return;
	const size_t n = std::min(src.size(), dstSize - 1);
	if (n > 0) std::memcpy(dst, src.data(), n);
	dst[n] = '\0';
}

int PopcountRange(const uint8_t* ptr, size_t len)
{
	int count = 0;
	for (size_t i = 0; i < len; ++i)
		count += __builtin_popcount(ptr[i]);
	return count;
}

bool IsValidAnkFontBuffer(const uint8_t* buf)
{
	if (!buf) return false;
	const int spacePop = PopcountRange(buf + 0x20 * 8, 8);
	if (spacePop > 8) return false;

	static const char* kSamples = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";
	int valid = 0;
	for (const char* p = kSamples; *p; ++p)
	{
		const int pop = PopcountRange(buf + static_cast<uint8_t>(*p) * 8, 8);
		if (pop >= 4 && pop <= 52)
			++valid;
	}
	return valid >= 30;
}

int Kanji1WordOffset(uint16_t code)
{
	if (code >= 0x2121 && code <= 0x277F)
		return ((code & 0x0060) << 7) | ((code & 0x0700) << 1) | ((code & 0x001F) << 4);
	if (code >= 0x3021 && code <= 0x4F53)
		return ((code & 0x0060) << 9) | ((code & 0x1F00) << 1) | ((code & 0x001F) << 4);
	return -1;
}

int Kanji2WordOffset(uint16_t code)
{
	if (code >= 0x5021 && code <= 0x6F7E)
		return ((code & 0x0060) << 9) | ((code & 0x0F00) << 1) | ((code & 0x001F) << 4) | (code & 0x2000);
	return -1;
}

bool IsValidKanji1Buffer(const uint8_t* buf)
{
	if (!buf) return false;
	const int spaceWord = Kanji1WordOffset(0x2121);
	if (spaceWord < 0 || PopcountRange(buf + spaceWord * 2, 32) > 16)
		return false;

	static const uint16_t kSamples[] = {
		0x2422, 0x2424, 0x2426, 0x2522, 0x3021, 0x3022, 0x3441, 0x467C
	};
	int valid = 0;
	for (uint16_t code : kSamples)
	{
		const int w = Kanji1WordOffset(code);
		if (w >= 0)
		{
			const int pop = PopcountRange(buf + w * 2, 32);
			if (pop >= 12 && pop <= 220)
				++valid;
		}
	}
	return valid >= 6;
}

bool IsValidKanji2Buffer(const uint8_t* buf)
{
	if (!buf) return false;
	static const uint16_t kSamples[] = {
		0x5021, 0x5022, 0x5023, 0x5121, 0x5221, 0x5321
	};
	int valid = 0;
	for (uint16_t code : kSamples)
	{
		const int w = Kanji2WordOffset(code);
		if (w >= 0)
		{
			const int pop = PopcountRange(buf + w * 2, 32);
			if (pop >= 12 && pop <= 220)
				++valid;
		}
	}
	return valid >= 4;
}

bool FileExistsCI(const std::string& dir, const char* name)
{
	if (dir.empty() || !name) return false;
	DIR* d = opendir(dir.c_str());
	if (!d) return false;
	struct dirent* ent;
	bool found = false;
	while ((ent = readdir(d)) != nullptr)
	{
		if (strcasecmp(ent->d_name, name) == 0)
		{
			found = true;
			break;
		}
	}
	closedir(d);
	return found;
}

bool AnyFileExistsCI(const std::string& dir, std::initializer_list<const char*> names)
{
	for (const char* n : names)
	{
		if (FileExistsCI(dir, n))
			return true;
	}
	return false;
}

} // namespace

AndroidCore& AndroidCore::Instance()
{
	static AndroidCore inst;
	return inst;
}

AndroidCore::AndroidCore()
{
	std::memset(matrixState, 0xFF, sizeof(matrixState));
}

AndroidCore::~AndroidCore()
{
	Shutdown();
}

void AndroidCore::AudioCallbackBridge(const int16_t* stereo, int frames)
{
	Instance().soundDev.PushSamples(stereo, frames);
}

bool AndroidCore::Initialize(const std::string& baseDir)
{
	std::lock_guard<std::recursive_mutex> lock(vmMutex);
	if (initialized.load(std::memory_order_acquire))
		return true;

	appBaseDir = baseDir;
	romDir = baseDir + "/rom";
	stateDir = baseDir + "/state";
	diskDir = baseDir + "/disk";

	mkdir(appBaseDir.c_str(), 0755);
	mkdir(romDir.c_str(), 0755);
	mkdir(stateDir.c_str(), 0755);
	mkdir(diskDir.c_str(), 0755);

	osd_set_dir_cwd(appBaseDir.c_str());
	osd_set_dir_rom(romDir.c_str());
	osd_set_dir_disk(diskDir.c_str());
	osd_set_dir_state(stateDir.c_str());
	osd_set_dir_tape(diskDir.c_str());
	osd_set_dir_snap(stateDir.c_str());

	// Default QUASI88 config tuned for clean headless Android
	screen_size = SCREEN_SIZE_FULL;
	use_fullscreen = FALSE;
	show_toolbar = FALSE;
	show_statusbar = FALSE;
	frameskip_rate = 1;
	use_auto_skip = FALSE;
	no_wait = FALSE;
	cpu_timing = 2; // Interleaved main/sub CPU for best PC-88 game compatibility

	q88_ymfm_set_output_callback(AudioCallbackBridge);
	soundDev.Init(48000);

	UpdateRomStatusMask();
	initialized.store(true, std::memory_order_release);

	// Automatically boot only when user has supplied N88.ROM via SAF
	if ((GetRomStatusMask() & ROM_N88) != 0)
	{
		StartCoreLocked();
	}

	StartThread();
	return true;
}

void AndroidCore::Shutdown()
{
	StopThread();
	{
		std::lock_guard<std::recursive_mutex> lock(vmMutex);
		StopCoreLocked();
	}
	soundDev.Cleanup();
	initialized.store(false, std::memory_order_release);
}

void AndroidCore::StartCoreLocked()
{
	if (coreStarted.load(std::memory_order_acquire))
		return;
	if ((GetRomStatusMask() & ROM_N88) == 0)
		return;

	boot_basic = cfgBasicMode;
	boot_clock_4mhz = (cfgClockMode == CLOCK_4MHZ) ? TRUE : FALSE;
	boot_from_rom = fddPath[0].empty() ? TRUE : FALSE;
	cpu_clock_mhz = (cfgClockMode == CLOCK_4MHZ) ? 3.9936 : 7.9872;
	memory_wait = (cfgClockMode == CLOCK_8MHZ_H) ? FALSE : TRUE;
	sound_board = cfgSoundBoard;
	monitor_15k = cfgMonitor15kHz ? 0x02 : 0x00;
	mouse_mode = mouseActive.load(std::memory_order_acquire) ? MOUSE_MOUSE : MOUSE_JOYSTICK;

	show_toolbar = FALSE;
	show_statusbar = FALSE;
	q88_ymfm_load_adpcm_rom(romDir.c_str());

	quasi88_start();
	if (!quasi88_is_started())
	{
		__android_log_print(ANDROID_LOG_ERROR, "Quasi88Core",
			"quasi88_start() failed; aborting StartCoreLocked");
		return;
	}
	pc88main_cpu_update();
	emu_init();

	CaptureRealFontsLocked();
	ApplyFontOverlayLocked();
	set_screen_dirty_palette();
	set_screen_dirty_all();

	// Re-mount any previously selected FDD / cassette tape images
	bool fdd0MountedOk = false;
	for (int d = 0; d < 2; ++d)
	{
		if (!fddPath[d].empty())
		{
			const int rc = disk_insert(d, fddPath[d].c_str(), 0, FALSE);
			__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
				"Re-mount FDD%d path=%s rc=%d images=%d",
				d + 1, fddPath[d].c_str(), rc, (rc == 0) ? disk_image_num(d) : 0);
			if (d == 0 && rc == 0)
				fdd0MountedOk = true;
			if (rc == 0)
			{
				CopyBounded(file_disk[d], QUASI88_MAX_FILENAME, fddPath[d]);
				image_disk[d] = 0;
				readonly_disk[d] = FALSE;
			}
			else
			{
				file_disk[d][0] = '\0';
				image_disk[d] = 0;
				readonly_disk[d] = FALSE;
			}
		}
	}
	if (fdd0MountedOk)
	{
		boot_from_rom = FALSE;
		pc88main_init(INIT_RESET);
		pc88sub_init(INIT_RESET);
		pc88main_cpu_update();
		emu_reset();
		ApplyFontOverlayLocked();
		set_screen_dirty_palette();
		set_screen_dirty_all();
	}
	if (!tapePath.empty())
	{
		const bool tapeOk = (sio_open_tapeload(tapePath.c_str()) != FALSE);
		tapeMounted.store(tapeOk, std::memory_order_release);
		if (tapeOk)
			CopyBounded(file_tape[CLOAD], QUASI88_MAX_FILENAME, tapePath);
		else
			file_tape[CLOAD][0] = '\0';
	}

	soundDev.ClearBuffer();
	soundDev.StartStream();
	coreStarted.store(true, std::memory_order_release);
	const int rv = main_rom ? static_cast<int>(ROM_VERSION) : 0;
	__android_log_print(ANDROID_LOG_WARN, "Quasi88AudioDiag",
		"Core started: romVer=0x%02X('%c') sound_board=%d sound_port=0x%02X basic=%d clkMode=%d memWait=%d",
		rv, (rv >= 32 && rv < 127) ? rv : '?', sound_board, sound_port,
		cfgBasicMode, cfgClockMode, memory_wait ? 1 : 0);
	__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
		"QUASI88 core started: basic=%d clkMode=%d memWait=%d sound=%d mon15k=%d",
		cfgBasicMode, cfgClockMode, memory_wait ? 1 : 0, cfgSoundBoard, cfgMonitor15kHz ? 1 : 0);
}

void AndroidCore::StopCoreLocked()
{
	if (!coreStarted.load(std::memory_order_acquire))
		return;
	coreStarted.store(false, std::memory_order_release);
	soundDev.ClearBuffer();
	quasi88_stop();
}

void AndroidCore::StartThread()
{
	if (threadRunning.load(std::memory_order_acquire))
		return;
	shouldTerminate.store(false, std::memory_order_release);
	threadRunning.store(true, std::memory_order_release);
	emuThread = std::thread(&AndroidCore::EmulationThreadMain, this);
}

void AndroidCore::StopThread()
{
	shouldTerminate.store(true, std::memory_order_release);
	if (emuThread.joinable())
		emuThread.join();
	threadRunning.store(false, std::memory_order_release);
}

void AndroidCore::SetPaused(bool p)
{
	paused.store(p, std::memory_order_release);
	soundDev.Mute(p);
	if (p)
		soundDev.StopStream();
	else
		soundDev.StartStream();
}

void AndroidCore::SetSpeedMode(int mode)
{
	if (mode < SPEED_NORMAL || mode > SPEED_SKIP_MAX)
		mode = SPEED_NORMAL;
	speedMode.store(mode, std::memory_order_release);
	if (mode == SPEED_SKIP_MAX)
		q88_ymfm_set_sink_enabled(0);
	else
		q88_ymfm_set_sink_enabled(1);
}

void AndroidCore::SetAudioDspConfig(bool warmLpf, bool mono)
{
	soundDev.SetDspConfig(warmLpf, mono);
}

void AndroidCore::EnsureAudioRunning()
{
	if (initialized.load(std::memory_order_acquire) && !paused.load(std::memory_order_acquire))
		soundDev.EnsureActive();
}

void AndroidCore::ReopenAudioStream()
{
	if (initialized.load(std::memory_order_acquire) && !paused.load(std::memory_order_acquire))
	{
		soundDev.ClearBuffer();
		soundDev.ReopenStream();
	}
}

void AndroidCore::ApplyHardwareConfig(int basicMode, int clockMode, int soundBoard, bool monitor15kHz)
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	cfgBasicMode = basicMode;
	cfgClockMode = (clockMode >= CLOCK_4MHZ && clockMode <= CLOCK_8MHZ_H) ? clockMode : CLOCK_8MHZ_S;
	cfgSoundBoard = soundBoard;
	cfgMonitor15kHz = monitor15kHz;
	vmClockEpoch.fetch_add(1, std::memory_order_acq_rel);

	if (coreStarted.load(std::memory_order_acquire))
	{
		StopCoreLocked();
	}
	if ((GetRomStatusMask() & ROM_N88) != 0)
	{
		StartCoreLocked();
	}
}

void AndroidCore::SetMouseActive(bool active)
{
	mouseActive.store(active, std::memory_order_release);
	if (coreStarted.load(std::memory_order_acquire))
	{
		UiVmLock lock(vmMutex, vmMutexWaiters);
		mouse_mode = active ? MOUSE_MOUSE : MOUSE_JOYSTICK;
	}
}

void AndroidCore::SetSoundBoardLive(int newSoundBoard)
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	cfgSoundBoard = (newSoundBoard == SOUND_I) ? SOUND_I : SOUND_II;
	if (!coreStarted.load(std::memory_order_acquire))
		return;
	if (sound_board == cfgSoundBoard)
		return;

	q88_ymfm_sync_before_clock_change();
	soundDev.ClearBuffer();
	sound_board = cfgSoundBoard;
	if (sound_board == SOUND_II && sound2_adpcm == nullptr)
	{
		sound2_adpcm = static_cast<byte*>(std::malloc(0x40000));
		if (sound2_adpcm != nullptr)
			std::memset(sound2_adpcm, 0xFF, 0x40000);
	}
	pc88main_update_sound_port();
	xmame_sound_reset();
	sound_output_after_stateload();
	__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
		"Sound board switched live (no reboot): %s sound_port=0x%02X",
		(sound_board == SOUND_II) ? "OPNA (SB II)" : "OPN (SB I)", sound_port);
}

void AndroidCore::Reset()
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	if (!coreStarted.load(std::memory_order_acquire))
	{
		if ((GetRomStatusMask() & ROM_N88) != 0)
			StartCoreLocked();
		return;
	}
	q88_ymfm_sync_before_clock_change();
	soundDev.ClearBuffer();

	pc88main_term();
	pc88sub_term();

	// Cold-clear RAM/VRAM/Sub-CPU RAM/ADPCM RAM so a previous game's resident code or state cannot leak
	if (sub_romram)
		std::memset(&sub_romram[0x4000], 0xFF, 0x4000);
	if (main_vram)
		std::memset(main_vram, 0x00, 0x4000 * 4);
	if (ext_ram && use_extram > 0)
		std::memset(&ext_ram[0][0], 0xFF, static_cast<size_t>(0x8000) * 4u * static_cast<size_t>(use_extram));
	if (sound2_adpcm)
		std::memset(sound2_adpcm, 0xFF, 0x40000);

	boot_basic = cfgBasicMode;
	boot_clock_4mhz = (cfgClockMode == CLOCK_4MHZ) ? TRUE : FALSE;
	boot_from_rom = BOOT_AUTO;
	cpu_clock_mhz = (cfgClockMode == CLOCK_4MHZ) ? 3.9936 : 7.9872;
	memory_wait = (cfgClockMode == CLOCK_8MHZ_H) ? FALSE : TRUE;
	sound_board = cfgSoundBoard;
	monitor_15k = cfgMonitor15kHz ? 0x02 : 0x00;
	mouse_mode = mouseActive.load(std::memory_order_acquire) ? MOUSE_MOUSE : MOUSE_JOYSTICK;

	q88_sound_timer_scale = 1;
	q88_ymfm_set_audio_scale(1);
	q88_ymfm_set_sink_enabled(1);
	soundDev.SetFastForwardDrc(false);
	vmClockEpoch.fetch_add(1, std::memory_order_acq_rel);

	xmame_sound_reset();
	pc88main_init(INIT_POWERON);
	pc88sub_init(INIT_POWERON);
	pc88main_cpu_update();

	const int empty0 = drive_check_empty(0);
	const int empty1 = drive_check_empty(1);
	drive_reset();
	if (empty0)
		drive_set_empty(0);
	if (empty1)
		drive_set_empty(1);

	emu_reset();
	q88_ymfm_sync_before_clock_change();
	if (!tapePath.empty())
	{
		const bool tapeOk = (sio_open_tapeload(tapePath.c_str()) != FALSE);
		tapeMounted.store(tapeOk, std::memory_order_release);
		if (tapeOk)
			CopyBounded(file_tape[CLOAD], QUASI88_MAX_FILENAME, tapePath);
		else
			file_tape[CLOAD][0] = '\0';
	}
	ApplyFontOverlayLocked();
	set_screen_dirty_palette();
	set_screen_dirty_all();
	screen_update_immidiate();
	soundDev.EnsureActive();
	const int rv = main_rom ? static_cast<int>(ROM_VERSION) : 0;
	__android_log_print(ANDROID_LOG_WARN, "Quasi88AudioDiag",
		"Reset: romVer=0x%02X('%c') sound_board=%d sound_port=0x%02X",
		rv, (rv >= 32 && rv < 127) ? rv : '?', sound_board, sound_port);
}

void AndroidCore::RescanRoms()
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	UpdateRomStatusMask();
	q88_ymfm_load_adpcm_rom(romDir.c_str());
	if ((GetRomStatusMask() & ROM_N88) != 0)
	{
		if (coreStarted.load(std::memory_order_acquire))
			StopCoreLocked();
		StartCoreLocked();
	}
}

void AndroidCore::UpdateRomStatusMask()
{
	uint32_t mask = 0;
	if (AnyFileExistsCI(romDir, { "N88.ROM" }))
		mask |= ROM_N88;
	if (AnyFileExistsCI(romDir, { "N88EXT0.ROM", "N88_0.ROM" }))
		mask |= ROM_EXT;
	if (AnyFileExistsCI(romDir, { "N88N.ROM", "N80.ROM" }))
		mask |= ROM_N88N;
	if (AnyFileExistsCI(romDir, { "N88SUB.ROM", "DISK.ROM" }))
		mask |= ROM_DISK;
	if (AnyFileExistsCI(romDir, { "FONT.ROM" }))
		mask |= ROM_FONT;
	if (AnyFileExistsCI(romDir, { "N88KNJ1.ROM", "KANJI1.ROM" }))
		mask |= ROM_KANJI1;
	if (AnyFileExistsCI(romDir, { "N88KNJ2.ROM", "KANJI2.ROM" }))
		mask |= ROM_KANJI2;
	if (AnyFileExistsCI(romDir, { "ym2608_adpcm_rom.bin", "2608_adpcm.bin", "rhythm.rom",
	                              "2608_bd.wav", "2608_sd.wav", "2608_top.wav",
	                              "2608_hh.wav", "2608_tom.wav", "2608_rim.wav" }))
		mask |= ROM_RHYTHM;
	q88_ymfm_load_adpcm_rom(romDir.c_str());
	rhythmStatusMask.store(q88_ymfm_get_rhythm_status(), std::memory_order_release);
	romStatusMask.store(mask, std::memory_order_release);
}

void AndroidCore::CaptureRealFontsLocked()
{
	const uint32_t mask = romStatusMask.load(std::memory_order_acquire);
	hasRealFontRom = ((mask & ROM_FONT) != 0) && ((font_loaded & 1) != 0) && IsValidAnkFontBuffer(font_mem);
	hasRealKanji1 = ((mask & ROM_KANJI1) != 0) && (has_kanji_rom != FALSE) &&
	                kanji_rom && IsValidKanji1Buffer(&kanji_rom[0][0][0]);
	hasRealKanji2 = ((mask & ROM_KANJI2) != 0) &&
	                kanji_rom && IsValidKanji2Buffer(&kanji_rom[1][0][0]);

	hasRealAnkFont = false;
	realFontBackup.clear();
	if (hasRealFontRom)
	{
		hasRealAnkFont = true;
		realFontBackup.assign(font_mem, font_mem + 256 * 8);
	}
	else if (hasRealKanji1)
	{
		const uint8_t* candidates[] = {
			font_mem,
			&kanji_rom[0][0x400][0],
			&kanji_rom[0][0][0]
		};
		for (const uint8_t* cand : candidates)
		{
			if (IsValidAnkFontBuffer(cand))
			{
				hasRealAnkFont = true;
				realFontBackup.assign(cand, cand + 256 * 8);
				break;
			}
		}
	}

	if (kanji_rom && hasRealKanji1)
	{
		const uint8_t* k1 = &kanji_rom[0][0][0];
		realKanji1Backup.assign(k1, k1 + 65536 * 2);
	}
	else
	{
		realKanji1Backup.clear();
	}
	if (kanji_rom && hasRealKanji2)
	{
		const uint8_t* k2 = &kanji_rom[1][0][0];
		realKanji2Backup.assign(k2, k2 + 65536 * 2);
	}
	else
	{
		realKanji2Backup.clear();
	}

	__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
		"CaptureRealFonts: hasRealFontRom=%d hasRealAnk=%d hasRealK1=%d hasRealK2=%d "
		"font_loaded=0x%X has_kanji_rom=%d sp=0x%02X A=0x%02X",
		hasRealFontRom ? 1 : 0, hasRealAnkFont ? 1 : 0,
		hasRealKanji1 ? 1 : 0, hasRealKanji2 ? 1 : 0,
		font_loaded, has_kanji_rom ? 1 : 0,
		font_mem ? font_mem[0x20 * 8] : 0,
		font_mem ? font_mem[0x41 * 8] : 0);
}

void AndroidCore::SetUdFontData(
	const uint8_t* ank, size_t ankSize,
	const uint8_t* kanji1, size_t kanji1Size,
	const uint8_t* kanji2, size_t kanji2Size,
	const uint8_t* ankMask, size_t ankMaskSize,
	const uint8_t* kanji1Mask, size_t kanji1MaskSize,
	const uint8_t* kanji2Mask, size_t kanji2MaskSize)
{
	if (!ank || ankSize != 2048 || !kanji1 || kanji1Size != 131072 || !kanji2 || kanji2Size != 131072)
		return;
	if (!ankMask || ankMaskSize != 32 || !kanji1Mask || kanji1MaskSize != 512 || !kanji2Mask || kanji2MaskSize != 512)
		return;

	UiVmLock lock(vmMutex, vmMutexWaiters);
	udAnk.assign(ank, ank + ankSize);
	udKanji1.assign(kanji1, kanji1 + kanji1Size);
	udKanji2.assign(kanji2, kanji2 + kanji2Size);
	udAnkMask.assign(ankMask, ankMask + ankMaskSize);
	udKanji1Mask.assign(kanji1Mask, kanji1Mask + kanji1MaskSize);
	udKanji2Mask.assign(kanji2Mask, kanji2Mask + kanji2MaskSize);
	hasUdFont = true;

	if (coreStarted.load(std::memory_order_acquire))
	{
		ApplyFontOverlayLocked();
		set_screen_dirty_all();
	}
}

void AndroidCore::SetFontSource(int source)
{
	const int clamped = (source == FONT_SOURCE_BIOS) ? FONT_SOURCE_BIOS : FONT_SOURCE_BIZUD;
	fontSource.store(clamped, std::memory_order_release);
	UiVmLock lock(vmMutex, vmMutexWaiters);
	if (coreStarted.load(std::memory_order_acquire))
	{
		ApplyFontOverlayLocked();
		set_screen_dirty_all();
		screen_update_immidiate();
	}
}

void AndroidCore::ApplyFontOverlayLocked()
{
	if (!font_mem || !kanji_rom)
		return;

	const bool useUd = (fontSource.load(std::memory_order_acquire) == FONT_SOURCE_BIZUD) ||
	                   (!hasRealAnkFont && !hasRealKanji1);

	// 1. Restore base real ROMs if present
	if (hasRealAnkFont && realFontBackup.size() == 2048)
		std::memcpy(font_mem, realFontBackup.data(), 2048);
	else
		std::memset(font_mem, 0, 2048);

	if (hasRealKanji1 && realKanji1Backup.size() == 131072)
		std::memcpy(&kanji_rom[0][0][0], realKanji1Backup.data(), 131072);
	else
		std::memset(&kanji_rom[0][0][0], 0, 131072);

	if (hasRealKanji2 && realKanji2Backup.size() == 131072)
		std::memcpy(&kanji_rom[1][0][0], realKanji2Backup.data(), 131072);
	else
		std::memset(&kanji_rom[1][0][0], 0, 131072);

	if (hasUdFont)
	{
		// ANK 8x8 overlay
		if (useUd || !hasRealAnkFont)
		{
			for (size_t ch = 0; ch < 256; ++ch)
			{
				const bool masked = (udAnkMask[ch >> 3] & (1u << (ch & 7))) != 0;
				if (masked)
					std::memcpy(font_mem + ch * 8, udAnk.data() + ch * 8, 8);
			}
		}

		// KANJI1 overlay (also fallback Ku 8 box-drawing when real KANJI1 is absent)
		if (useUd || !hasRealKanji1)
		{
			uint8_t* dstK1 = &kanji_rom[0][0][0];
			for (size_t slot = 0; slot < 4096; ++slot)
			{
				const bool masked = (udKanji1Mask[slot >> 3] & (1u << (slot & 7))) != 0;
				if (masked || !hasRealKanji1)
					std::memcpy(dstK1 + slot * 32, udKanji1.data() + slot * 32, 32);
			}
			has_kanji_rom = TRUE;
		}
		else
		{
			has_kanji_rom = hasRealKanji1 ? TRUE : FALSE;
		}

		// KANJI2 overlay
		if (useUd || !hasRealKanji2)
		{
			uint8_t* dstK2 = &kanji_rom[1][0][0];
			for (size_t slot = 0; slot < 4096; ++slot)
			{
				const bool masked = (udKanji2Mask[slot >> 3] & (1u << (slot & 7))) != 0;
				if (masked || !hasRealKanji2)
					std::memcpy(dstK2 + slot * 32, udKanji2.data() + slot * 32, 32);
			}
		}
	}
	else
	{
		has_kanji_rom = hasRealKanji1 ? TRUE : FALSE;
	}

	if (font_mem2 && (font_loaded & 2) == 0)
	{
		std::memcpy(font_mem2, font_mem, 2048);
	}
	if (!use_pcg)
	{
		memory_reset_font();
	}
	__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
		"Font overlay applied: useUd=%d hasRealFont=%d hasRealK1=%d hasKanji=%d",
		useUd ? 1 : 0, hasRealFontRom ? 1 : 0, hasRealKanji1 ? 1 : 0, has_kanji_rom ? 1 : 0);
}

void AndroidCore::ApplyLiveClockAndAudioScaleLocked(bool use4Mhz, int scale)
{
	const double newMhz = use4Mhz ? 3.9936 : 7.9872;
	if (std::fabs(cpu_clock_mhz - newMhz) > 0.01)
	{
		cpu_clock_mhz = newMhz;
		interval_work_init_all();
	}
	q88_ymfm_sync_before_clock_change();
	q88_intr_update_sound_timers_for_scale(scale);
	q88_ymfm_set_audio_scale(scale);
}

void AndroidCore::EmulationThreadMain()
{
	setpriority(PRIO_PROCESS, 0, -4);

	int appliedMode = SPEED_NORMAL;
	uint32_t appliedEpoch = vmClockEpoch.load(std::memory_order_acquire);
	bool ffAdaptive4Mhz = (cfgClockMode == CLOCK_4MHZ);
	int64_t avgFfExecUs = 10000;
	int ffAdaptCounter = 0;
	int ffFastStreak = 0;
	int ffDrawCounter = 0;

	uint64_t speedWindowStartUs = NowUs();
	uint32_t speedWindowFrames = 0;
	uint64_t lastAudioDiagUs = NowUs();
	int audioDiagIntervals = 0;
	bool prevAudioActive = false;
	int silentStreak = 0;

	auto getFramePeriodUs = []() -> int64_t {
		const double fps = (vsync_freq_hz > 10.0) ? vsync_freq_hz : 55.4;
		return static_cast<int64_t>(std::llround(1000000.0 / fps));
	};

	uint64_t nextFrameDeadline = NowUs() + getFramePeriodUs();

	auto recordEmulatedFrames = [&](uint32_t count) {
		speedWindowFrames += count;
		const uint64_t now = NowUs();
		const uint64_t elapsedUs = now - speedWindowStartUs;
		if (elapsedUs >= 400000ULL)
		{
			const int64_t fp = getFramePeriodUs();
			const uint64_t x100 = (static_cast<uint64_t>(speedWindowFrames) * static_cast<uint64_t>(fp) * 100ULL) / elapsedUs;
			actualSpeedX100.store(static_cast<int>(x100), std::memory_order_release);
			speedWindowStartUs = now;
			speedWindowFrames = 0;
		}
	};

	while (!shouldTerminate.load(std::memory_order_acquire))
	{
		if (!coreStarted.load(std::memory_order_acquire) || paused.load(std::memory_order_acquire))
		{
			std::this_thread::sleep_for(std::chrono::milliseconds(16));
			nextFrameDeadline = NowUs() + getFramePeriodUs();
			speedWindowStartUs = NowUs();
			speedWindowFrames = 0;
			continue;
		}

		if (vmMutexWaiters.load(std::memory_order_acquire) > 0)
		{
			std::this_thread::sleep_for(std::chrono::milliseconds(1));
		}

		const int mode = speedMode.load(std::memory_order_acquire);
		const uint32_t epoch = vmClockEpoch.load(std::memory_order_acquire);
		if (mode != appliedMode || epoch != appliedEpoch)
		{
			soundDev.SetFastForwardDrc(mode == SPEED_FF_2X_BGM);
			{
				std::lock_guard<std::recursive_mutex> lock(vmMutex);
				if (appliedMode == SPEED_SKIP_MAX && mode != SPEED_SKIP_MAX)
				{
					soundDev.ClearBuffer();
				}
				if (mode == SPEED_NORMAL)
				{
					q88_ymfm_set_sink_enabled(1);
					ApplyLiveClockAndAudioScaleLocked(cfgClockMode == CLOCK_4MHZ, 1);
				}
				else if (mode == SPEED_FF_2X_BGM)
				{
					q88_ymfm_set_sink_enabled(1);
					ffAdaptive4Mhz = (cfgClockMode == CLOCK_4MHZ);
					avgFfExecUs = 10000;
					ffAdaptCounter = 0;
					ffFastStreak = 0;
					ffDrawCounter = 0;
					ApplyLiveClockAndAudioScaleLocked(ffAdaptive4Mhz, 2);
				}
				else if (mode == SPEED_SKIP_MAX)
				{
					q88_ymfm_set_sink_enabled(0);
					soundDev.ClearBuffer();
					ApplyLiveClockAndAudioScaleLocked(true, 1);
				}
			}
			appliedMode = mode;
			appliedEpoch = epoch;
			nextFrameDeadline = NowUs() + getFramePeriodUs();
			speedWindowStartUs = NowUs();
			speedWindowFrames = 0;
		}

		if (mode == SPEED_SKIP_MAX)
		{
			uint32_t executed = 0;
			for (int i = 0; i < 4; ++i)
			{
				if (shouldTerminate.load(std::memory_order_acquire) ||
				    paused.load(std::memory_order_acquire) ||
				    speedMode.load(std::memory_order_acquire) != SPEED_SKIP_MAX ||
				    vmMutexWaiters.load(std::memory_order_acquire) > 0)
					break;
				std::lock_guard<std::recursive_mutex> lock(vmMutex);
				FlushInputsLocked();
				quasi88_android_step_frame(i == 3 ? 1 : 0);
				++executed;
			}
			if (executed > 0)
				recordEmulatedFrames(executed);
			std::this_thread::sleep_for(std::chrono::milliseconds(1));
			nextFrameDeadline = NowUs() + getFramePeriodUs();
			continue;
		}

		if (mode == SPEED_FF_2X_BGM)
		{
			// Execute EVERY frame; skip video blit on odd iterations to keep 2.0x locked
			const bool drawThisIter = ((ffDrawCounter++ & 1) == 0);
			const uint64_t t0 = NowUs();
			{
				std::lock_guard<std::recursive_mutex> lock(vmMutex);
				FlushInputsLocked();
				quasi88_android_step_frame(0);
				FlushInputsLocked();
				quasi88_android_step_frame(drawThisIter ? 1 : 0);
			}
			const uint64_t execUs = NowUs() - t0;
			recordEmulatedFrames(2);

			// Adaptive clock hysteresis (matching NP2 KAI | Re v1.1.0)
			avgFfExecUs = (avgFfExecUs * 7 + static_cast<int64_t>(execUs)) / 8;
			if (++ffAdaptCounter >= 5)
			{
				ffAdaptCounter = 0;
				bool next4Mhz = ffAdaptive4Mhz;
				if (avgFfExecUs > 13500 && !ffAdaptive4Mhz)
				{
					next4Mhz = true;
					ffFastStreak = 0;
				}
				else if (avgFfExecUs < 6500 && ffAdaptive4Mhz && cfgClockMode != CLOCK_4MHZ)
				{
					if (++ffFastStreak >= 30)
					{
						next4Mhz = false;
						ffFastStreak = 0;
					}
				}
				else
				{
					ffFastStreak = 0;
				}
				if (next4Mhz != ffAdaptive4Mhz)
				{
					std::lock_guard<std::recursive_mutex> lock(vmMutex);
					ffAdaptive4Mhz = next4Mhz;
					ApplyLiveClockAndAudioScaleLocked(ffAdaptive4Mhz, 2);
				}
			}
		}
		else
		{
			std::lock_guard<std::recursive_mutex> lock(vmMutex);
			FlushInputsLocked();
			quasi88_android_step_frame(1);
			recordEmulatedFrames(1);
		}

		// Audio-driven + deadline catch-up pacing anchored to 48kHz target queue
		const int64_t framePeriodUs = getFramePeriodUs();
		const int buffered = soundDev.GetBufferedFrames();
		const int tgt = soundDev.GetTargetFrames();
		if (mode == SPEED_FF_2X_BGM)
		{
			int64_t adjustUs = 0;
			if (buffered > tgt + 1200)
				adjustUs = +600;
			else if (buffered < tgt - 800)
				adjustUs = -600;

			const uint64_t now = NowUs();
			const int64_t sleepUs = static_cast<int64_t>(nextFrameDeadline) - static_cast<int64_t>(now) + adjustUs;
			if (sleepUs > 200 && sleepUs < 50000)
			{
				std::this_thread::sleep_for(std::chrono::microseconds(sleepUs));
			}
			else if (sleepUs < -40000)
			{
				nextFrameDeadline = NowUs();
			}
			nextFrameDeadline += framePeriodUs;
		}
		else if (buffered < tgt - 800)
		{
			nextFrameDeadline = NowUs() + framePeriodUs;
		}
		else
		{
			int64_t adjustUs = 0;
			if (buffered > tgt + 1600)
				adjustUs = +2000;
			else if (buffered < tgt - 256)
				adjustUs = -1500;

			const uint64_t now = NowUs();
			const int64_t sleepUs = static_cast<int64_t>(nextFrameDeadline) - static_cast<int64_t>(now) + adjustUs;
			if (sleepUs > 500 && sleepUs < 50000)
			{
				std::this_thread::sleep_for(std::chrono::microseconds(sleepUs));
			}
			else if (sleepUs < -40000)
			{
				nextFrameDeadline = NowUs();
			}
			nextFrameDeadline += framePeriodUs;
		}

		const uint64_t diagNowUs = NowUs();
		if (diagNowUs - lastAudioDiagUs >= 1500000ULL)
		{
			lastAudioDiagUs = diagNowUs;
			AndroidSound::DiagStats ds;
			soundDev.ConsumeDiagStats(ds);
			Q88YmfmDiag yd = {};
			q88_ymfm_consume_diag(&yd);

			const bool isPausedNow = paused.load(std::memory_order_acquire);
			const bool stalled = (!ds.muted &&
			                      !isPausedNow &&
			                      ds.cbCount == 0u &&
			                      (ds.pushedFrames > 0u || ds.overrunCount > 0u || ds.bufferedFrames >= 2048));
			if (stalled)
			{
				__android_log_print(ANDROID_LOG_ERROR, "Quasi88AudioDiag",
					"AAudio callback stalled (cb=0 rd=%lld buf=%d ovr=%u); reopening stream",
					static_cast<long long>(ds.framesReadDelta),
					ds.bufferedFrames, ds.overrunCount);
				soundDev.ReopenWithFallback();
			}

			const bool nowActive = (ds.outPeak > 0);
			if (nowActive)
				silentStreak = 0;
			else
				++silentStreak;
			const bool transitionLog = (nowActive && !prevAudioActive) ||
			                           (!nowActive && prevAudioActive && silentStreak == 2);
			if (nowActive)
				prevAudioActive = true;
			else if (silentStreak >= 2)
				prevAudioActive = false;

			if (audioDiagIntervals < 6 || ds.cbCount == 0u || ds.underrunCount > 0u || stalled || transitionLog)
			{
				++audioDiagIntervals;
				const int rv = main_rom ? static_cast<int>(ROM_VERSION) : 0;
				__android_log_print(ANDROID_LOG_WARN, "Quasi88AudioDiag",
					"romVer=0x%02X port=0x%02X chip=%d regLo=%u regHi=%u keyOn=%u beep=%u "
					"ymPeak=%d inPeak=%d outPeak=%d pushed=%u cb=%u rd=%lld buf=%d/%d und=%u ovr=%u "
					"muted=%d paused=%d aaState=%d rate=%d perf=%d spd=%d%%",
					rv, sound_port, yd.chipType,
					yd.regWrLo, yd.regWrHi, yd.keyOnCnt, yd.beepWrCnt,
					yd.peakSample, ds.inPeak, ds.outPeak,
					ds.pushedFrames, ds.cbCount, static_cast<long long>(ds.framesReadDelta),
					ds.bufferedFrames, ds.targetFrames,
					ds.underrunCount, ds.overrunCount,
					ds.muted ? 1 : 0, isPausedNow ? 1 : 0,
					ds.streamState, ds.actualSampleRate, ds.perfMode,
					actualSpeedX100.load(std::memory_order_relaxed));
			}
		}
	}
}

bool AndroidCore::MountFdd(int drv, const char* path, int imageIndex, bool readOnly)
{
	if (drv < 0 || drv > 1 || !path || !path[0])
		return false;
	UiVmLock lock(vmMutex, vmMutexWaiters);
	fddPath[drv] = path;
	if (coreStarted.load(std::memory_order_acquire))
	{
		disk_eject(drv);
		const int rc = disk_insert(drv, path, imageIndex, readOnly ? TRUE : FALSE);
		__android_log_print(
			(rc == 0) ? ANDROID_LOG_INFO : ANDROID_LOG_ERROR,
			"Quasi88Core",
			"MountFdd drv=%d path=%s img=%d ro=%d -> rc=%d images=%d",
			drv + 1, path, imageIndex, readOnly ? 1 : 0, rc, (rc == 0) ? disk_image_num(drv) : 0);
		if (rc == 0)
		{
			CopyBounded(file_disk[drv], QUASI88_MAX_FILENAME, fddPath[drv]);
			image_disk[drv] = imageIndex;
			readonly_disk[drv] = readOnly ? TRUE : FALSE;
			if (drv == 0)
			{
				boot_from_rom = FALSE;
				fdd1Mounted.store(true, std::memory_order_release);
			}
			else
			{
				fdd2Mounted.store(true, std::memory_order_release);
			}
			return true;
		}
		fddPath[drv].clear();
		file_disk[drv][0] = '\0';
		image_disk[drv] = 0;
		readonly_disk[drv] = FALSE;
		if (drv == 0) fdd1Mounted.store(false, std::memory_order_release);
		else fdd2Mounted.store(false, std::memory_order_release);
		return false;
	}
	CopyBounded(file_disk[drv], QUASI88_MAX_FILENAME, fddPath[drv]);
	image_disk[drv] = imageIndex;
	readonly_disk[drv] = readOnly ? TRUE : FALSE;
	__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
		"MountFdd queued before core start drv=%d path=%s", drv + 1, path);
	if (drv == 0) fdd1Mounted.store(true, std::memory_order_release);
	else fdd2Mounted.store(true, std::memory_order_release);
	return true;
}

void AndroidCore::UnmountFdd(int drv)
{
	if (drv < 0 || drv > 1) return;
	UiVmLock lock(vmMutex, vmMutexWaiters);
	fddPath[drv].clear();
	file_disk[drv][0] = '\0';
	image_disk[drv] = 0;
	readonly_disk[drv] = FALSE;
	if (coreStarted.load(std::memory_order_acquire))
		disk_eject(drv);
	if (drv == 0)
	{
		boot_from_rom = BOOT_AUTO;
		fdd1Mounted.store(false, std::memory_order_release);
	}
	else
	{
		fdd2Mounted.store(false, std::memory_order_release);
	}
}

int AndroidCore::GetDiskImageCount(int drv) const
{
	if (drv < 0 || drv > 1 || !coreStarted.load(std::memory_order_acquire))
		return 0;
	return disk_image_num(drv);
}

std::string AndroidCore::GetDiskImageName(int drv, int imageIndex) const
{
	if (drv < 0 || drv > 1 || !coreStarted.load(std::memory_order_acquire))
		return "";
	const int n = disk_image_num(drv);
	if (imageIndex < 0 || imageIndex >= n)
		return "";
	const char* name = ::drive[drv].image[imageIndex].name;
	return name ? std::string(name) : "";
}

int AndroidCore::GetCurrentDiskImage(int drv) const
{
	if (drv < 0 || drv > 1 || !coreStarted.load(std::memory_order_acquire))
		return -1;
	return disk_image_selected(drv);
}

bool AndroidCore::SelectDiskImage(int drv, int imageIndex)
{
	if (drv < 0 || drv > 1 || !coreStarted.load(std::memory_order_acquire))
		return false;
	UiVmLock lock(vmMutex, vmMutexWaiters);
	const int n = disk_image_num(drv);
	if (imageIndex < 0 || imageIndex >= n)
		return false;
	disk_change_image(drv, imageIndex);
	image_disk[drv] = imageIndex;
	return true;
}

std::string AndroidCore::GetMountedFddPath(int drv) const
{
	if (drv < 0 || drv > 1)
		return "";
	UiVmLock lock(vmMutex, vmMutexWaiters);
	return fddPath[drv];
}

bool AndroidCore::MountTape(const char* path)
{
	if (!path || !path[0])
		return false;
	UiVmLock lock(vmMutex, vmMutexWaiters);
	tapePath = path;
	if (coreStarted.load(std::memory_order_acquire))
	{
		const bool ok = (sio_open_tapeload(path) != FALSE);
		tapeMounted.store(ok, std::memory_order_release);
		if (ok)
			CopyBounded(file_tape[CLOAD], QUASI88_MAX_FILENAME, tapePath);
		else
		{
			tapePath.clear();
			file_tape[CLOAD][0] = '\0';
		}
		return ok;
	}
	CopyBounded(file_tape[CLOAD], QUASI88_MAX_FILENAME, tapePath);
	tapeMounted.store(true, std::memory_order_release);
	return true;
}

void AndroidCore::UnmountTape()
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	tapePath.clear();
	file_tape[CLOAD][0] = '\0';
	if (coreStarted.load(std::memory_order_acquire))
		sio_close_tapeload();
	tapeMounted.store(false, std::memory_order_release);
}

bool AndroidCore::RewindTape()
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	if (!coreStarted.load(std::memory_order_acquire) || tapePath.empty())
		return false;
	return sio_tape_rewind() != FALSE;
}

std::string AndroidCore::GetMountedTapePath() const
{
	UiVmLock lock(vmMutex, vmMutexWaiters);
	return tapePath;
}

bool AndroidCore::SaveState(const char* path)
{
	if (!path || !path[0] || !coreStarted.load(std::memory_order_acquire))
		return false;
	UiVmLock lock(vmMutex, vmMutexWaiters);
	for (int d = 0; d < 2; ++d)
	{
		CopyBounded(file_disk[d], QUASI88_MAX_FILENAME, fddPath[d]);
		image_disk[d] = fddPath[d].empty() ? 0 : disk_image_selected(d);
		if (image_disk[d] < 0) image_disk[d] = 0;
	}
	CopyBounded(file_tape[CLOAD], QUASI88_MAX_FILENAME, tapePath);
	// Always serialize canonical 1x sound timer periods so loading under any speed mode stays in sync.
	const int savedScale = (q88_sound_timer_scale > 0) ? q88_sound_timer_scale : 1;
	if (savedScale != 1)
		q88_intr_update_sound_timers_for_scale(1);
	filename_set_state(path);
	const int ok = statesave();
	if (savedScale != 1)
		q88_intr_update_sound_timers_for_scale(savedScale);
	return ok != FALSE;
}

bool AndroidCore::LoadState(const char* path)
{
	if (!path || !path[0] || !coreStarted.load(std::memory_order_acquire))
		return false;
	UiVmLock lock(vmMutex, vmMutexWaiters);
	q88_ymfm_sync_before_clock_change();
	soundDev.ClearBuffer();
	const int prevSoundBoard = sound_board;
	filename_set_state(path);
	const int ok = stateload();
	if (ok != FALSE)
	{
		// Restore mounted FDD1/FDD2 right after stateload() so disk_change_image()
		// seeks using the restored fdc.pcn[drv] cylinders.
		if (file_disk[0][0] != '\0' || file_disk[1][0] != '\0')
		{
			const bool sameFile = (file_disk[0][0] != '\0' && file_disk[1][0] != '\0' &&
			                       std::strcmp(file_disk[0], file_disk[1]) == 0);
			disk_eject(0);
			disk_eject(1);

			if (file_disk[0][0] != '\0')
			{
				const int img0 = std::max(0, image_disk[0]);
				const int rc0 = disk_insert(0, file_disk[0], img0, readonly_disk[0]);
				if (rc0 == 0)
				{
					fddPath[0] = file_disk[0];
					fdd1Mounted.store(true, std::memory_order_release);
					boot_from_rom = FALSE;
				}
				else
				{
					__android_log_print(ANDROID_LOG_WARN, "Quasi88Core",
						"LoadState: failed to restore FDD1 path=%s img=%d rc=%d",
						file_disk[0], img0, rc0);
					fddPath[0].clear();
					file_disk[0][0] = '\0';
					image_disk[0] = 0;
					fdd1Mounted.store(false, std::memory_order_release);
				}
			}
			else
			{
				fddPath[0].clear();
				fdd1Mounted.store(false, std::memory_order_release);
			}

			if (file_disk[1][0] != '\0')
			{
				const int img1 = std::max(0, image_disk[1]);
				int rc1 = 1;
				if (sameFile && !fddPath[0].empty())
					rc1 = disk_insert_A_to_B(0, 1, img1);
				else
					rc1 = disk_insert(1, file_disk[1], img1, readonly_disk[1]);
				if (rc1 == 0)
				{
					fddPath[1] = file_disk[1];
					fdd2Mounted.store(true, std::memory_order_release);
				}
				else
				{
					__android_log_print(ANDROID_LOG_WARN, "Quasi88Core",
						"LoadState: failed to restore FDD2 path=%s img=%d rc=%d",
						file_disk[1], img1, rc1);
					fddPath[1].clear();
					file_disk[1][0] = '\0';
					image_disk[1] = 0;
					fdd2Mounted.store(false, std::memory_order_release);
				}
			}
			else
			{
				fddPath[1].clear();
				fdd2Mounted.store(false, std::memory_order_release);
			}
		}

		// Restore cassette tape if recorded in the state file
		if (file_tape[CLOAD][0] != '\0' && tapePath != file_tape[CLOAD])
		{
			sio_close_tapeload();
			const bool tapeOk = (sio_open_tapeload(file_tape[CLOAD]) != FALSE);
			if (tapeOk)
			{
				tapePath = file_tape[CLOAD];
				tapeMounted.store(true, std::memory_order_release);
			}
			else
			{
				__android_log_print(ANDROID_LOG_WARN, "Quasi88Core",
					"LoadState: failed to restore tape path=%s", file_tape[CLOAD]);
				tapePath.clear();
				file_tape[CLOAD][0] = '\0';
				tapeMounted.store(false, std::memory_order_release);
			}
		}

		if (sound_board != prevSoundBoard)
		{
			cfgSoundBoard = sound_board;
			if (sound_board == SOUND_II && sound2_adpcm == nullptr)
			{
				sound2_adpcm = static_cast<byte*>(std::malloc(0x40000));
				if (sound2_adpcm != nullptr)
					std::memset(sound2_adpcm, 0xFF, 0x40000);
			}
			pc88main_update_sound_port();
			xmame_sound_reset();
		}

		pc88main_init(INIT_STATELOAD);
		pc88sub_init(INIT_STATELOAD);
		pc88main_cpu_update();

		// Re-synchronize sound timer scale and ymfm audio scale with current speed mode.
		const int curMode = speedMode.load(std::memory_order_acquire);
		const int desiredScale = (curMode == SPEED_FF_2X_BGM) ? 2 : 1;
		q88_sound_timer_scale = 1;
		q88_intr_update_sound_timers_for_scale(desiredScale);
		q88_ymfm_set_audio_scale(desiredScale);
		q88_ymfm_set_sink_enabled(curMode == SPEED_SKIP_MAX ? 0 : 1);
		soundDev.SetFastForwardDrc(curMode == SPEED_FF_2X_BGM);
		vmClockEpoch.fetch_add(1, std::memory_order_acq_rel);

		ApplyFontOverlayLocked();
		mouse_mode = mouseActive.load(std::memory_order_acquire) ? MOUSE_MOUSE : MOUSE_JOYSTICK;
		set_screen_dirty_palette();
		set_screen_dirty_all();
		screen_update_immidiate();
		__android_log_print(ANDROID_LOG_INFO, "Quasi88Core",
			"LoadState ok: fdd1=%s[%d] fdd2=%s[%d] tape=%s",
			fddPath[0].c_str(), fddPath[0].empty() ? -1 : disk_image_selected(0),
			fddPath[1].c_str(), fddPath[1].empty() ? -1 : disk_image_selected(1),
			tapePath.c_str());
		return true;
	}
	return false;
}

void AndroidCore::EnqueueKeyMatrix(int port, int bit, bool pressed)
{
	if (port < 0 || port > 14 || bit < 0 || bit > 7) return;
	std::lock_guard<std::mutex> lock(inputMutex);
	keyQueue.push_back({ port, bit, pressed, false });
}

bool AndroidCore::ToggleLockKey(int port, int bit)
{
	if (port < 0 || port > 14 || bit < 0 || bit > 7) return false;
	std::lock_guard<std::mutex> lock(inputMutex);
	keyQueue.push_back({ port, bit, true, true });
	if (port == 0x0A && bit == 7) return !capsLed.load(std::memory_order_acquire);
	if (port == 0x08 && bit == 5) return !kanaLed.load(std::memory_order_acquire);
	return false;
}

void AndroidCore::SetJoyState(uint8_t joyBits)
{
	joyState.store(joyBits, std::memory_order_release);
}

void AndroidCore::AddMouseDelta(int dx, int dy)
{
	std::lock_guard<std::mutex> lock(inputMutex);
	pendingMouseDx += dx;
	pendingMouseDy += dy;
}

void AndroidCore::SetMouseButtons(int buttonMask)
{
	std::lock_guard<std::mutex> lock(inputMutex);
	pendingMouseButtons = buttonMask;
}

void AndroidCore::FlushInputsLocked()
{
	std::vector<KeyEventItem> localKeys;
	int dx = 0, dy = 0, buttons = 0;
	{
		std::lock_guard<std::mutex> lock(inputMutex);
		localKeys.swap(keyQueue);
		dx = pendingMouseDx;
		dy = pendingMouseDy;
		pendingMouseDx = 0;
		pendingMouseDy = 0;
		buttons = pendingMouseButtons;
	}

	for (const auto& item : localKeys)
	{
		const uint8_t bitMask = static_cast<uint8_t>(1u << item.bit);
		if (item.isToggle)
		{
			matrixState[item.port] ^= bitMask;
			if (item.port == 0x0A && item.bit == 7)
				capsLed.store((matrixState[item.port] & bitMask) == 0, std::memory_order_release);
			if (item.port == 0x08 && item.bit == 5)
				kanaLed.store((matrixState[item.port] & bitMask) == 0, std::memory_order_release);
		}
		else if (item.pressed)
		{
			matrixState[item.port] &= static_cast<uint8_t>(~bitMask);
		}
		else
		{
			matrixState[item.port] |= bitMask;
		}
	}

	for (int p = 0; p < 15; ++p)
	{
		key_scan[p] = matrixState[p];
	}
	// Sync combined SHIFT (port 0x08 bit 6) from LSHIFT/RSHIFT (port 0x0E bits 2/3)
	if ((matrixState[0x0E] & 0x0Cu) != 0x0Cu)
		key_scan[0x08] &= static_cast<uint8_t>(~(1u << 6));
	else
		key_scan[0x08] |= static_cast<uint8_t>(1u << 6);
	// Sync combined RETURN (port 0x01 bit 7) from RET/NRET (port 0x0E bits 0/1)
	if ((matrixState[0x0E] & 0x03u) != 0x03u)
		key_scan[0x01] &= static_cast<uint8_t>(~(1u << 7));
	else
		key_scan[0x01] |= static_cast<uint8_t>(1u << 7);

	mouse_mode = mouseActive.load(std::memory_order_acquire) ? MOUSE_MOUSE : MOUSE_JOYSTICK;
	key_scan[0x0F] = joyState.load(std::memory_order_acquire);

	if (dx != 0 || dy != 0)
	{
		quasi88_mouse_move(dx, dy, FALSE);
	}
	if (buttons != lastMouseButtons)
	{
		if ((buttons & 1) != (lastMouseButtons & 1))
			quasi88_mouse(KEY88_MOUSE_L, (buttons & 1) ? TRUE : FALSE);
		if ((buttons & 2) != (lastMouseButtons & 2))
			quasi88_mouse(KEY88_MOUSE_R, (buttons & 2) ? TRUE : FALSE);
		lastMouseButtons = buttons;
	}
}

void AndroidCore::SubmitFrame(const void* data, int w, int h, int bpp)
{
	drawDev.SubmitFrame(data, w, h, bpp);
}

void AndroidCore::OnFddAccess(int drv)
{
	const uint64_t until = NowUs() + 180000ULL;
	if (drv == 0)
		fdd1AccessUntilUs.store(until, std::memory_order_release);
	else if (drv == 1)
		fdd2AccessUntilUs.store(until, std::memory_order_release);
}

uint32_t AndroidCore::GetStatusFlags() const
{
	uint32_t st = 0;
	const uint64_t now = NowUs();
	if (now < fdd1AccessUntilUs.load(std::memory_order_acquire)) st |= STATUS_FD1_ACTIVE;
	if (now < fdd2AccessUntilUs.load(std::memory_order_acquire)) st |= STATUS_FD2_ACTIVE;
	if (fdd1Mounted.load(std::memory_order_acquire)) st |= STATUS_FD1_MOUNTED;
	if (fdd2Mounted.load(std::memory_order_acquire)) st |= STATUS_FD2_MOUNTED;
	if (capsLed.load(std::memory_order_acquire)) st |= STATUS_CAPS_LED;
	if (kanaLed.load(std::memory_order_acquire)) st |= STATUS_KANA_LED;
	if (coreStarted.load(std::memory_order_acquire)) st |= STATUS_CORE_RUNNING;
	if (tapeMounted.load(std::memory_order_acquire)) st |= STATUS_TAPE_MOUNTED;
	return st;
}

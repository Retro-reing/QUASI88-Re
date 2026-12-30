// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
#pragma once

#include "AndroidDraw.h"
#include "AndroidSound.h"
#include "GLRenderer.h"

#include <atomic>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

class AndroidCore
{
public:
	static AndroidCore& Instance();

	enum SpeedMode
	{
		SPEED_NORMAL = 0,
		SPEED_FF_2X_BGM = 1,
		SPEED_SKIP_MAX = 2
	};

	enum ClockMode
	{
		CLOCK_4MHZ = 0,
		CLOCK_8MHZ_S = 1,
		CLOCK_8MHZ_H = 2
	};

	enum FontSource
	{
		FONT_SOURCE_BIOS = 0,
		FONT_SOURCE_BIZUD = 1
	};

	enum RomMaskBits
	{
		ROM_N88     = 1 << 0,
		ROM_EXT     = 1 << 1,
		ROM_N88N    = 1 << 2,
		ROM_DISK    = 1 << 3,
		ROM_FONT    = 1 << 4,
		ROM_KANJI1  = 1 << 5,
		ROM_KANJI2  = 1 << 6,
		ROM_RHYTHM  = 1 << 7
	};

	enum StatusFlags
	{
		STATUS_FD1_ACTIVE   = 1 << 0,
		STATUS_FD2_ACTIVE   = 1 << 1,
		STATUS_FD1_MOUNTED  = 1 << 2,
		STATUS_FD2_MOUNTED  = 1 << 3,
		STATUS_CAPS_LED     = 1 << 4,
		STATUS_KANA_LED     = 1 << 5,
		STATUS_CORE_RUNNING = 1 << 6,
		STATUS_TAPE_MOUNTED = 1 << 7
	};

	bool Initialize(const std::string& baseDir);
	void Shutdown();
	void StartThread();
	void StopThread();

	void SetPaused(bool p);
	bool IsPaused() const { return paused.load(std::memory_order_acquire); }
	void SetSpeedMode(int mode);
	int GetSpeedMode() const { return speedMode.load(std::memory_order_acquire); }
	int GetActualSpeedX100() const { return actualSpeedX100.load(std::memory_order_acquire); }

	void SetAudioDspConfig(bool warmLpf, bool mono);
	void EnsureAudioRunning();
	void ReopenAudioStream();

	void ApplyHardwareConfig(int basicMode, int clockMode, int soundBoard, bool monitor15kHz);
	void SetSoundBoardLive(int soundBoard);
	void SetMouseActive(bool active);
	void Reset();
	void RescanRoms();

	bool MountFdd(int drive, const char* path, int imageIndex, bool readOnly);
	void UnmountFdd(int drive);
	int GetDiskImageCount(int drive) const;
	std::string GetDiskImageName(int drive, int imageIndex) const;
	int GetCurrentDiskImage(int drive) const;
	bool SelectDiskImage(int drive, int imageIndex);
	std::string GetMountedFddPath(int drive) const;

	bool MountTape(const char* path);
	void UnmountTape();
	bool RewindTape();
	std::string GetMountedTapePath() const;
	int GetRhythmStatus() const { return rhythmStatusMask.load(std::memory_order_acquire); }

	bool SaveState(const char* path);
	bool LoadState(const char* path);

	void SetUdFontData(
		const uint8_t* ank, size_t ankSize,
		const uint8_t* kanji1, size_t kanji1Size,
		const uint8_t* kanji2, size_t kanji2Size,
		const uint8_t* ankMask, size_t ankMaskSize,
		const uint8_t* kanji1Mask, size_t kanji1MaskSize,
		const uint8_t* kanji2Mask, size_t kanji2MaskSize);
	void SetFontSource(int source);
	int GetFontSource() const { return fontSource.load(std::memory_order_acquire); }

	void EnqueueKeyMatrix(int port, int bit, bool pressed);
	bool ToggleLockKey(int port, int bit);
	void SetJoyState(uint8_t joyBits);
	void AddMouseDelta(int dx, int dy);
	void SetMouseButtons(int buttonMask);

	void SubmitFrame(const void* data, int w, int h, int bpp);
	void OnFddAccess(int drv);
	uint32_t GetRomStatusMask() const { return romStatusMask.load(std::memory_order_acquire); }
	uint32_t GetStatusFlags() const;
	bool IsCoreStarted() const { return coreStarted.load(std::memory_order_acquire); }

	void SetShaderParams(const ShaderParams& p) { glRenderer.SetParams(p); }
	AndroidDraw* GetDrawDev() { return &drawDev; }
	GLRenderer* GetGLRenderer() { return &glRenderer; }

	void FlushInputsLocked();
	static void AudioCallbackBridge(const int16_t* stereo, int frames);

private:
	AndroidCore();
	~AndroidCore();

	void EmulationThreadMain();
	void StartCoreLocked();
	void StopCoreLocked();
	void CaptureRealFontsLocked();
	void ApplyFontOverlayLocked();
	void UpdateRomStatusMask();
	void ApplyLiveClockAndAudioScaleLocked(bool use4Mhz, int scale);

	std::string appBaseDir;
	std::string romDir;
	std::string stateDir;
	std::string diskDir;

	AndroidDraw drawDev;
	AndroidSound soundDev;
	GLRenderer glRenderer;

	mutable std::recursive_mutex vmMutex;
	mutable std::atomic<int> vmMutexWaiters{ 0 };
	std::thread emuThread;
	std::atomic<bool> threadRunning{ false };
	std::atomic<bool> shouldTerminate{ false };
	std::atomic<bool> initialized{ false };
	std::atomic<bool> coreStarted{ false };
	std::atomic<bool> paused{ false };
	std::atomic<int> speedMode{ SPEED_NORMAL };
	std::atomic<int> actualSpeedX100{ 100 };
	std::atomic<uint32_t> vmClockEpoch{ 0 };
	std::atomic<uint32_t> romStatusMask{ 0 };
	std::atomic<int> rhythmStatusMask{ 0 };
	std::atomic<int> fontSource{ FONT_SOURCE_BIZUD };

	// Hardware config
	int cfgBasicMode = 3;            // BASIC_V2
	int cfgClockMode = CLOCK_8MHZ_S; // 8MHzS default
	int cfgSoundBoard = 1;           // SOUND_II (OPNA / YM2608)
	bool cfgMonitor15kHz = false;
	std::atomic<bool> mouseActive{ false };

	// Drive activity lamps
	std::atomic<uint64_t> fdd1AccessUntilUs{ 0 };
	std::atomic<uint64_t> fdd2AccessUntilUs{ 0 };
	std::atomic<bool> fdd1Mounted{ false };
	std::atomic<bool> fdd2Mounted{ false };
	std::atomic<bool> tapeMounted{ false };
	std::string fddPath[2];
	std::string tapePath;

	// Input queue (UI thread -> emulation thread)
	struct KeyEventItem { int port; int bit; bool pressed; bool isToggle; };
	std::mutex inputMutex;
	std::vector<KeyEventItem> keyQueue;
	uint8_t matrixState[16];
	std::atomic<uint8_t> joyState{ 0xFF };
	int pendingMouseDx = 0;
	int pendingMouseDy = 0;
	int pendingMouseButtons = 0;
	int lastMouseButtons = 0;
	std::atomic<bool> capsLed{ false };
	std::atomic<bool> kanaLed{ false };

	// Real font ROM backups & BIZ UDGothic overlay payload
	bool hasRealFontRom = false;
	bool hasRealAnkFont = false;
	bool hasRealKanji1 = false;
	bool hasRealKanji2 = false;
	std::vector<uint8_t> realFontBackup;
	std::vector<uint8_t> realKanji1Backup;
	std::vector<uint8_t> realKanji2Backup;

	bool hasUdFont = false;
	std::vector<uint8_t> udAnk;
	std::vector<uint8_t> udKanji1;
	std::vector<uint8_t> udKanji2;
	std::vector<uint8_t> udAnkMask;
	std::vector<uint8_t> udKanji1Mask;
	std::vector<uint8_t> udKanji2Mask;
};

// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
// Clean BSD-3-Clause replacement for QUASI88's removed src/snddrv/{xmame,xmame-old,fmgen}.
// Synthesizes PC-8801 OPN (YM2203) / OPNA (YM2608) + SSG + ADPCM + BEEP (CMD SING)
// using ymfm (BSD-3-Clause, Copyright (c) 2021 Aaron Giles), plus a clean-room
// PC-98-compatible YM2608 individual WAV rhythm loader (2608_bd/sd/top/hh/tom/rim.wav).

#include "Quasi88YmfmSound.h"

#include "ymfm.h"
#include "ymfm_opn.h"

#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <dirent.h>
#include <string>
#include <strings.h>
#include <vector>

extern "C" {
#include "quasi88.h"
#include "initval.h"
#include "snddrv.h"
#include "soundbd.h"
#include "intr.h"
#include "pc88cpu.h"
#include "keyboard.h"
}

namespace {

constexpr uint32_t kOutputRate = 48000;
constexpr uint32_t kOpnClockHz = 3993600; // PC-8801 YM2203 / YM2608 master clock (4 MHz XTAL)
constexpr size_t kAdpcmARomSize = 0x2000; // 8KB YM2608 internal rhythm ROM (user-supplied only)
constexpr size_t kAdpcmBRamSize = 0x40000; // 256KB Sound Board II ADPCM DRAM
constexpr size_t kMaxWavFileBytes = 16u * 1024u * 1024u;
constexpr int kNumRhythmCh = 6;
constexpr const char* kRhythmWavNames[kNumRhythmCh] = {
	"2608_bd.wav",
	"2608_sd.wav",
	"2608_top.wav",
	"2608_hh.wav",
	"2608_tom.wav",
	"2608_rim.wav"
};

void (*g_audioSink)(const int16_t* stereo, int frames) = nullptr;
int g_audioScale = 1;
int g_sinkEnabled = 1;
int g_soundStarted = 0;
int g_soundSuspended = 0;
int g_masterVolDb = 0;
int g_mixerVol[XMAME_MIXER_END] = { 100, 100, 100, 100, 100, 100, 100, 100 };

// User-supplied rhythm ROM / WAVs (NEVER bundled!)
std::vector<uint8_t> g_rhythmRom;
bool g_hasRhythmRom = false;
std::vector<int16_t> g_wavSamples[kNumRhythmCh]; // resampled to 48kHz mono int16
uint32_t g_wavMask = 0; // bits 0..5

// YM2608 rhythm WAV voice mixer state (matches NP2 KAI | Re rhythmc.c attenuation curve)
struct RhythmVoice {
	bool playing = false;
	size_t pos = 0;
	bool panL = true;
	bool panR = true;
	uint8_t chLevel = 0; // inverted attenuation 0..31 (0 = loudest)
};
RhythmVoice g_rhyVoices[kNumRhythmCh];
uint8_t g_rhyTotalLevel = 0; // inverted attenuation 0..63 (0 = loudest)
float g_rhyVolTbl[96];
bool g_rhyVolTblInit = false;

void InitRhythmVolTable()
{
	if (g_rhyVolTblInit) return;
	for (int i = 0; i < 96; ++i)
	{
		g_rhyVolTbl[i] = static_cast<float>(std::pow(2.0, static_cast<double>(i) * (-3.0) / 40.0));
	}
	g_rhyVolTblInit = true;
}

void ResetRhythmVoices()
{
	InitRhythmVolTable();
	g_rhyTotalLevel = 0;
	for (int i = 0; i < kNumRhythmCh; ++i)
	{
		g_rhyVoices[i].playing = false;
		g_rhyVoices[i].pos = 0;
		g_rhyVoices[i].panL = true;
		g_rhyVoices[i].panR = true;
		g_rhyVoices[i].chLevel = 0;
	}
}

uint16_t ReadLe16(const uint8_t* p)
{
	return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

uint32_t ReadLe32(const uint8_t* p)
{
	return static_cast<uint32_t>(p[0]) |
	       (static_cast<uint32_t>(p[1]) << 8) |
	       (static_cast<uint32_t>(p[2]) << 16) |
	       (static_cast<uint32_t>(p[3]) << 24);
}

int32_t ReadLe24S(const uint8_t* p)
{
	int32_t v = static_cast<int32_t>(p[0]) |
	            (static_cast<int32_t>(p[1]) << 8) |
	            (static_cast<int32_t>(p[2]) << 16);
	if (v & 0x800000) v |= static_cast<int32_t>(0xFF000000u);
	return v;
}

bool FindFileCI(const std::string& dir, const char* target, std::string& outPath)
{
	DIR* d = opendir(dir.c_str());
	if (!d) return false;
	bool found = false;
	struct dirent* ent;
	while ((ent = readdir(d)) != nullptr)
	{
		if (strcasecmp(ent->d_name, target) == 0)
		{
			outPath = dir;
			if (!outPath.empty() && outPath.back() != '/') outPath.push_back('/');
			outPath.append(ent->d_name);
			found = true;
			break;
		}
	}
	closedir(d);
	return found;
}

bool TryLoadRawFile(const std::string& path, std::vector<uint8_t>& out, size_t maxBytes)
{
	FILE* fp = std::fopen(path.c_str(), "rb");
	if (!fp) return false;
	if (std::fseek(fp, 0, SEEK_END) != 0)
	{
		std::fclose(fp);
		return false;
	}
	long sz = std::ftell(fp);
	if (sz <= 0 || static_cast<size_t>(sz) > maxBytes)
	{
		std::fclose(fp);
		return false;
	}
	if (std::fseek(fp, 0, SEEK_SET) != 0)
	{
		std::fclose(fp);
		return false;
	}
	out.resize(static_cast<size_t>(sz));
	size_t n = std::fread(out.data(), 1, out.size(), fp);
	std::fclose(fp);
	return n == out.size();
}

// Bounds-checked RIFF/WAVE PCM (8/16/24/32-bit) & IEEE float (32-bit) parser -> 48kHz mono int16
bool LoadWavTo48kMono(const std::string& path, std::vector<int16_t>& outSamples)
{
	outSamples.clear();
	std::vector<uint8_t> raw;
	if (!TryLoadRawFile(path, raw, kMaxWavFileBytes))
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV unreadable or oversized: %s", path.c_str());
		return false;
	}
	if (raw.size() < 44 || std::memcmp(raw.data(), "RIFF", 4) != 0 || std::memcmp(raw.data() + 8, "WAVE", 4) != 0)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV invalid RIFF/WAVE header: %s", path.c_str());
		return false;
	}

	bool hasFmt = false;
	bool hasData = false;
	uint16_t audioFormat = 0;
	uint16_t numChannels = 0;
	uint32_t sampleRate = 0;
	uint16_t bitsPerSample = 0;
	size_t dataOffset = 0;
	size_t dataSize = 0;

	size_t pos = 12;
	while (pos + 8 <= raw.size())
	{
		const uint8_t* ch = raw.data() + pos;
		const uint32_t chunkSize = ReadLe32(ch + 4);
		pos += 8;
		if (chunkSize > raw.size() - pos)
		{
			__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV truncated chunk in %s", path.c_str());
			break;
		}
		if (std::memcmp(ch, "fmt ", 4) == 0 && chunkSize >= 16)
		{
			audioFormat = ReadLe16(raw.data() + pos + 0);
			numChannels = ReadLe16(raw.data() + pos + 2);
			sampleRate = ReadLe32(raw.data() + pos + 4);
			bitsPerSample = ReadLe16(raw.data() + pos + 14);
			hasFmt = true;
		}
		else if (std::memcmp(ch, "data", 4) == 0)
		{
			dataOffset = pos;
			dataSize = chunkSize;
			hasData = true;
		}
		pos += chunkSize + (chunkSize & 1u);
	}

	if (!hasFmt || !hasData || dataSize == 0)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV missing fmt/data chunk: %s", path.c_str());
		return false;
	}
	if (numChannels < 1 || numChannels > 2 || sampleRate < 4000 || sampleRate > 192000)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV unsupported ch=%u rate=%u: %s", numChannels, sampleRate, path.c_str());
		return false;
	}
	const bool isPcm = (audioFormat == 1 && (bitsPerSample == 8 || bitsPerSample == 16 || bitsPerSample == 24 || bitsPerSample == 32));
	const bool isFloat = (audioFormat == 3 && bitsPerSample == 32);
	if (!isPcm && !isFloat)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV unsupported fmt=%u bits=%u: %s", audioFormat, bitsPerSample, path.c_str());
		return false;
	}

	const size_t bytesPerSample = bitsPerSample / 8u;
	const size_t frameStride = bytesPerSample * numChannels;
	const size_t srcFrames = dataSize / frameStride;
	if (srcFrames == 0)
		return false;

	std::vector<float> mono(srcFrames, 0.0f);
	const uint8_t* base = raw.data() + dataOffset;
	for (size_t i = 0; i < srcFrames; ++i)
	{
		float acc = 0.0f;
		for (uint16_t c = 0; c < numChannels; ++c)
		{
			const uint8_t* sp = base + i * frameStride + c * bytesPerSample;
			float v = 0.0f;
			if (isFloat)
			{
				float fv = 0.0f;
				std::memcpy(&fv, sp, sizeof(float));
				v = std::isfinite(fv) ? std::clamp(fv, -1.0f, 1.0f) : 0.0f;
			}
			else if (bitsPerSample == 8)
			{
				v = (static_cast<float>(sp[0]) - 128.0f) / 128.0f;
			}
			else if (bitsPerSample == 16)
			{
				const int16_t iv = static_cast<int16_t>(ReadLe16(sp));
				v = static_cast<float>(iv) / 32768.0f;
			}
			else if (bitsPerSample == 24)
			{
				v = static_cast<float>(ReadLe24S(sp)) / 8388608.0f;
			}
			else // 32-bit PCM
			{
				const int32_t iv = static_cast<int32_t>(ReadLe32(sp));
				v = static_cast<float>(static_cast<double>(iv) / 2147483648.0);
			}
			acc += v;
		}
		mono[i] = acc / static_cast<float>(numChannels);
	}

	const size_t dstFrames = std::max<size_t>(
		1u, static_cast<size_t>(std::llround(static_cast<double>(srcFrames) * static_cast<double>(kOutputRate) / static_cast<double>(sampleRate))));
	if (dstFrames > kOutputRate * 10u)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound", "Rhythm WAV too long (%zu frames): %s", dstFrames, path.c_str());
		return false;
	}

	outSamples.resize(dstFrames);
	const double step = static_cast<double>(sampleRate) / static_cast<double>(kOutputRate);
	for (size_t i = 0; i < dstFrames; ++i)
	{
		const double srcPos = static_cast<double>(i) * step;
		const size_t idx0 = std::min(static_cast<size_t>(srcPos), srcFrames - 1);
		const size_t idx1 = std::min(idx0 + 1, srcFrames - 1);
		const float frac = static_cast<float>(srcPos - static_cast<double>(idx0));
		const float s = mono[idx0] + (mono[idx1] - mono[idx0]) * frac;
		outSamples[i] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(s * 32767.0f)), -32768, 32767));
	}
	__android_log_print(ANDROID_LOG_INFO, "Quasi88Sound",
		"Loaded rhythm WAV: %s (%u Hz, %u-bit, %u ch -> %zu frames @ 48kHz)",
		path.c_str(), sampleRate, bitsPerSample, numChannels, dstFrames);
	return true;
}

// Fallback ADPCM-B RAM if QUASI88's sound2_adpcm isn't allocated yet
std::vector<uint8_t> g_adpcmFallback(kAdpcmBRamSize, 0xFF);

// Fractional accumulator state for drift-free 48kHz generation
double g_outSampleAccum = 0.0;
double g_chipPhase = 0.0;
int g_frameSamplesEmitted = 0;
int g_frameSamplesTarget = 800;

// PC-88 BEEP / CMD SING state
bool g_beepOn = false;
bool g_cmdSingOn = false;
bool g_singBit = false;
int g_singHoldSamples = 0;
double g_beepPhase = 0.0;

// Diagnostic interval counters
uint32_t g_diagRegWrLo = 0;
uint32_t g_diagRegWrHi = 0;
uint32_t g_diagKeyOnCnt = 0;
uint32_t g_diagBeepWrCnt = 0;
int g_diagPeakSample = 0;

// Output staging & batched ymfm buffers
std::vector<int16_t> g_outBuf;
std::vector<ymfm::ym2608::output_data> g_ym2608Batch;
std::vector<ymfm::ym2203::output_data> g_ym2203Batch;
int g_frameStartCpuState = 0;

class Q88YmfmInterface : public ymfm::ymfm_interface
{
public:
	uint8_t ymfm_external_read(ymfm::access_class type, uint32_t address) override
	{
		if (type == ymfm::ACCESS_ADPCM_A)
		{
			if (address < g_rhythmRom.size())
				return g_rhythmRom[address];
			return 0;
		}
		if (type == ymfm::ACCESS_ADPCM_B)
		{
			const uint8_t* dram = sound2_adpcm ? sound2_adpcm : g_adpcmFallback.data();
			return dram[address & (kAdpcmBRamSize - 1)];
		}
		if (type == ymfm::ACCESS_IO)
		{
			if (address == 0)
				return key_scan[0x0F]; // Joystick Port A
			return sound_reg[0x0F];
		}
		return 0;
	}

	void ymfm_external_write(ymfm::access_class type, uint32_t address, uint8_t data) override
	{
		if (type == ymfm::ACCESS_ADPCM_B)
		{
			uint8_t* dram = sound2_adpcm ? sound2_adpcm : g_adpcmFallback.data();
			dram[address & (kAdpcmBRamSize - 1)] = data;
		}
	}
};

Q88YmfmInterface g_ymfmIf;
ymfm::ym2203* g_ym2203 = nullptr;
ymfm::ym2608* g_ym2608 = nullptr;

float g_curL = 0.0f, g_curR = 0.0f;
float g_prevL = 0.0f, g_prevR = 0.0f;
bool g_chipPrimed = false;

int g_curAddrLo = 0;
int g_curAddrHi = 0;
bool g_lastAddrWasHi = false;

void ResetChipInstances()
{
	delete g_ym2203;
	delete g_ym2608;
	g_ym2203 = nullptr;
	g_ym2608 = nullptr;

	ResetRhythmVoices();

	if (sound_board == SOUND_II)
	{
		g_ym2608 = new ymfm::ym2608(g_ymfmIf);
		g_ym2608->reset();
		g_ym2608->set_fidelity(ymfm::OPN_FIDELITY_MIN);
		g_ym2608->write_address(0x29);
		g_ym2608->write_data(0x80);
	}
	else
	{
		g_ym2203 = new ymfm::ym2203(g_ymfmIf);
		g_ym2203->reset();
		g_ym2203->set_fidelity(ymfm::OPN_FIDELITY_MIN);
	}

	g_curL = g_curR = g_prevL = g_prevR = 0.0f;
	g_chipPrimed = false;
	g_chipPhase = 0.0;
	g_lastAddrWasHi = false;
	g_frameStartCpuState = state_of_cpu + z80main_cpu.state0;

	const double rate = g_ym2608
		? static_cast<double>(g_ym2608->sample_rate(kOpnClockHz * 2u))
		: (g_ym2203 ? static_cast<double>(g_ym2203->sample_rate(kOpnClockHz)) : 0.0);
	__android_log_print(ANDROID_LOG_INFO, "Quasi88Sound",
		"ResetChipInstances: chip=%s fidelity=MIN chipRate=%.1f Hz",
		g_ym2608 ? "YM2608 (OPNA)" : (g_ym2203 ? "YM2203 (OPN)" : "NONE"), rate);
}

double GetChipSampleRate()
{
	if (g_ym2608)
		return static_cast<double>(g_ym2608->sample_rate(kOpnClockHz * 2u));
	if (g_ym2203)
		return static_cast<double>(g_ym2203->sample_rate(kOpnClockHz));
	return 166400.0;
}

void GenerateFrames(int count)
{
	if (count <= 0 || !g_soundStarted || g_soundSuspended)
		return;

	InitRhythmVolTable();
	const double chipRate = GetChipSampleRate();
	const double chipStep = chipRate / static_cast<double>(kOutputRate);
	const float fmGain = static_cast<float>(g_mixerVol[XMAME_MIXER_FM]) / 100.0f;
	const float ssgGain = static_cast<float>(g_mixerVol[XMAME_MIXER_PSG]) / 100.0f;
	const float masterGain = std::pow(10.0f, static_cast<float>(g_masterVolDb) / 20.0f);
	const float rhythmMaster = 1.05f * (static_cast<float>(g_mixerVol[XMAME_MIXER_RHYTHM]) / 100.0f);
	const float beepGain = 2800.0f * (static_cast<float>(g_mixerVol[XMAME_MIXER_BEEP]) / 100.0f);
	constexpr double kBeepInc = 2400.0 / static_cast<double>(kOutputRate);
	const bool mixWavRhythm = (g_ym2608 != nullptr) && (g_wavMask != 0u);

	// Precompute exact chip sample count for batched generation (zero drift, box-average decimation)
	double phaseSim = g_chipPhase;
	uint32_t totalChipSamples = 0;
	for (int i = 0; i < count; ++i)
	{
		phaseSim += chipStep;
		const uint32_t n = static_cast<uint32_t>(phaseSim);
		phaseSim -= static_cast<double>(n);
		totalChipSamples += n;
	}

	if (totalChipSamples > 0)
	{
		if (g_ym2608)
		{
			g_ym2608Batch.resize(totalChipSamples);
			g_ym2608->generate(g_ym2608Batch.data(), totalChipSamples);
		}
		else if (g_ym2203)
		{
			g_ym2203Batch.resize(totalChipSamples);
			g_ym2203->generate(g_ym2203Batch.data(), totalChipSamples);
		}
	}

	uint32_t batchIdx = 0;
	g_outBuf.resize(static_cast<size_t>(count) * 2);
	for (int i = 0; i < count; ++i)
	{
		g_chipPhase += chipStep;
		const uint32_t n = static_cast<uint32_t>(g_chipPhase);
		g_chipPhase -= static_cast<double>(n);

		float sL = g_curL;
		float sR = g_curR;

		if (n > 0)
		{
			float sumL = 0.0f;
			float sumR = 0.0f;
			if (g_ym2608)
			{
				for (uint32_t k = 0; k < n; ++k)
				{
					const auto& out = g_ym2608Batch[batchIdx++];
					const float ssg = static_cast<float>(out.data[2]) * 0.57f * ssgGain;
					sumL += static_cast<float>(out.data[0]) * 1.90f * fmGain + ssg;
					sumR += static_cast<float>(out.data[1]) * 1.90f * fmGain + ssg;
				}
			}
			else if (g_ym2203)
			{
				for (uint32_t k = 0; k < n; ++k)
				{
					const auto& out = g_ym2203Batch[batchIdx++];
					const float fm = static_cast<float>(out.data[0]) * 0.95f * fmGain;
					const float ssg = static_cast<float>(out.data[1] + out.data[2] + out.data[3]) * 0.38f * ssgGain;
					const float mono = fm + ssg;
					sumL += mono;
					sumR += mono;
				}
			}
			const float invN = 1.0f / static_cast<float>(n);
			sL = sumL * invN;
			sR = sumR * invN;
			g_curL = sL;
			g_curR = sR;
			g_chipPrimed = true;
		}

		// YM2608 individual WAV rhythm voices (mixed directly at 48kHz -> stays 1.0x pitch in FF 2.0x)
		if (mixWavRhythm)
		{
			for (int ch = 0; ch < kNumRhythmCh; ++ch)
			{
				auto& v = g_rhyVoices[ch];
				if (!v.playing) continue;
				const auto& buf = g_wavSamples[ch];
				if (v.pos >= buf.size())
				{
					v.playing = false;
					continue;
				}
				const int volIdx = std::min(95, static_cast<int>(g_rhyTotalLevel) + static_cast<int>(v.chLevel));
				const float smp = static_cast<float>(buf[v.pos++]) * g_rhyVolTbl[volIdx] * rhythmMaster;
				if (v.panL) sL += smp;
				if (v.panR) sR += smp;
				if (v.pos >= buf.size()) v.playing = false;
			}
		}

		// PC-88 BEEP (bit 5) and CMD SING 1-bit DAC (bit 7)
		float beep = 0.0f;
		if (g_beepOn)
		{
			g_beepPhase += kBeepInc;
			if (g_beepPhase >= 1.0)
				g_beepPhase -= 1.0;
			beep += (g_beepPhase < 0.5) ? beepGain : -beepGain;
		}
		else
		{
			g_beepPhase = 0.0;
		}
		if (g_cmdSingOn && g_singHoldSamples > 0)
		{
			beep += g_singBit ? beepGain : -beepGain;
			--g_singHoldSamples;
		}

		sL = (sL + beep) * masterGain;
		sR = (sR + beep) * masterGain;

		const int16_t oL = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(sL)), -32768, 32767));
		const int16_t oR = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(sR)), -32768, 32767));
		g_outBuf[static_cast<size_t>(i) * 2 + 0] = oL;
		g_outBuf[static_cast<size_t>(i) * 2 + 1] = oR;
		const int aL = (oL < 0) ? -static_cast<int>(oL) : static_cast<int>(oL);
		const int aR = (oR < 0) ? -static_cast<int>(oR) : static_cast<int>(oR);
		const int pk = (aL > aR) ? aL : aR;
		if (pk > g_diagPeakSample) g_diagPeakSample = pk;
	}

	if (g_sinkEnabled && g_audioSink)
	{
		g_audioSink(g_outBuf.data(), count);
	}
}

void AdvanceToCurrentCpuPosition()
{
	if (!g_soundStarted || g_soundSuspended || state_of_vsync <= 0)
		return;
	int elapsed = (state_of_cpu + z80main_cpu.state0) - g_frameStartCpuState;
	if (elapsed < -(state_of_vsync / 4))
		elapsed += state_of_vsync;
	else if (elapsed < 0)
		elapsed = 0;
	double frac = static_cast<double>(elapsed) / static_cast<double>(state_of_vsync);
	if (frac < 0.0) frac = 0.0;
	if (frac > 1.0) frac = 1.0;
	const int desired = static_cast<int>(frac * static_cast<double>(g_frameSamplesTarget));
	if (desired > g_frameSamplesEmitted)
	{
		const int delta = std::min(desired - g_frameSamplesEmitted, g_frameSamplesTarget - g_frameSamplesEmitted);
		GenerateFrames(delta);
		g_frameSamplesEmitted += delta;
	}
}

} // namespace

extern "C" {

void q88_ymfm_set_audio_scale(int scale)
{
	g_audioScale = (scale > 0) ? scale : 1;
}

void q88_ymfm_sync_before_clock_change(void)
{
	g_frameSamplesEmitted = 0;
	g_outSampleAccum = 0.0;
	g_chipPhase = 0.0;
	g_frameStartCpuState = state_of_cpu + z80main_cpu.state0;
}

void q88_ymfm_set_output_callback(void (*cb)(const int16_t* stereo, int frames))
{
	g_audioSink = cb;
}

void q88_ymfm_set_sink_enabled(int enabled)
{
	g_sinkEnabled = enabled ? 1 : 0;
}

int q88_ymfm_load_adpcm_rom(const char* romDir)
{
	g_rhythmRom.clear();
	g_hasRhythmRom = false;
	for (int i = 0; i < kNumRhythmCh; ++i)
	{
		g_wavSamples[i].clear();
		g_rhyVoices[i].playing = false;
		g_rhyVoices[i].pos = 0;
	}
	g_wavMask = 0;

	if (!romDir || !romDir[0])
		return 0;

	const std::string base(romDir);

	// 1. Load individual PC-98-compatible 2608_*.wav files (case-insensitive; take priority per channel)
	for (int ch = 0; ch < kNumRhythmCh; ++ch)
	{
		std::string foundPath;
		if (FindFileCI(base, kRhythmWavNames[ch], foundPath))
		{
			if (LoadWavTo48kMono(foundPath, g_wavSamples[ch]))
			{
				g_wavMask |= (1u << ch);
			}
		}
	}

	// 2. Load optional 8KB binary ADPCM-A rhythm ROM as fallback for any channel without a WAV
	const char* candidates[] = {
		"ym2608_adpcm_rom.bin",
		"2608_adpcm.bin",
		"rhythm.rom"
	};
	for (const char* name : candidates)
	{
		std::string foundPath;
		if (FindFileCI(base, name, foundPath))
		{
			std::vector<uint8_t> data;
			if (TryLoadRawFile(foundPath, data, 2u * 1024u * 1024u) && data.size() >= kAdpcmARomSize)
			{
				g_rhythmRom = std::move(data);
				g_hasRhythmRom = true;
				break;
			}
		}
	}

	__android_log_print(ANDROID_LOG_INFO, "Quasi88Sound",
		"YM2608 rhythm scan complete: wavMask=0x%02X hasBinary=%d",
		g_wavMask, g_hasRhythmRom ? 1 : 0);
	return (g_hasRhythmRom || g_wavMask != 0u) ? 1 : 0;
}

int q88_ymfm_has_rhythm_rom(void)
{
	return (g_hasRhythmRom || g_wavMask != 0u) ? 1 : 0;
}

int q88_ymfm_get_rhythm_status(void)
{
	return static_cast<int>((g_hasRhythmRom ? (1u << 8) : 0u) | (g_wavMask & 0x3Fu));
}

void q88_ymfm_consume_diag(Q88YmfmDiag* out)
{
	if (!out) return;
	out->chipType = g_ym2608 ? 2 : (g_ym2203 ? 1 : 0);
	out->regWrLo = g_diagRegWrLo;
	out->regWrHi = g_diagRegWrHi;
	out->keyOnCnt = g_diagKeyOnCnt;
	out->beepWrCnt = g_diagBeepWrCnt;
	out->peakSample = g_diagPeakSample;
	g_diagRegWrLo = 0;
	g_diagRegWrHi = 0;
	g_diagKeyOnCnt = 0;
	g_diagBeepWrCnt = 0;
	g_diagPeakSample = 0;
}

// ---- QUASI88 snddrv.h implementation (100% ymfm BSD-3-Clause) ----

int xmame_config_init(void) { return TRUE; }
void xmame_config_exit(void) {}
const T_CONFIG_TABLE* xmame_config_get_opt_tbl(void) { return nullptr; }
void xmame_config_show_option(FILE*) {}
int xmame_config_check_option(char*, char*, int) { return 0; }
int xmame_config_save_option(void (*)(const char*, const char*)) { return 0; }
T_SNDDRV_CONFIG* xmame_config_get_sndopt_tbl(void) { return nullptr; }

int xmame_has_sound(void) { return TRUE; }
int xmame_has_audiodevice(void) { return TRUE; }
int xmame_has_mastervolume(void) { return TRUE; }

int xmame_sound_start(void)
{
	ResetChipInstances();
	g_beepOn = false;
	g_cmdSingOn = (use_cmdsing != FALSE);
	g_singBit = false;
	g_singHoldSamples = 0;
	g_beepPhase = 0.0;
	g_outSampleAccum = 0.0;
	g_frameSamplesEmitted = 0;
	const double fps = (vsync_freq_hz > 10.0) ? vsync_freq_hz : 55.4;
	const int scale = (g_audioScale > 0) ? g_audioScale : 1;
	g_frameSamplesTarget = static_cast<int>(std::llround(static_cast<double>(kOutputRate) / (fps * scale)));
	g_soundStarted = 1;
	g_soundSuspended = 0;
	return TRUE;
}

void xmame_sound_update(void)
{
	if (!g_soundStarted || g_soundSuspended)
		return;
	const int rem = g_frameSamplesTarget - g_frameSamplesEmitted;
	if (rem > 0)
	{
		GenerateFrames(rem);
	}
	g_frameSamplesEmitted = 0;
	g_frameStartCpuState = state_of_cpu + z80main_cpu.state0;

	const double fps = (vsync_freq_hz > 10.0) ? vsync_freq_hz : 55.4;
	const int scale = (g_audioScale > 0) ? g_audioScale : 1;
	const double exact = (static_cast<double>(kOutputRate) / (fps * static_cast<double>(scale))) + g_outSampleAccum;
	g_frameSamplesTarget = static_cast<int>(exact);
	if (g_frameSamplesTarget < 1) g_frameSamplesTarget = 1;
	g_outSampleAccum = exact - static_cast<double>(g_frameSamplesTarget);
}

void xmame_update_video_and_audio(void) {}

void xmame_sound_stop(void)
{
	g_soundStarted = 0;
	delete g_ym2203;
	delete g_ym2608;
	g_ym2203 = nullptr;
	g_ym2608 = nullptr;
}

void xmame_sound_suspend(void) { g_soundSuspended = 1; }
void xmame_sound_resume(void) { g_soundSuspended = 0; }

void xmame_sound_reset(void)
{
	ResetChipInstances();
	g_beepOn = false;
	g_cmdSingOn = (use_cmdsing != FALSE);
	g_singBit = false;
	g_singHoldSamples = 0;
	g_beepPhase = 0.0;
	g_frameSamplesEmitted = 0;
	g_outSampleAccum = 0.0;
}

byte xmame_dev_sound_in_data(void)
{
	if (g_ym2608) return g_ym2608->read_data();
	if (g_ym2203) return g_ym2203->read_data();
	return 0xFF;
}

byte xmame_dev_sound_in_status(void)
{
	return static_cast<byte>((sound_FLAG_B << 1) | sound_FLAG_A);
}

void xmame_dev_sound_out_reg(byte data)
{
	g_curAddrLo = data;
	g_lastAddrWasHi = false;
	if (g_ym2608) g_ym2608->write_address(data);
	else if (g_ym2203) g_ym2203->write_address(data);
}

void xmame_dev_sound_out_data(byte data)
{
	AdvanceToCurrentCpuPosition();
	++g_diagRegWrLo;
	if (g_curAddrLo == 0x28 && (data & 0xF0) != 0)
		++g_diagKeyOnCnt;
	if (g_ym2608)
	{
		if (g_lastAddrWasHi)
		{
			if (g_curAddrLo < 0x2D || g_curAddrLo > 0x2F)
				g_ym2608->write_address(static_cast<uint8_t>(g_curAddrLo));
			g_lastAddrWasHi = false;
		}
		if (g_curAddrLo == 0x10)
		{
			const bool dump = (data & 0x80) != 0;
			for (int ch = 0; ch < kNumRhythmCh; ++ch)
			{
				const uint32_t bit = 1u << ch;
				if ((data & bit) != 0 && (g_wavMask & bit) != 0)
				{
					if (dump)
					{
						g_rhyVoices[ch].playing = false;
					}
					else if (!g_wavSamples[ch].empty())
					{
						g_rhyVoices[ch].pos = 0;
						g_rhyVoices[ch].playing = true;
					}
				}
			}
			// Mask out WAV-backed channels so ymfm never double-plays them from binary ROM
			const uint8_t masked = static_cast<uint8_t>((data & 0x80) | ((data & 0x3F) & ~g_wavMask));
			g_ym2608->write_data(masked);
			return;
		}
		else if (g_curAddrLo == 0x11)
		{
			g_rhyTotalLevel = static_cast<uint8_t>((~data) & 0x3F);
		}
		else if (g_curAddrLo >= 0x18 && g_curAddrLo <= 0x1D)
		{
			const int ch = g_curAddrLo - 0x18;
			g_rhyVoices[ch].panL = (data & 0x80) != 0;
			g_rhyVoices[ch].panR = (data & 0x40) != 0;
			g_rhyVoices[ch].chLevel = static_cast<uint8_t>((~data) & 0x1F);
		}
		g_ym2608->write_data(data);
	}
	else if (g_ym2203)
	{
		g_ym2203->write_data(data);
	}
}

byte xmame_dev_sound2_in_data(void)
{
	if (g_ym2608) return g_ym2608->read_data_hi();
	return 0xFF;
}

byte xmame_dev_sound2_in_status(void)
{
	return 0x00;
}

void xmame_dev_sound2_out_reg(byte data)
{
	g_curAddrHi = data;
	g_lastAddrWasHi = true;
	if (g_ym2608) g_ym2608->write_address_hi(data);
}

void xmame_dev_sound2_out_data(byte data)
{
	AdvanceToCurrentCpuPosition();
	++g_diagRegWrHi;
	if (g_ym2608)
	{
		if (!g_lastAddrWasHi)
		{
			g_ym2608->write_address_hi(static_cast<uint8_t>(g_curAddrHi));
			g_lastAddrWasHi = true;
		}
		g_ym2608->write_data_hi(data);
	}
}

void xmame_dev_beep_out_data(byte data)
{
	AdvanceToCurrentCpuPosition();
	++g_diagBeepWrCnt;
	g_beepOn = (data & 0x20) != 0;
	const bool newSing = (data & 0x80) != 0;
	if (newSing != g_singBit)
	{
		g_singBit = newSing;
		g_singHoldSamples = 4800; // ~100ms hold window for 1-bit DAC activity
	}
}

void xmame_dev_beep_cmd_sing(byte flag)
{
	AdvanceToCurrentCpuPosition();
	g_cmdSingOn = (flag != 0);
}

void xmame_dev_pcg_out_gate(byte) {}
void xmame_dev_pcg_out_counter0(byte) {}
void xmame_dev_pcg_out_counter1(byte) {}
void xmame_dev_pcg_out_counter2(byte) {}
void xmame_dev_pcg_out_control(byte) {}
void xmame_dev_sample_motoron(void) {}
void xmame_dev_sample_motoroff(void) {}
void xmame_dev_sample_headdown(void) {}
void xmame_dev_sample_headup(void) {}
void xmame_dev_sample_seek(void) {}
void xmame_dev_sound_timer_over(int) {}

int xmame_cfg_get_mastervolume(void) { return g_masterVolDb; }
void xmame_cfg_set_mastervolume(int vol) { g_masterVolDb = std::clamp(vol, VOL_MIN, VOL_MAX); }
int xmame_cfg_get_mixer_volume(int ch)
{
	return (ch >= 0 && ch < XMAME_MIXER_END) ? g_mixerVol[ch] : 100;
}
void xmame_cfg_set_mixer_volume(int ch, int level)
{
	if (ch >= 0 && ch < XMAME_MIXER_END)
		g_mixerVol[ch] = std::clamp(level, 0, 200);
}
int xmame_cfg_get_use_fmgen(void) { return FALSE; }
int xmame_cfg_set_use_fmgen(int) { return FALSE; }
int xmame_cfg_get_use_samples(void) { return FALSE; }
int xmame_cfg_set_use_samples(int) { return FALSE; }
int xmame_cfg_get_sample_freq(void) { return static_cast<int>(kOutputRate); }
int xmame_cfg_set_sample_freq(int) { return static_cast<int>(kOutputRate); }

int xmame_wavout_open(const char*) { return FALSE; }
int xmame_wavout_opened(void) { return FALSE; }
void xmame_wavout_close(void) {}
int xmame_wavout_damaged(void) { return FALSE; }

const char* xmame_version_mame(void) { return "ymfm (BSD-3-Clause)"; }
const char* xmame_version_fmgen(void) { return ""; }

} // extern "C"

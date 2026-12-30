// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
#include "AndroidSound.h"
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstring>

namespace {

inline float Hermite4(float y0, float y1, float y2, float y3, float t)
{
	// Catmull-Rom / 4-point Hermite cubic interpolation (C1 continuous)
	const float c0 = y1;
	const float c1 = 0.5f * (y2 - y0);
	const float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
	const float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
	return ((c3 * t + c2) * t + c1) * t + c0;
}

} // namespace

AndroidSound::AndroidSound()
	: stream(nullptr), sampleRate(48000), actualSampleRate(48000)
{
	ringBuffer.assign(static_cast<size_t>(kRingCapacityFrames) * 2, 0);
}

AndroidSound::~AndroidSound()
{
	Cleanup();
}

bool AndroidSound::Init(uint32_t rate)
{
	sampleRate = rate;
	actualSampleRate = static_cast<int32_t>(rate);
	writeIdx.store(0, std::memory_order_relaxed);
	readIdx.store(0, std::memory_order_relaxed);
	flushRequested.store(false, std::memory_order_relaxed);
	initialized.store(true, std::memory_order_release);
	return OpenStream();
}

void AndroidSound::Cleanup()
{
	initialized.store(false, std::memory_order_release);
	CloseStream();
	writeIdx.store(0, std::memory_order_relaxed);
	readIdx.store(0, std::memory_order_relaxed);
}

void AndroidSound::ClearBuffer()
{
	flushRequested.store(true, std::memory_order_release);
}

void AndroidSound::Mute(bool mute)
{
	muted.store(mute, std::memory_order_release);
}

void AndroidSound::SetDspConfig(bool enableWarmLpf, bool enableMono)
{
	warmLpfEnabled.store(enableWarmLpf, std::memory_order_relaxed);
	monoEnabled.store(enableMono, std::memory_order_relaxed);
}

void AndroidSound::SetFastForwardDrc(bool enabled)
{
	ffDrcEnabled.store(enabled, std::memory_order_relaxed);
}

void AndroidSound::UpdateFilterCoeffs(int32_t fs)
{
	const float rate = (fs > 8000) ? static_cast<float>(fs) : 48000.0f;
	constexpr float kPi = 3.14159265358979323846f;

	auto makeLpf = [&](float cutoffHz, float q, float& b0, float& b1, float& b2, float& a1, float& a2) {
		const float fc = std::min(cutoffHz, rate * 0.42f);
		const float w0 = 2.0f * kPi * fc / rate;
		const float cosw = std::cos(w0);
		const float sinw = std::sin(w0);
		const float alpha = sinw / (2.0f * q);
		const float invA0 = 1.0f / (1.0f + alpha);
		b1 = (1.0f - cosw) * invA0;
		b0 = 0.5f * b1;
		b2 = b0;
		a1 = (-2.0f * cosw) * invA0;
		a2 = (1.0f - alpha) * invA0;
	};

	// 0. Pre-LPF Bass Trim: ~60 Hz sub-bass HPF + ~200 Hz low-shelf trim (-4.7 dB)
	preSubHpfAlpha = 1.0f - std::exp(-2.0f * kPi * 60.0f / rate);
	preBassAlpha = 1.0f - std::exp(-2.0f * kPi * 200.0f / rate);

	// 1. Warm Analog LPF: gentle 360 Hz warm shelf + 4-pole (24 dB/oct) 3.6 kHz LPF
	shelfAlpha = 1.0f - std::exp(-2.0f * kPi * 360.0f / rate);
	makeLpf(3600.0f, 0.71f, lpf1B0, lpf1B1, lpf1B2, lpf1A1, lpf1A2);
	makeLpf(3600.0f, 0.95f, lpf2B0, lpf2B1, lpf2B2, lpf2A1, lpf2A2);

	// 2. Real Internal Chassis Mono Speaker Voicing:
	//    280 Hz cabinet HPF + 950 Hz (Q=1.10) box presence BPF + 2.9 kHz (Q=0.78) paper-cone LPF
	monoHpfAlpha = 1.0f - std::exp(-2.0f * kPi * 280.0f / rate);
	{
		const float w0 = 2.0f * kPi * std::min(950.0f, rate * 0.40f) / rate;
		const float cosw = std::cos(w0);
		const float sinw = std::sin(w0);
		const float alpha = sinw / (2.0f * 1.10f);
		const float invA0 = 1.0f / (1.0f + alpha);
		monoBpB0 = alpha * invA0;
		monoBpB1 = 0.0f;
		monoBpB2 = -alpha * invA0;
		monoBpA1 = (-2.0f * cosw) * invA0;
		monoBpA2 = (1.0f - alpha) * invA0;
	}
	makeLpf(2900.0f, 0.78f, monoConeB0, monoConeB1, monoConeB2, monoConeA1, monoConeA2);
}

void AndroidSound::PushSamples(const int16_t* interleavedStereo, int numFrames)
{
	if (!interleavedStereo || numFrames <= 0)
		return;
	if (!initialized.load(std::memory_order_acquire) || muted.load(std::memory_order_acquire))
		return;

	const uint32_t w = writeIdx.load(std::memory_order_relaxed);
	const uint32_t r = readIdx.load(std::memory_order_acquire);
	const uint32_t buffered = w - r;
	const uint32_t freeFrames = (buffered < (kRingCapacityFrames - 1u))
		? ((kRingCapacityFrames - 1u) - buffered)
		: 0u;

	if (freeFrames == 0u)
	{
		diagOverrunCount.fetch_add(1, std::memory_order_relaxed);
		return;
	}

	uint32_t toWrite = static_cast<uint32_t>(numFrames);
	if (toWrite > freeFrames)
	{
		toWrite = freeFrames;
		diagOverrunCount.fetch_add(1, std::memory_order_relaxed);
	}

	int maxAbs = diagInPeak.load(std::memory_order_relaxed);
	const uint32_t checkSamples = toWrite * 2u;
	for (uint32_t i = 0; i < checkSamples; ++i)
	{
		const int v = interleavedStereo[i];
		const int av = (v < 0) ? -v : v;
		if (av > maxAbs) maxAbs = av;
	}
	diagInPeak.store(maxAbs, std::memory_order_relaxed);
	diagPushedFrames.fetch_add(toWrite, std::memory_order_relaxed);

	const uint32_t pos = w & kRingMask;
	const uint32_t firstPart = std::min(toWrite, kRingCapacityFrames - pos);
	std::memcpy(&ringBuffer[static_cast<size_t>(pos) * 2],
	            interleavedStereo,
	            static_cast<size_t>(firstPart) * 2 * sizeof(int16_t));

	const uint32_t secondPart = toWrite - firstPart;
	if (secondPart > 0)
	{
		std::memcpy(&ringBuffer[0],
		            interleavedStereo + static_cast<size_t>(firstPart) * 2,
		            static_cast<size_t>(secondPart) * 2 * sizeof(int16_t));
	}

	writeIdx.store(w + toWrite, std::memory_order_release);
}

int AndroidSound::GetBufferedFrames() const
{
	const uint32_t w = writeIdx.load(std::memory_order_acquire);
	const uint32_t r = readIdx.load(std::memory_order_acquire);
	return static_cast<int>(w - r);
}

void AndroidSound::StartStream()
{
	std::lock_guard<std::mutex> lock(streamMutex);
	if (!initialized.load(std::memory_order_acquire))
		return;
	if (!stream || needRestart.exchange(false, std::memory_order_acq_rel))
	{
		CloseStream();
		OpenStream();
		return;
	}
	aaudio_stream_state_t state = AAudioStream_getState(stream);
	if (state == AAUDIO_STREAM_STATE_DISCONNECTED ||
		state == AAUDIO_STREAM_STATE_CLOSED ||
		state == AAUDIO_STREAM_STATE_UNINITIALIZED)
	{
		CloseStream();
		OpenStream();
		return;
	}
	aaudio_result_t res = AAudioStream_requestStart(stream);
	if (res != AAUDIO_OK)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound",
			"StartStream requestStart failed: %d (state=%d); reopening stream",
			res, static_cast<int>(state));
		CloseStream();
		OpenStream();
	}
}

void AndroidSound::StopStream()
{
	std::lock_guard<std::mutex> lock(streamMutex);
	if (stream)
		AAudioStream_requestPause(stream);
}

void AndroidSound::EnsureActive()
{
	std::lock_guard<std::mutex> lock(streamMutex);
	if (!initialized.load(std::memory_order_acquire))
		return;
	if (muted.load(std::memory_order_acquire))
		return;

	if (!stream || needRestart.exchange(false, std::memory_order_acq_rel))
	{
		CloseStream();
		OpenStream();
		return;
	}

	aaudio_stream_state_t state = AAudioStream_getState(stream);
	if (state == AAUDIO_STREAM_STATE_DISCONNECTED ||
		state == AAUDIO_STREAM_STATE_CLOSED ||
		state == AAUDIO_STREAM_STATE_UNINITIALIZED)
	{
		CloseStream();
		OpenStream();
	}
	else if (state == AAUDIO_STREAM_STATE_PAUSED ||
	         state == AAUDIO_STREAM_STATE_PAUSING ||
	         state == AAUDIO_STREAM_STATE_STOPPED ||
	         state == AAUDIO_STREAM_STATE_STOPPING ||
	         state == AAUDIO_STREAM_STATE_OPEN)
	{
		aaudio_result_t res = AAudioStream_requestStart(stream);
		if (res != AAUDIO_OK)
		{
			__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound",
				"EnsureActive requestStart failed: %d (state=%d); reopening stream",
				res, static_cast<int>(state));
			CloseStream();
			OpenStream();
		}
	}
}

void AndroidSound::ReopenStream()
{
	std::lock_guard<std::mutex> lock(streamMutex);
	if (!initialized.load(std::memory_order_acquire))
		return;
	needRestart.store(false, std::memory_order_release);
	CloseStream();
	if (!muted.load(std::memory_order_acquire))
	{
		OpenStream();
	}
}

void AndroidSound::ReopenWithFallback()
{
	std::lock_guard<std::mutex> lock(streamMutex);
	if (!initialized.load(std::memory_order_acquire))
		return;
	preferredPerfMode.store(AAUDIO_PERFORMANCE_MODE_NONE, std::memory_order_relaxed);
	needRestart.store(false, std::memory_order_release);
	CloseStream();
	if (!muted.load(std::memory_order_acquire))
	{
		OpenStreamWithPerfMode(AAUDIO_PERFORMANCE_MODE_NONE);
	}
}

void AndroidSound::ConsumeDiagStats(DiagStats& out)
{
	out.cbCount = diagCbCount.exchange(0, std::memory_order_relaxed);
	out.pushedFrames = diagPushedFrames.exchange(0, std::memory_order_relaxed);
	out.underrunCount = diagUnderrunCount.exchange(0, std::memory_order_relaxed);
	out.overrunCount = diagOverrunCount.exchange(0, std::memory_order_relaxed);
	out.inPeak = diagInPeak.exchange(0, std::memory_order_relaxed);
	out.outPeak = diagOutPeak.exchange(0, std::memory_order_relaxed);
	out.bufferedFrames = GetBufferedFrames();
	out.targetFrames = targetFrames.load(std::memory_order_relaxed);
	out.actualSampleRate = actualSampleRate;
	out.perfMode = static_cast<int>(preferredPerfMode.load(std::memory_order_relaxed));
	out.muted = muted.load(std::memory_order_acquire);
	out.streamState = -1;
	out.framesReadDelta = 0;
	if (streamMutex.try_lock())
	{
		if (stream)
		{
			out.streamState = static_cast<int>(AAudioStream_getState(stream));
			const int64_t fr = AAudioStream_getFramesRead(stream);
			out.framesReadDelta = (fr >= lastDiagFramesRead) ? (fr - lastDiagFramesRead) : fr;
			lastDiagFramesRead = fr;
		}
		streamMutex.unlock();
	}
}

bool AndroidSound::OpenStream()
{
	const auto pref = preferredPerfMode.load(std::memory_order_relaxed);
	if (OpenStreamWithPerfMode(pref))
		return true;
	if (pref != AAUDIO_PERFORMANCE_MODE_NONE)
	{
		__android_log_print(ANDROID_LOG_WARN, "Quasi88Sound",
			"LOW_LATENCY AAudio open/start failed; falling back to PERFORMANCE_MODE_NONE");
		preferredPerfMode.store(AAUDIO_PERFORMANCE_MODE_NONE, std::memory_order_relaxed);
		CloseStream();
		return OpenStreamWithPerfMode(AAUDIO_PERFORMANCE_MODE_NONE);
	}
	return false;
}

bool AndroidSound::OpenStreamWithPerfMode(aaudio_performance_mode_t perfMode)
{
	AAudioStreamBuilder* builder = nullptr;
	aaudio_result_t res = AAudio_createStreamBuilder(&builder);
	if (res != AAUDIO_OK || !builder)
	{
		__android_log_print(ANDROID_LOG_ERROR, "Quasi88Sound", "AAudio_createStreamBuilder failed: %d", res);
		return false;
	}

	AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
	AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_SHARED);
	AAudioStreamBuilder_setPerformanceMode(builder, perfMode);
	AAudioStreamBuilder_setUsage(builder, AAUDIO_USAGE_MEDIA);
	AAudioStreamBuilder_setContentType(builder, AAUDIO_CONTENT_TYPE_MUSIC);
	// Request 44100 Hz so Qualcomm Android 15 uses AudioFlinger FastTrack instead of
	// the buggy 48kHz direct MMAP HAL; baseRatio resamples 48kHz input via Hermite4.
	AAudioStreamBuilder_setSampleRate(builder, 44100);
	AAudioStreamBuilder_setChannelCount(builder, 2);
	AAudioStreamBuilder_setFormat(builder, AAUDIO_FORMAT_PCM_I16);
	AAudioStreamBuilder_setDataCallback(builder, DataCallback, this);
	AAudioStreamBuilder_setErrorCallback(builder, ErrorCallback, this);

	AAudioStream* newStream = nullptr;
	res = AAudioStreamBuilder_openStream(builder, &newStream);
	AAudioStreamBuilder_delete(builder);

	if (res != AAUDIO_OK || !newStream)
	{
		__android_log_print(ANDROID_LOG_ERROR, "Quasi88Sound",
			"AAudioStreamBuilder_openStream failed (perfMode=%d): %d", static_cast<int>(perfMode), res);
		return false;
	}

	actualSampleRate = AAudioStream_getSampleRate(newStream);
	if (actualSampleRate <= 0)
		actualSampleRate = static_cast<int32_t>(sampleRate);
	baseRatio = static_cast<double>(sampleRate) / static_cast<double>(actualSampleRate);

	int32_t framesPerBurst = AAudioStream_getFramesPerBurst(newStream);
	if (framesPerBurst > 0)
	{
		const int32_t desiredBuf = std::clamp<int32_t>(
			framesPerBurst * 4,
			framesPerBurst * 2,
			static_cast<int32_t>(sampleRate / 10));
		AAudioStream_setBufferSizeInFrames(newStream, desiredBuf);
	}
	int tgt = std::clamp<int>(
		std::max<int>(kDefaultTargetFrames, framesPerBurst * 6),
		kDefaultTargetFrames,
		static_cast<int>(kRingCapacityFrames / 2));
	targetFrames.store(tgt, std::memory_order_relaxed);
	lastDiagFramesRead = 0;
	const int32_t actualPerf = AAudioStream_getPerformanceMode(newStream);
	const int32_t sessionId = AAudioStream_getSessionId(newStream);
	const int32_t deviceId = AAudioStream_getDeviceId(newStream);
	__android_log_print(ANDROID_LOG_ERROR, "Quasi88Sound",
		"AAudio opened: actualRate=%d burst=%d target=%d baseRatio=%.6f perfMode=%d(req=%d) sessionId=%d deviceId=%d",
		actualSampleRate, framesPerBurst, tgt, baseRatio, actualPerf, static_cast<int>(perfMode), sessionId, deviceId);

	UpdateFilterCoeffs(actualSampleRate);
	fracPos = 0.0;
	smoothedErr = 0.0f;
	dcPrevInL = dcPrevInR = 0.0f;
	dcPrevOutL = dcPrevOutR = 0.0f;
	preSubLpL = preSubLpR = 0.0f;
	preBassLpL = preBassLpR = 0.0f;
	shelfStateL = shelfStateR = 0.0f;
	lpf1Z1L = lpf1Z2L = lpf1Z1R = lpf1Z2R = 0.0f;
	lpf2Z1L = lpf2Z2L = lpf2Z1R = lpf2Z2R = 0.0f;
	monoHpfLpState = 0.0f;
	monoBpZ1 = monoBpZ2 = 0.0f;
	monoConeZ1 = monoConeZ2 = 0.0f;
	lastOutL = lastOutR = 0.0f;
	fadeInPos = 0;
	wasUnderrun = true;
	{
		const uint32_t w = writeIdx.load(std::memory_order_acquire);
		readIdx.store(w, std::memory_order_release);
	}
	flushRequested.store(false, std::memory_order_relaxed);

	stream = newStream;
	res = AAudioStream_requestStart(stream);
	if (res != AAUDIO_OK)
	{
		__android_log_print(ANDROID_LOG_ERROR, "Quasi88Sound", "AAudioStream_requestStart failed: %d", res);
		CloseStream();
		return false;
	}
	return true;
}

void AndroidSound::CloseStream()
{
	if (stream)
	{
		AAudioStream_requestStop(stream);
		AAudioStream_close(stream);
		stream = nullptr;
	}
	lastDiagFramesRead = 0;
}

aaudio_data_callback_result_t AndroidSound::DataCallback(
	AAudioStream*, void* userData, void* audioData, int32_t numFrames)
{
	auto* self = static_cast<AndroidSound*>(userData);
	auto* out = static_cast<int16_t*>(audioData);
	if (!self || numFrames <= 0)
		return AAUDIO_CALLBACK_RESULT_CONTINUE;

	self->diagCbCount.fetch_add(1, std::memory_order_relaxed);

	const bool isMuted = self->muted.load(std::memory_order_acquire) ||
	                     !self->initialized.load(std::memory_order_acquire);

	if (self->flushRequested.exchange(false, std::memory_order_acq_rel) || isMuted)
	{
		const uint32_t w = self->writeIdx.load(std::memory_order_acquire);
		self->readIdx.store(w, std::memory_order_release);
		self->fracPos = 0.0;
		self->smoothedErr = 0.0f;
		self->wasUnderrun = true;
		self->fadeInPos = 0;

		float l = self->lastOutL;
		float r = self->lastOutR;
		for (int32_t i = 0; i < numFrames; ++i)
		{
			l *= 0.92f;
			r *= 0.92f;
			out[i * 2] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(l * 32767.0f)), -32768, 32767));
			out[i * 2 + 1] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(r * 32767.0f)), -32768, 32767));
		}
		self->lastOutL = (std::fabs(l) < 1e-5f) ? 0.0f : l;
		self->lastOutR = (std::fabs(r) < 1e-5f) ? 0.0f : r;
		return AAUDIO_CALLBACK_RESULT_CONTINUE;
	}

	uint32_t r = self->readIdx.load(std::memory_order_relaxed);
	const uint32_t w = self->writeIdx.load(std::memory_order_acquire);
	uint32_t avail = w - r;

	const int tgt = self->targetFrames.load(std::memory_order_relaxed);
	const bool isFfDrc = self->ffDrcEnabled.load(std::memory_order_relaxed);
	if (tgt > 0 && avail >= 4u)
	{
		float err = (static_cast<float>(avail) - static_cast<float>(tgt)) / static_cast<float>(tgt);
		err = std::clamp(err, -1.0f, 1.0f);
		if (isFfDrc)
			self->smoothedErr = self->smoothedErr * 0.992f + err * 0.008f;
		else
			self->smoothedErr = self->smoothedErr * 0.995f + err * 0.005f;
	}
	const double drcAdjust = isFfDrc
		? std::clamp(static_cast<double>(self->smoothedErr) * 0.02, -0.02, 0.02)
		: std::clamp(static_cast<double>(self->smoothedErr) * 0.015, -0.015, 0.015);
	const double step = self->baseRatio * (1.0 + drcAdjust);

	const int16_t* ring = self->ringBuffer.data();
	constexpr float kInv32768 = 1.0f / 32768.0f;
	constexpr float kDcAlpha = 0.9993f;

	double frac = self->fracPos;
	float prevInL = self->dcPrevInL;
	float prevInR = self->dcPrevInR;
	float prevOutL = self->dcPrevOutL;
	float prevOutR = self->dcPrevOutR;
	const float pSubAlpha = self->preSubHpfAlpha;
	float pSubL = self->preSubLpL;
	float pSubR = self->preSubLpR;
	const float pBassAlpha = self->preBassAlpha;
	float pBassL = self->preBassLpL;
	float pBassR = self->preBassLpR;
	float shL = self->shelfStateL;
	float shR = self->shelfStateR;
	const float shAlpha = self->shelfAlpha;
	const float b10 = self->lpf1B0, b11 = self->lpf1B1, b12 = self->lpf1B2, a11 = self->lpf1A1, a12 = self->lpf1A2;
	const float b20 = self->lpf2B0, b21 = self->lpf2B1, b22 = self->lpf2B2, a21 = self->lpf2A1, a22 = self->lpf2A2;
	float z11L = self->lpf1Z1L, z12L = self->lpf1Z2L, z11R = self->lpf1Z1R, z12R = self->lpf1Z2R;
	float z21L = self->lpf2Z1L, z22L = self->lpf2Z2L, z21R = self->lpf2Z1R, z22R = self->lpf2Z2R;
	const float mHpAlpha = self->monoHpfAlpha;
	float mHpLp = self->monoHpfLpState;
	const float mbpB0 = self->monoBpB0, mbpB2 = self->monoBpB2, mbpA1 = self->monoBpA1, mbpA2 = self->monoBpA2;
	float mbpZ1 = self->monoBpZ1, mbpZ2 = self->monoBpZ2;
	const float mcB0 = self->monoConeB0, mcB1 = self->monoConeB1, mcB2 = self->monoConeB2, mcA1 = self->monoConeA1, mcA2 = self->monoConeA2;
	float mcZ1 = self->monoConeZ1, mcZ2 = self->monoConeZ2;
	const bool useWarmLpf = self->warmLpfEnabled.load(std::memory_order_relaxed);
	const bool useMono = self->monoEnabled.load(std::memory_order_relaxed);
	float lastL = self->lastOutL;
	float lastR = self->lastOutR;
	int fadePos = self->fadeInPos;

	const uint32_t rebufferThreshold = std::max<uint32_t>(256u, tgt > 0 ? static_cast<uint32_t>(tgt / 2) : 1024u);

	if (self->wasUnderrun && avail < rebufferThreshold)
	{
		if (avail == 0u)
			self->diagUnderrunCount.fetch_add(1, std::memory_order_relaxed);
		for (int32_t i = 0; i < numFrames; ++i)
		{
			lastL *= 0.94f;
			lastR *= 0.94f;
			prevOutL = lastL;
			prevOutR = lastR;
			out[i * 2] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(lastL * 32767.0f)), -32768, 32767));
			out[i * 2 + 1] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(lastR * 32767.0f)), -32768, 32767));
		}
		self->lastOutL = (std::fabs(lastL) < 1e-5f) ? 0.0f : lastL;
		self->lastOutR = (std::fabs(lastR) < 1e-5f) ? 0.0f : lastR;
		self->dcPrevOutL = prevOutL;
		self->dcPrevOutR = prevOutR;
		return AAUDIO_CALLBACK_RESULT_CONTINUE;
	}
	if (self->wasUnderrun)
	{
		self->wasUnderrun = false;
		fadePos = 0;
	}

	auto softClip = [](float s) -> float {
		const float as = std::fabs(s);
		if (as > 0.90f)
			return std::copysign(0.90f + 0.095f * std::tanh((as - 0.90f) / 0.095f), s);
		return s;
	};

	int cbOutPeak = self->diagOutPeak.load(std::memory_order_relaxed);
	for (int32_t i = 0; i < numFrames; ++i)
	{
		if (avail >= 4u && !self->wasUnderrun)
		{
			const uint32_t i0 = (r) & kRingMask;
			const uint32_t i1 = (r + 1u) & kRingMask;
			const uint32_t i2 = (r + 2u) & kRingMask;
			const uint32_t i3 = (r + 3u) & kRingMask;

			const float t = static_cast<float>(frac);
			const float xL = Hermite4(
				ring[i0 * 2] * kInv32768,
				ring[i1 * 2] * kInv32768,
				ring[i2 * 2] * kInv32768,
				ring[i3 * 2] * kInv32768, t);
			const float xR = Hermite4(
				ring[i0 * 2 + 1] * kInv32768,
				ring[i1 * 2 + 1] * kInv32768,
				ring[i2 * 2 + 1] * kInv32768,
				ring[i3 * 2 + 1] * kInv32768, t);

			// 1st-order DC blocker
			float yL = xL - prevInL + kDcAlpha * prevOutL;
			float yR = xR - prevInR + kDcAlpha * prevOutR;
			prevInL = xL;
			prevInR = xR;
			prevOutL = yL;
			prevOutR = yR;

			// Pre-LPF sub-bass HPF (~60 Hz) + low-shelf bass trim (~200 Hz, -4.7 dB)
			pSubL += pSubAlpha * (yL - pSubL);
			pSubR += pSubAlpha * (yR - pSubR);
			yL -= pSubL;
			yR -= pSubR;

			pBassL += pBassAlpha * (yL - pBassL);
			pBassR += pBassAlpha * (yR - pBassR);
			yL -= 0.42f * pBassL;
			yR -= 0.42f * pBassR;

			// Always advance Warm Analog LPF for click-free live toggling
			shL += shAlpha * (yL - shL);
			shR += shAlpha * (yR - shR);
			const float warmInL = (yL + 0.22f * shL) * 0.94f;
			const float warmInR = (yR + 0.22f * shR) * 0.94f;
			const float s1L = b10 * warmInL + z11L;
			z11L = b11 * warmInL - a11 * s1L + z12L;
			z12L = b12 * warmInL - a12 * s1L;
			const float s2L = b20 * s1L + z21L;
			z21L = b21 * s1L - a21 * s2L + z22L;
			z22L = b22 * s1L - a22 * s2L;

			const float s1R = b10 * warmInR + z11R;
			z11R = b11 * warmInR - a11 * s1R + z12R;
			z12R = b12 * warmInR - a12 * s1R;
			const float s2R = b20 * s1R + z21R;
			z21R = b21 * s1R - a21 * s2R + z22R;
			z22R = b22 * s1R - a22 * s2R;

			if (useWarmLpf)
			{
				yL = std::tanh(s2L * 1.32f) * 0.90f;
				yR = std::tanh(s2R * 1.32f) * 0.90f;
			}

			// Always advance Mono Speaker filter (280Hz HPF + 950Hz Q=1.10 BPF + 2.9kHz Q=0.78 LPF)
			const float monoSum = (yL + yR) * 0.50f;
			mHpLp += mHpAlpha * (monoSum - mHpLp);
			const float cabHp = monoSum - mHpLp;
			const float boxMid = mbpB0 * cabHp + mbpZ1;
			mbpZ1 = -mbpA1 * boxMid + mbpZ2;
			mbpZ2 = mbpB2 * cabHp - mbpA2 * boxMid;
			const float cabMix = cabHp + 0.95f * boxMid;
			const float coneOut = mcB0 * cabMix + mcZ1;
			mcZ1 = mcB1 * cabMix - mcA1 * coneOut + mcZ2;
			mcZ2 = mcB2 * cabMix - mcA2 * coneOut;

			if (useMono)
			{
				const float spk = std::tanh(coneOut * 1.05f) * 0.78f;
				yL = spk;
				yR = spk;
			}

			// Smooth soft-knee clipper above 0.90 (-0.9 dBFS)
			yL = softClip(yL);
			yR = softClip(yR);

			if (fadePos < kFadeSamples)
			{
				const float g = static_cast<float>(fadePos + 1) / static_cast<float>(kFadeSamples);
				yL *= g;
				yR *= g;
				++fadePos;
			}

			lastL = yL;
			lastR = yR;

			const int16_t oL = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(yL * 32767.0f)), -32768, 32767));
			const int16_t oR = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(yR * 32767.0f)), -32768, 32767));
			out[i * 2] = oL;
			out[i * 2 + 1] = oR;
			const int aL = (oL < 0) ? -static_cast<int>(oL) : static_cast<int>(oL);
			const int aR = (oR < 0) ? -static_cast<int>(oR) : static_cast<int>(oR);
			const int pk = (aL > aR) ? aL : aR;
			if (pk > cbOutPeak) cbOutPeak = pk;

			frac += step;
			const uint32_t adv = static_cast<uint32_t>(frac);
			if (adv > 0u)
			{
				frac -= static_cast<double>(adv);
				const uint32_t safeAdv = std::min(adv, avail);
				r += safeAdv;
				avail -= safeAdv;
			}
		}
		else
		{
			if (!self->wasUnderrun)
				self->diagUnderrunCount.fetch_add(1, std::memory_order_relaxed);
			self->wasUnderrun = true;
			lastL *= 0.94f;
			lastR *= 0.94f;
			prevOutL = lastL;
			prevOutR = lastR;
			out[i * 2] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(lastL * 32767.0f)), -32768, 32767));
			out[i * 2 + 1] = static_cast<int16_t>(std::clamp(static_cast<int>(std::lrintf(lastR * 32767.0f)), -32768, 32767));
		}
	}

	self->readIdx.store(r, std::memory_order_release);
	self->fracPos = frac;
	self->dcPrevInL = prevInL;
	self->dcPrevInR = prevInR;
	self->dcPrevOutL = prevOutL;
	self->dcPrevOutR = prevOutR;
	self->preSubLpL = pSubL;
	self->preSubLpR = pSubR;
	self->preBassLpL = pBassL;
	self->preBassLpR = pBassR;
	self->shelfStateL = shL;
	self->shelfStateR = shR;
	self->lpf1Z1L = z11L; self->lpf1Z2L = z12L; self->lpf1Z1R = z11R; self->lpf1Z2R = z12R;
	self->lpf2Z1L = z21L; self->lpf2Z2L = z22L; self->lpf2Z1R = z21R; self->lpf2Z2R = z22R;
	self->monoHpfLpState = mHpLp;
	self->monoBpZ1 = mbpZ1; self->monoBpZ2 = mbpZ2;
	self->monoConeZ1 = mcZ1; self->monoConeZ2 = mcZ2;
	self->lastOutL = lastL;
	self->lastOutR = lastR;
	self->fadeInPos = fadePos;
	self->diagOutPeak.store(cbOutPeak, std::memory_order_relaxed);

	return AAUDIO_CALLBACK_RESULT_CONTINUE;
}

void AndroidSound::ErrorCallback(AAudioStream*, void* userData, aaudio_result_t error)
{
	auto* self = static_cast<AndroidSound*>(userData);
	__android_log_print(ANDROID_LOG_ERROR, "Quasi88Sound", "AAudio error callback: %d", error);
	if (self)
		self->needRestart.store(true, std::memory_order_release);
}

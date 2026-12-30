#include "AndroidDraw.h"
#include <algorithm>
#include <cstring>

AndroidDraw::AndroidDraw()
	: width(640), height(400), frameSeq(0)
{
	rgbaBuffer.assign(static_cast<size_t>(width) * height * 4, 0);
}

void AndroidDraw::SubmitFrame(const void* data, int w, int h, int bpp)
{
	if (!data || w <= 0 || h <= 0)
		return;

	std::lock_guard<std::mutex> lock(frameMutex);
	width = w;
	height = h;
	const size_t pixelCount = static_cast<size_t>(w) * static_cast<size_t>(h);
	rgbaBuffer.resize(pixelCount * 4);

	if (bpp == 32)
	{
		// QUASI88 32bpp little-endian: byte[0]=b, byte[1]=g, byte[2]=r, byte[3]=e
		const auto* src = static_cast<const uint8_t*>(data);
		uint8_t* dst = rgbaBuffer.data();
		for (size_t i = 0; i < pixelCount; ++i)
		{
			dst[i * 4 + 0] = src[i * 4 + 2];
			dst[i * 4 + 1] = src[i * 4 + 1];
			dst[i * 4 + 2] = src[i * 4 + 0];
			dst[i * 4 + 3] = 255;
		}
	}
	else if (bpp == 16)
	{
		const auto* src = static_cast<const uint16_t*>(data);
		uint8_t* dst = rgbaBuffer.data();
		for (size_t i = 0; i < pixelCount; ++i)
		{
			uint16_t p = src[i];
			uint8_t r = static_cast<uint8_t>((p >> 11) & 0x1f);
			uint8_t g = static_cast<uint8_t>((p >> 5) & 0x3f);
			uint8_t b = static_cast<uint8_t>(p & 0x1f);
			dst[i * 4 + 0] = static_cast<uint8_t>((r << 3) | (r >> 2));
			dst[i * 4 + 1] = static_cast<uint8_t>((g << 2) | (g >> 4));
			dst[i * 4 + 2] = static_cast<uint8_t>((b << 3) | (b >> 2));
			dst[i * 4 + 3] = 255;
		}
	}

	frameSeq++;
}

bool AndroidDraw::CopyLatestFrame(std::vector<uint8_t>& outRgba, int& outW, int& outH, uint64_t& lastSeq)
{
	std::lock_guard<std::mutex> lock(frameMutex);
	if (frameSeq == lastSeq || rgbaBuffer.empty())
		return false;

	outW = width;
	outH = height;
	outRgba = rgbaBuffer;
	lastSeq = frameSeq;
	return true;
}

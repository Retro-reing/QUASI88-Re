#pragma once

#include <cstdint>
#include <mutex>
#include <vector>

class AndroidDraw
{
public:
	AndroidDraw();
	~AndroidDraw() = default;

	void SubmitFrame(const void* data, int w, int h, int bpp);
	bool CopyLatestFrame(std::vector<uint8_t>& outRgba, int& outW, int& outH, uint64_t& lastSeq);

private:
	std::mutex frameMutex;
	std::vector<uint8_t> rgbaBuffer;
	int width;
	int height;
	uint64_t frameSeq;
};

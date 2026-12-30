// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
#pragma once

#include <cstdint>

#ifdef __cplusplus
extern "C" {
#endif

// Control bridge between AndroidCore and the clean ymfm (BSD-3-Clause) sound engine.
void q88_ymfm_set_audio_scale(int scale);
void q88_ymfm_sync_before_clock_change(void);
void q88_ymfm_set_output_callback(void (*cb)(const int16_t* stereo, int frames));
int  q88_ymfm_load_adpcm_rom(const char* romDir);
int  q88_ymfm_has_rhythm_rom(void);
// Bits 0..5: loaded 2608_*.wav channels (BD/SD/TOP/HH/TOM/RIM); bit 8: binary ADPCM-A ROM loaded.
int  q88_ymfm_get_rhythm_status(void);
void q88_ymfm_set_sink_enabled(int enabled);

typedef struct Q88YmfmDiag {
	int chipType; // 0=none, 1=YM2203, 2=YM2608
	uint32_t regWrLo;
	uint32_t regWrHi;
	uint32_t keyOnCnt;
	uint32_t beepWrCnt;
	int peakSample;
} Q88YmfmDiag;

void q88_ymfm_consume_diag(Q88YmfmDiag* out);

#ifdef __cplusplus
}
#endif

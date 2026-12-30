// Copyright (c) 2026 Retro-reing <retro@nextwired.com>
// Headless Android OSD implementation for QUASI88 0.7.4 (zero SDL/GTK/X11/Q8TK/icooon-mono).

#include "AndroidCore.h"

#include <chrono>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <vector>

extern "C" {
#include "quasi88.h"
#include "graph.h"
#include "event.h"
#include "wait.h"
#include "screen.h"
#include "screen-common.h"
#include "q8tk.h"
#include "toolbar.h"
#include "statusbar.h"
#include "snapshot.h"
#include "menu-screen.h"
#include "getconf.h"
#include "alarm.h"
#include "menu.h"
#include "pause.h"
#include "monitor.h"
#include "suspend.h"
}

namespace {

constexpr int kScreenW = 640;
constexpr int kScreenH = 400;
constexpr int kSpecMaxH = 480; // Matches screen_size_tbl[SCREEN_SIZE_FULL].h (400 + 64 toolbar + 16 statusbar)

std::vector<uint32_t> g_framebuffer;
T_GRAPH_SPEC g_graph_spec;
T_GRAPH_INFO g_graph_info;

void graph_draw_noop(void) {}

} // namespace

extern "C" {

// ---- graph.h (32bpp ARGB/BGRA -> AndroidDraw RGBA) ----

const T_GRAPH_SPEC* graph_init(void)
{
	std::memset(&g_graph_spec, 0, sizeof(g_graph_spec));
	g_graph_spec.window_max_width = kScreenW;
	g_graph_spec.window_max_height = kSpecMaxH;
	g_graph_spec.fullscreen_max_width = kScreenW;
	g_graph_spec.fullscreen_max_height = kSpecMaxH;
	g_graph_spec.touchkey_window = FALSE;
	g_graph_spec.touchkey_fullscreen = FALSE;
	g_graph_spec.touchkey_notify = nullptr;
	g_graph_spec.forbid_half = TRUE;
	return &g_graph_spec;
}

const T_GRAPH_INFO* graph_setup(int width, int height, int fullscreen, double aspect)
{
	(void)fullscreen;
	(void)aspect;
	const int w = (width > 0) ? width : kScreenW;
	const int h = (height > 0) ? height : kScreenH;

	g_framebuffer.assign(static_cast<size_t>(w) * static_cast<size_t>(h), 0xFF000000u);

	std::memset(&g_graph_info, 0, sizeof(g_graph_info));
	g_graph_info.fullscreen = FALSE;
	g_graph_info.width = w;
	g_graph_info.height = h;
	g_graph_info.byte_per_pixel = 4;
	g_graph_info.byte_per_line = w * 4;
	g_graph_info.buffer = g_framebuffer.data();
	g_graph_info.nr_color = 256;
	g_graph_info.write_only = FALSE;
	g_graph_info.broken_mouse = FALSE;
	g_graph_info.draw_start = graph_draw_noop;
	g_graph_info.draw_finish = graph_draw_noop;
	g_graph_info.dont_frameskip = nullptr;
	return &g_graph_info;
}

void graph_exit(void)
{
	g_framebuffer.clear();
}

void graph_add_color(const PC88_PALETTE_T color[], int nr_color, unsigned long pixel[])
{
	for (int i = 0; i < nr_color; ++i)
	{
		// Match AndroidDraw 32bpp little-endian layout (B, G, R, A)
		const uint32_t r = static_cast<uint32_t>(color[i].red);
		const uint32_t g = static_cast<uint32_t>(color[i].green);
		const uint32_t b = static_cast<uint32_t>(color[i].blue);
		pixel[i] = 0xFF000000u | (r << 16) | (g << 8) | b;
	}
}

void graph_remove_color(int nr_pixel, unsigned long pixel[])
{
	(void)nr_pixel;
	(void)pixel;
}

void graph_update(int nr_rect, T_GRAPH_RECT rect[])
{
	(void)nr_rect;
	(void)rect;
	if (!g_framebuffer.empty())
	{
		AndroidCore::Instance().SubmitFrame(
			g_framebuffer.data(), g_graph_info.width, g_graph_info.height, 32);
	}
}

void graph_set_window_title(const char* title) { (void)title; }
void graph_set_attribute(int mouse_show, int grab, int keyrepeat_on, int* result_show, int* result_grab) {
	(void)mouse_show; (void)grab; (void)keyrepeat_on;
	if (result_show) *result_show = FALSE;
	if (result_grab) *result_grab = FALSE;
}
void graph_get_touchkey_pos(int* x, int* y) { if (x) *x = 0; if (y) *y = 0; }
void graph_set_keyrepeat(int on) { (void)on; }

// ---- event.h (input pulled from AndroidCore queue) ----

void event_init(void) {}
void event_exit(void) {}
void event_switch(void) {}
void event_update(void)
{
	AndroidCore::Instance().FlushInputsLocked();
}
int  event_keylayout_change(void) { return FALSE; }
void event_keylayout_revert(void) {}
void event_get_mouse_pos(int* x, int* y)
{
	if (x) *x = kScreenW / 2;
	if (y) *y = kScreenH / 2;
}
int  event_get_joystick_num(void) { return 1; }

// ---- wait.h (pacing owned by AndroidCore::EmulationThreadMain) ----

int  wait_vsync_init(void) { return TRUE; }
void wait_vsync_exit(void) {}
void wait_vsync_setup(long vsync_cycle_us, int do_sleep) { (void)vsync_cycle_us; (void)do_sleep; }
int  wait_vsync_update(void) { return WAIT_JUST; }

void wait_get_current_time(union wait_time* t)
{
	if (!t) return;
	auto now = std::chrono::steady_clock::now().time_since_epoch();
	uint64_t ms = static_cast<uint64_t>(
		std::chrono::duration_cast<std::chrono::milliseconds>(now).count());
	std::memset(t, 0, sizeof(*t));
	std::memcpy(t->c, &ms, sizeof(ms) < sizeof(t->c) ? sizeof(ms) : sizeof(t->c));
}

int wait_calc_elasped_time_ms(const union wait_time* got_time)
{
	if (!got_time) return 0;
	uint64_t prev = 0;
	std::memcpy(&prev, got_time->c, sizeof(prev) < sizeof(got_time->c) ? sizeof(prev) : sizeof(got_time->c));
	auto now = std::chrono::steady_clock::now().time_since_epoch();
	uint64_t cur = static_cast<uint64_t>(
		std::chrono::duration_cast<std::chrono::milliseconds>(now).count());
	return (cur >= prev) ? static_cast<int>(cur - prev) : 0;
}

// ---- FDD access lamp hook called from fdc.c ----

void android_on_fdd_access(int drv)
{
	AndroidCore::Instance().OnFddAccess(drv);
}

// ---- Minimal no-op stubs for removed desktop UI/menu/toolbar/statusbar/q8tk ----

T_Q8GR_TVRAM q8gr_tvram[2][Q8GR_TVRAM_H][Q8GR_TVRAM_W];
int q8gr_tvram_flip = 0;
int q8gr_tvram_global_attr_now = 0;
int q8gr_tvram_global_attr_old = 0;

void q8tk_init(void) {}
void q8tk_exit(void) {}
void q8tk_one_frame(void) {}
void q8tk_event_quit(void) {}
void q8tk_event_mouse_moved(int, int) {}
void q8tk_event_mouse_on(int) {}
void q8tk_event_mouse_off(int) {}
void q8tk_event_key_on(int) {}
void q8tk_event_key_off(int) {}
int  q8tk_get_kanjicode(void) { return Q8TK_KANJI_UTF8; }
void q8tk_set_cursor(int) {}
void q8gr_draw_mouse(int, int) {}
void q8gr_clear_focus_screen(void) {}
void q8gr_set_cursor_exist(int) {}

int toolbar_height = 0;
void toolbar_init(void) {}
void toolbar_exit(void) {}
void toolbar_setup(void) {}
void toolbar_controll(int) {}
void toolbar_draw(void) {}
void toolbar_click(int, int) {}

int statusbar_height = 0;
void statusbar_init(void) {}
void statusbar_exit(void) {}
void statusbar_update(void) {}
void statusbar_setup(void) {}
void statusbar_message(int, const char*, const char*) {}
void statusbar_message_cyclic(int, const char* (*)(void)) {}
void statusbar_image_name(void) {}
void statusbar_enlarge(int) {}

void screen_snapshot_init(void) {}
void screen_snapshot_exit(void) {}
int  screen_snapshot_save(void) { return FALSE; }
int  waveout_save_start(void) { return FALSE; }
void waveout_save_stop(void) {}

void menu_screen_init(void) {}
void menu_screen_exit(void) {}

// Removed desktop modules: menu, alarm, pause, monitor, control, getconf
int menu_lang = 0;
int menu_thema = 0;
int menu_swapdrv = FALSE;
int menu_footer_exclude = FALSE;
void menu_init(void) {}
void menu_main(void) {}
int  menu_get_lang(void) { return 0; }
void menu_set_lang(int) {}
void menu_sound_restart(int) {}
T_CONFIG_IMAGE config_image = {};
char file_snap[QUASI88_MAX_FILENAME] = "";
char file_wav[QUASI88_MAX_FILENAME] = "";
T_RESET_CFG reset_req = { 0 };

void alarm_init(void) {}
void alarm_exit(void) {}
void alarm_reset(void) {}
void alarm_update(void) {}
void alarm_add(void*, void*, void (*)(void*, void*), int, int) {}
void alarm_remove(void*) {}
int  alarm_is_lock(void) { return FALSE; }

void q8tk_event_touch_start(void) {}
void q8tk_event_touch_stop(void) {}
void menu_cursor_on(void) {}
void menu_cursor_off(void) {}
void menu_status(void) {}

int  stateload_system(void) { return TRUE; }
int  statesave_system(void) { return TRUE; }

void quasi88_get_reset_cfg(T_RESET_CFG* cfg) { if (cfg) std::memset(cfg, 0, sizeof(*cfg)); }
void quasi88_reset(const T_RESET_CFG*) {}
int  quasi88_cfg_now_no_wait(void) { return 0; }
void quasi88_cfg_set_no_wait(int) {}
int  quasi88_cfg_now_wait_rate(void) { return 100; }
void quasi88_cfg_set_wait_rate(int) {}
void quasi88_disk_image_next(int) {}
void quasi88_disk_image_prev(int) {}
void quasi88_disk_image_select(int, int) {}
void quasi88_disk_image_empty(int) {}
int  quasi88_screen_snapshot(void) { return 0; }
int  quasi88_waveout(int) { return 0; }
void quasi88_sound_restart(int) {}
void pause_init(void) {}
void pause_main(void) {}
void pause_event_focus_in_when_pause(void) {}
void pause_event_focus_out_when_exec(void) {}
void monitor_init(void) {}
void monitor_main(void) {}
void quasi88_set_memu_callback(void (*)(int)) {}
void set_signal(void) {}
int  status_message_at_startup_done = 1;
void status_message_default(int, const char*) {}

// Minimal profiler stubs
void profiler_init(void) {}
void profiler_exit(void) {}
void profiler_lapse(int) {}
void debuglog_init(void) {}
void debuglog_exit(void) {}
void debuglog_sync(void) {}

// Reset/config globals
int stateload_serial(int) { return FALSE; }
int statesave_serial(int) { return FALSE; }
int getconf_save_option(void) { return FALSE; }
int config_init(int, char**, const T_CONFIG_TABLE*, void (*)(FILE*), FILE* (*)(void)) { return TRUE; }
void config_exit(void) {}

// Removed screen-32bpp menu/tool/stat functions are actually compiled inside screen-32bpp.c.
static const unsigned char g_empty_bmp[16] = { 0 };
const unsigned char *bitmap_table[16] = {
	g_empty_bmp, g_empty_bmp, g_empty_bmp, g_empty_bmp,
	g_empty_bmp, g_empty_bmp, g_empty_bmp, g_empty_bmp,
	g_empty_bmp, g_empty_bmp, g_empty_bmp, g_empty_bmp,
	g_empty_bmp, g_empty_bmp, g_empty_bmp, g_empty_bmp
};

} // extern "C"

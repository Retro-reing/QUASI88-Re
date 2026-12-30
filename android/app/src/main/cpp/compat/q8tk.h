// Minimal headless compat stub for removed Q8TK GUI
#ifndef COMPAT_Q8TK_H
#define COMPAT_Q8TK_H

#define Q8TK_KANJI_ANK  0
#define Q8TK_KANJI_EUC  1
#define Q8TK_KANJI_SJIS 2
#define Q8TK_KANJI_UTF8 3

#define Q8GR_TVRAM_W 80
#define Q8GR_TVRAM_H 30
#define Q8GR_TVRAM_USER_X 0
#define Q8GR_TVRAM_USER_Y 4
#define Q8GR_TVRAM_USER_W 80
#define Q8GR_TVRAM_USER_H 25
#define Q8GR_TVRAM_TOOL_X 0
#define Q8GR_TVRAM_TOOL_Y 0
#define Q8GR_TVRAM_TOOL_W 80
#define Q8GR_TVRAM_TOOL_H 4
#define Q8GR_TVRAM_STAT_X 0
#define Q8GR_TVRAM_STAT_Y 29
#define Q8GR_TVRAM_STAT_W 80
#define Q8GR_TVRAM_STAT_H 1
#define Q8GR_PALETTE_BLACK      0
#define Q8GR_PALETTE_WHITE      1
#define Q8GR_PALETTE_RED        2
#define Q8GR_PALETTE_GREEN      3
#define Q8GR_PALETTE_FOREGROUND 4
#define Q8GR_PALETTE_BACKGROUND 5
#define Q8GR_PALETTE_LIGHT      6
#define Q8GR_PALETTE_SHADOW     7
#define Q8GR_PALETTE_FONT_FG    8
#define Q8GR_PALETTE_FONT_BG    9
#define Q8GR_PALETTE_SCALE_SLD  10
#define Q8GR_PALETTE_SCALE_BAR  11
#define Q8GR_PALETTE_SIZE       12

#define FONT_ANK   0
#define FONT_QUART 1
#define FONT_HALF  2
#define FONT_KNJ1L 3
#define FONT_KNJ1R 4
#define FONT_KNJ2L 5
#define FONT_KNJ2R 6
#define FONT_KNJXL 7
#define FONT_KNJXR 8
#define FONT_BMP   9

#define BITMAP_DATA_MAX_OF_BIT 12
extern const unsigned char *bitmap_table[16];

extern int menu_thema;

#define MENU_COLOR_CLASSIC_FOREGROUND 0x000000
#define MENU_COLOR_CLASSIC_BACKGROUND 0xd6d3ce
#define MENU_COLOR_CLASSIC_LIGHT      0xffffff
#define MENU_COLOR_CLASSIC_SHADOW     0x808080
#define MENU_COLOR_CLASSIC_FONT_FG    0x000000
#define MENU_COLOR_CLASSIC_FONT_BG    0xffffff
#define MENU_COLOR_CLASSIC_SCALE_SLD  0x000000
#define MENU_COLOR_CLASSIC_SCALE_BAR  0xc0c0c0

#define MENU_COLOR_LIGHT_FOREGROUND   0x1e293b
#define MENU_COLOR_LIGHT_BACKGROUND   0xf1f5f9
#define MENU_COLOR_LIGHT_LIGHT        0xffffff
#define MENU_COLOR_LIGHT_SHADOW       0x94a3b8
#define MENU_COLOR_LIGHT_FONT_FG      0x0f172a
#define MENU_COLOR_LIGHT_FONT_BG      0xffffff
#define MENU_COLOR_LIGHT_SCALE_SLD    0x2563eb
#define MENU_COLOR_LIGHT_SCALE_BAR    0xcbd5e1

#define MENU_COLOR_DARK_FOREGROUND    0xe2e8f0
#define MENU_COLOR_DARK_BACKGROUND    0x1e293b
#define MENU_COLOR_DARK_LIGHT         0x475569
#define MENU_COLOR_DARK_SHADOW        0x0f172a
#define MENU_COLOR_DARK_FONT_FG       0xf8fafc
#define MENU_COLOR_DARK_FONT_BG       0x0f172a
#define MENU_COLOR_DARK_SCALE_SLD     0x60a5fa
#define MENU_COLOR_DARK_SCALE_BAR     0x334155

typedef struct {
    int font_type;
    int addr;
    int foreground;
    int background;
    int reverse;
    int underline;
    int mouse;
} T_Q8GR_TVRAM;

extern T_Q8GR_TVRAM q8gr_tvram[2][Q8GR_TVRAM_H][Q8GR_TVRAM_W];
extern int q8gr_tvram_flip;
extern int q8gr_tvram_global_attr_now;
extern int q8gr_tvram_global_attr_old;

void q8tk_init(void);
void q8tk_exit(void);
void q8tk_one_frame(void);
void q8tk_event_quit(void);
void q8tk_event_mouse_moved(int x, int y);
void q8tk_event_mouse_on(int code);
void q8tk_event_mouse_off(int code);
void q8tk_event_key_on(int code);
void q8tk_event_key_off(int code);
int  q8tk_get_kanjicode(void);
void q8tk_set_cursor(int enable);
void q8gr_draw_mouse(int x, int y);
void q8gr_clear_focus_screen(void);
void q8gr_set_cursor_exist(int exist);

#endif

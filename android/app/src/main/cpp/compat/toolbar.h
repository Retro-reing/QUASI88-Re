// Minimal headless compat stub for removed toolbar
#ifndef COMPAT_TOOLBAR_H
#define COMPAT_TOOLBAR_H

#define CTRL_MODE_EXEC              0
#define CTRL_MODE_MONITOR           1
#define CTRL_MODE_MENU_PAUSE        2
#define CTRL_MODE_MENU_ASKRESET     3
#define CTRL_MODE_MENU_ASKSPEEDUP   4
#define CTRL_MODE_MENU_ASKOPENFILE  5
#define CTRL_MODE_MENU_ASKSELECTDISK 6
#define CTRL_MODE_MENU_ASKSTATEFILE 7
#define CTRL_MODE_MENU_ASKQUIT      8
#define CTRL_MODE_MENU_FULLMENU     9
#define CTRL_SETUP_FULLSCREEN       10
#define CTRL_SETUP_KEYBOARD         11
#define CTRL_CHG_PCG                12
#define CTRL_CHG_FRAMERATE          13
#define CTRL_CHG_FDCWAIT            14
#define CTRL_CHG_DRIVE              15
#define CTRL_CHG_NOWAIT             16
#define CTRL_CHG_WAITRATE           17
#define CTRL_CHG_SOUND              18
#define CTRL_CHG_VOLUME             19
#define CTRL_CHG_CPUSPEED           20
#define CTRL_CHG_MOUSESTAT          21
#define CTRL_CHG_SCREENSIZE         22
#define CTRL_CHG_FULLSCREEN         23
#define CTRL_CHG_SUBCPU             24
#define CTRL_CHG_ROMAJI             25
#define CTRL_CHG_KEYCONF            26
#define CTRL_CHG_MOUSE              27
#define CTRL_CHG_TENKEY             28
#define CTRL_CHG_NUMLOCK            29
#define CTRL_CHG_INTERLACE          30
#define CTRL_CHG_MONITOR            31
#define CTRL_CHG_HALFINTERP         32
#define CTRL_CHG_CURSOR             33
#define CTRL_CHG_TOOLBAR            34
#define CTRL_CHG_STATUSBAR          35
#define CTRL_CHG_BASIC              36
#define CTRL_CHG_CLOCK              37
#define CTRL_CHG_BOOT               38
#define CTRL_CHG_DIPSW              39
#define CTRL_CHG_MEMWAIT            40
#define CTRL_CHG_VRAM               41
#define CTRL_CHG_DISK_IMAGE         42
#define CTRL_CHG_TAPE_LOAD          43
#define CTRL_CHG_TAPE_SAVE          44

extern int show_toolbar;
extern int toolbar_height;

void toolbar_init(void);
void toolbar_exit(void);
void toolbar_setup(void);
void toolbar_controll(int code);
void toolbar_draw(void);
void toolbar_click(int x, int y);

#endif

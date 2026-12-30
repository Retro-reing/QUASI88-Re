// Minimal headless compat stub for removed statusbar
#ifndef COMPAT_STATUSBAR_H
#define COMPAT_STATUSBAR_H

#define STATUS_INFO 1
#define STATUS_WARN 2
#define STATUS_ERR  3

extern int show_statusbar;
extern int statusbar_height;

void statusbar_init(void);
void statusbar_exit(void);
void statusbar_update(void);
void statusbar_setup(void);
void statusbar_message(int timeout, const char *ascii, const char *japanese);
void statusbar_message_cyclic(int timeout, const char *(*func)(void));
void statusbar_image_name(void);
void statusbar_enlarge(int enlarge);

#endif

// Minimal headless compat stub for removed snapshot module
#ifndef COMPAT_SNAPSHOT_H
#define COMPAT_SNAPSHOT_H

void screen_snapshot_init(void);
void screen_snapshot_exit(void);
int  screen_snapshot_save(void);
int  waveout_save_start(void);
void waveout_save_stop(void);
void filename_init_snap(int synchronize);
void filename_init_wav(int synchronize);

#endif

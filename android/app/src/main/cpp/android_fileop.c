/* Copyright (c) 2026 Retro-reing <retro@nextwired.com>
 * Clean POSIX/Android implementation of QUASI88's file-op.h (zero q8tk/menu deps).
 */
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <sys/types.h>
#include <dirent.h>
#include <unistd.h>
#include <strings.h>
#include <errno.h>

#include "quasi88.h"
#include "initval.h"
#include "file-op.h"

struct OSD_FILE_STRUCT {
    FILE *fp;
    int type;
    char mode[8];
    char path[OSD_MAX_FILENAME];
};

struct T_DIR_INFO_STRUCT {
    DIR *dp;
    T_DIR_ENTRY entry;
    char name[OSD_MAX_FILENAME];
    char str[OSD_MAX_FILENAME];
};

static char g_dir_cwd[OSD_MAX_FILENAME] = "";
static char g_dir_rom[OSD_MAX_FILENAME] = "";
static char g_dir_disk[OSD_MAX_FILENAME] = "";
static char g_dir_tape[OSD_MAX_FILENAME] = "";
static char g_dir_snap[OSD_MAX_FILENAME] = "";
static char g_dir_state[OSD_MAX_FILENAME] = "";
static char g_dir_gcfg[OSD_MAX_FILENAME] = "";
static char g_dir_lcfg[OSD_MAX_FILENAME] = "";

static char g_file_state[OSD_MAX_FILENAME] = "";
static char g_file_tape[2][OSD_MAX_FILENAME] = { "", "" };
static char g_file_sio[2][OSD_MAX_FILENAME] = { "", "" };
static char g_file_prn[OSD_MAX_FILENAME] = "";
static char g_file_disk[2][OSD_MAX_FILENAME] = { "", "" };

static void set_str(char *dst, size_t dst_sz, const char *src) {
    if (!dst || dst_sz == 0) return;
    if (!src) { dst[0] = '\0'; return; }
    strncpy(dst, src, dst_sz - 1);
    dst[dst_sz - 1] = '\0';
}

const char *osd_dir_cwd(void)  { return g_dir_cwd; }
const char *osd_dir_rom(void)  { return g_dir_rom; }
const char *osd_dir_disk(void) { return g_dir_disk; }
const char *osd_dir_tape(void) { return g_dir_tape; }
const char *osd_dir_snap(void) { return g_dir_snap; }
const char *osd_dir_state(void){ return g_dir_state; }
const char *osd_dir_gcfg(void) { return g_dir_gcfg[0] ? g_dir_gcfg : NULL; }
const char *osd_dir_lcfg(void) { return g_dir_lcfg[0] ? g_dir_lcfg : NULL; }

int osd_set_dir_cwd(const char *d)  { set_str(g_dir_cwd, sizeof(g_dir_cwd), d); return TRUE; }
int osd_set_dir_rom(const char *d)  { set_str(g_dir_rom, sizeof(g_dir_rom), d); return TRUE; }
int osd_set_dir_disk(const char *d) { set_str(g_dir_disk, sizeof(g_dir_disk), d); return TRUE; }
int osd_set_dir_tape(const char *d) { set_str(g_dir_tape, sizeof(g_dir_tape), d); return TRUE; }
int osd_set_dir_snap(const char *d) { set_str(g_dir_snap, sizeof(g_dir_snap), d); return TRUE; }
int osd_set_dir_state(const char *d){ set_str(g_dir_state, sizeof(g_dir_state), d); return TRUE; }
int osd_set_dir_gcfg(const char *d) { set_str(g_dir_gcfg, sizeof(g_dir_gcfg), d); return TRUE; }
int osd_set_dir_lcfg(const char *d) { set_str(g_dir_lcfg, sizeof(g_dir_lcfg), d); return TRUE; }

int osd_file_config_init(void) { return TRUE; }
void osd_file_config_exit(void) {}

int osd_kanji_code(void) { return 3; /* UTF-8 */ }

void osd_set_image_filename(int type, const char *filename) {
    (void)type; (void)filename;
}

int osd_file_stat(const char *filename) {
    struct stat st;
    if (!filename || !filename[0]) return FILE_STAT_NOEXIST;
    if (stat(filename, &st) != 0) return FILE_STAT_NOEXIST;
    if (S_ISDIR(st.st_mode)) return FILE_STAT_DIR;
    return FILE_STAT_FILE;
}

/* Case-insensitive fallback lookup inside a directory for Android POSIX FS */
static FILE *fopen_case_insensitive(const char *path, const char *mode) {
    FILE *fp = fopen(path, mode);
    if (fp) return fp;
    if (!strchr(mode, 'r') || strchr(mode, 'w')) return NULL;

    const char *slash = strrchr(path, '/');
    if (!slash) return NULL;
    char dir[OSD_MAX_FILENAME];
    size_t dlen = (size_t)(slash - path);
    if (dlen == 0) {
        strcpy(dir, "/");
    } else if (dlen < sizeof(dir)) {
        memcpy(dir, path, dlen);
        dir[dlen] = '\0';
    } else {
        return NULL;
    }
    const char *base = slash + 1;
    DIR *dp = opendir(dir);
    if (!dp) return NULL;
    struct dirent *ent;
    while ((ent = readdir(dp)) != NULL) {
        if (strcasecmp(ent->d_name, base) == 0) {
            char resolved[OSD_MAX_FILENAME];
            snprintf(resolved, sizeof(resolved), "%s/%s", dir, ent->d_name);
            closedir(dp);
            return fopen(resolved, mode);
        }
    }
    closedir(dp);
    return NULL;
}

OSD_FILE *osd_fopen(int type, const char *path, const char *mode) {
    if (!path || !path[0] || !mode) return NULL;
    FILE *fp = fopen_case_insensitive(path, mode);
    if (!fp) return NULL;
    OSD_FILE *of = (OSD_FILE *)calloc(1, sizeof(OSD_FILE));
    if (!of) {
        fclose(fp);
        return NULL;
    }
    of->fp = fp;
    of->type = type;
    set_str(of->mode, sizeof(of->mode), mode);
    set_str(of->path, sizeof(of->path), path);
    return of;
}

int osd_fclose(OSD_FILE *stream) {
    int r = 0;
    if (!stream) return 0;
    if (stream->fp) r = fclose(stream->fp);
    free(stream);
    return r;
}

int osd_fflush(OSD_FILE *stream) {
    if (!stream || !stream->fp) return 0;
    return fflush(stream->fp);
}

int osd_fseek(OSD_FILE *stream, long offset, int whence) {
    if (!stream || !stream->fp) return -1;
    return fseek(stream->fp, offset, whence);
}

long osd_ftell(OSD_FILE *stream) {
    if (!stream || !stream->fp) return -1;
    return ftell(stream->fp);
}

size_t osd_fread(void *ptr, size_t size, size_t nobj, OSD_FILE *stream) {
    if (!stream || !stream->fp) return 0;
    return fread(ptr, size, nobj, stream->fp);
}

size_t osd_fwrite(const void *ptr, size_t size, size_t nobj, OSD_FILE *stream) {
    if (!stream || !stream->fp) return 0;
    return fwrite(ptr, size, nobj, stream->fp);
}

int osd_fputc(int c, OSD_FILE *stream) {
    if (!stream || !stream->fp) return EOF;
    return fputc(c, stream->fp);
}

int osd_fgetc(OSD_FILE *stream) {
    if (!stream || !stream->fp) return EOF;
    return fgetc(stream->fp);
}

char *osd_fgets(char *str, int size, OSD_FILE *stream) {
    if (!stream || !stream->fp) return NULL;
    return fgets(str, size, stream->fp);
}

int osd_fputs(const char *str, OSD_FILE *stream) {
    if (!stream || !stream->fp) return EOF;
    return fputs(str, stream->fp);
}

int osd_feof(OSD_FILE *stream) {
    if (!stream || !stream->fp) return 1;
    return feof(stream->fp);
}

int osd_ferror(OSD_FILE *stream) {
    if (!stream || !stream->fp) return 1;
    return ferror(stream->fp);
}

int osd_file_size(const char *filename) {
    struct stat st;
    if (!filename || stat(filename, &st) != 0) return -1;
    return (int)st.st_size;
}

int osd_file_error(void) { return errno; }

int osd_file_cmp(OSD_FILE *fp1, OSD_FILE *fp2) {
    if (fp1 == fp2) return TRUE;
    if (!fp1 || !fp2) return FALSE;
    return (strcmp(fp1->path, fp2->path) == 0) ? TRUE : FALSE;
}

T_DIR_INFO *osd_opendir(const char *filename) {
    if (!filename || !filename[0]) return NULL;
    DIR *dp = opendir(filename);
    if (!dp) return NULL;
    T_DIR_INFO *info = (T_DIR_INFO *)calloc(1, sizeof(T_DIR_INFO));
    if (!info) {
        closedir(dp);
        return NULL;
    }
    info->dp = dp;
    return info;
}

T_DIR_ENTRY *osd_readdir(T_DIR_INFO *dirp) {
    if (!dirp || !dirp->dp) return NULL;
    struct dirent *ent = readdir(dirp->dp);
    if (!ent) return NULL;
    set_str(dirp->name, sizeof(dirp->name), ent->d_name);
    set_str(dirp->str, sizeof(dirp->str), ent->d_name);
    dirp->entry.type = (ent->d_type == DT_DIR) ? FILE_STAT_DIR : FILE_STAT_FILE;
    dirp->entry.name = dirp->name;
    dirp->entry.str  = dirp->str;
    return &dirp->entry;
}

void osd_closedir(T_DIR_INFO *dirp) {
    if (!dirp) return;
    if (dirp->dp) closedir(dirp->dp);
    free(dirp);
}

int osd_path_normalize(const char *path, char resolved_path[], int size) {
    if (!path || !resolved_path || size <= 0) return FALSE;
    set_str(resolved_path, (size_t)size, path);
    return TRUE;
}

int osd_path_split(const char *path, char dir[], char file[], int size) {
    if (!path || size <= 0) return FALSE;
    const char *slash = strrchr(path, '/');
    if (slash) {
        size_t dlen = (size_t)(slash - path);
        if (dlen >= (size_t)size) dlen = (size_t)size - 1;
        if (dir) {
            memcpy(dir, path, dlen);
            dir[dlen] = '\0';
        }
        if (file) set_str(file, (size_t)size, slash + 1);
    } else {
        if (dir) dir[0] = '\0';
        if (file) set_str(file, (size_t)size, path);
    }
    return TRUE;
}

int osd_path_join(const char *dir, const char *file, char path[], int size) {
    if (!file || !path || size <= 0) return FALSE;
    if (!dir || !dir[0]) {
        set_str(path, (size_t)size, file);
        return TRUE;
    }
    size_t dlen = strlen(dir);
    if (dlen > 0 && dir[dlen - 1] == '/') {
        snprintf(path, (size_t)size, "%s%s", dir, file);
    } else {
        snprintf(path, (size_t)size, "%s/%s", dir, file);
    }
    return TRUE;
}

int osd_mkdir(const char *dir) {
    if (!dir || !dir[0]) return FALSE;
    if (mkdir(dir, 0755) == 0 || errno == EEXIST) return TRUE;
    return FALSE;
}

int osd_file_copy(const char *src, const char *dst) {
    (void)src; (void)dst; return FALSE;
}

int osd_file_remove(const char *filename) {
    if (!filename) return FALSE;
    return (unlink(filename) == 0) ? TRUE : FALSE;
}

const char *osd_get_home_filename(const char *filename) {
    static char buf[OSD_MAX_FILENAME];
    osd_path_join(g_dir_cwd, filename, buf, sizeof(buf));
    return buf;
}

/* Unused serial filename placeholders */
char *file_sio[2]  = { g_file_sio[0],  g_file_sio[1] };

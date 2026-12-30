/* Copyright (c) 2026 Retro-reing <retro@nextwired.com>
 * Minimal Android config.h for clean headless QUASI88 0.7.4 core.
 */
#ifndef COMPAT_CONFIG_H
#define COMPAT_CONFIG_H

#ifndef LSB_FIRST
#define LSB_FIRST
#endif

#ifndef USE_SOUND
#define USE_SOUND
#endif

#ifndef SUPPORT_32BPP
#define SUPPORT_32BPP
#endif

#define INLINE static inline
#define HAVE_STRDUP 1
#define HAVE_STRING_H 1
#define HAVE_STDINT_H 1
#define HAVE_INTTYPES_H 1
#define HAVE_UNISTD_H 1

#endif

#ifndef PICTSUMU_PLATFORM_IO_H
#define PICTSUMU_PLATFORM_IO_H
#include <stdint.h>
#include <stdio.h>
#ifdef _WIN32
#include <wchar.h>
typedef wchar_t pictsumu_path_char;
#else
typedef char pictsumu_path_char;
#endif
typedef int (*pictsumu_cancel_fn)(void *context);
FILE *pictsumu_work_file(const pictsumu_path_char *directory);
FILE *pictsumu_duplicate_input(intptr_t handle);
FILE *pictsumu_duplicate_output(intptr_t handle);
int pictsumu_seek(FILE *file, uint64_t offset);
int pictsumu_set_length(FILE *file, uint64_t length);
#endif

#ifndef PICTSUMU_RENDERER_ANDROID_H
#define PICTSUMU_RENDERER_ANDROID_H

#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/* Callbacks are synchronous; UTF-16 text is borrowed only during the call.
 * Events: 0 progress, 1 warning, 2 log, 3 error. */
typedef void (*pictsumu_android_event_fn)(uint32_t kind, uint32_t row, uint32_t total,
                                          const uint16_t *text, size_t length, void *context);
typedef void (*pictsumu_android_thumbnail_result_fn)(uint64_t source_width, uint64_t source_height,
                                                     uint32_t width, uint32_t height, void *context);

typedef void (*pictsumu_android_text_bounds_result_fn)(int64_t left, int64_t top,
                                                       int64_t right, int64_t bottom, uint64_t line_height,
                                                       uint64_t last_base_line, const int32_t *line_starts,
                                                       const int64_t *line_ends, size_t line_count, void *context);

uint64_t pictsumu_android_cancel_create(void);
/* Recover abandoned stores; active or unrecognized stores are left untouched.
 * Returns 0 on success, 1 on I/O failure, 2 for invalid arguments, 3 on panic. */
int32_t pictsumu_android_recover_work(const char *directory);
int32_t pictsumu_android_cancel_request(uint64_t handle);
int32_t pictsumu_android_cancel_release(uint64_t handle);

/* Paths are NUL-terminated UTF-8 and remain valid until the call returns.
 * Status: 0 success, 1 processing failure, 2 invalid arguments, 3 panic,
 * 4 cancelled, 5 invalid or already-used handle. The caller releases the handle. */
int32_t pictsumu_android_render(const char *request, uint64_t handle,
                                pictsumu_android_event_fn event, void *context);
/* result is required and is called once after output publication on success. */
int32_t pictsumu_android_thumbnail(const char *request, uint64_t handle,
                                   pictsumu_android_event_fn event,
                                   pictsumu_android_thumbnail_result_fn result, void *context);

/* result is required and called once on successful measurement. */
int32_t pictsumu_android_text_bounds(const char *request, uint64_t handle,
                                    pictsumu_android_event_fn event,
                                    pictsumu_android_text_bounds_result_fn result, void *context);

#ifdef __cplusplus
}
#endif
#endif

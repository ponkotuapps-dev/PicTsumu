#include "platform_io.h"
#include <webp/decode.h>

typedef int (*row_sink)(void *, const uint8_t *, size_t);

/* Incremental input and callbacks keep ownership within this synchronous call.
 * libwebp may retain compressed data and whole-image working/output buffers. */
int pictsumu_webp_to_rows(intptr_t handle, uint32_t expected_width,
                           uint32_t expected_height, pictsumu_cancel_fn cancel,
                           void *context, row_sink sink, void *sink_context) {
    FILE *input = pictsumu_duplicate_input(handle);
    WebPIDecoder *decoder = NULL;
    int result = 1, delivered = 0;
    uint8_t buffer[16384];
    if (!input || pictsumu_seek(input, 0) != 0) goto done;
    decoder = WebPINewRGB(MODE_RGBA, NULL, 0, 0);
    if (!decoder) goto done;
    for (;;) {
        if (cancel && cancel(context)) { result = 5; goto done; }
        size_t count = fread(buffer, 1, sizeof(buffer), input);
        if (!count) goto done;
        VP8StatusCode status = WebPIAppend(decoder, buffer, count);
        if (status != VP8_STATUS_OK && status != VP8_STATUS_SUSPENDED) goto done;
        int last_y = 0, width = 0, height = 0, stride = 0;
        uint8_t *pixels = WebPIDecGetRGB(decoder, &last_y, &width, &height, &stride);
        if (pixels) {
            if (width != (int)expected_width || height != (int)expected_height ||
                stride < width * 4 || last_y < delivered || last_y > height) goto done;
            while (delivered < last_y) {
                if (cancel && cancel(context)) { result = 5; goto done; }
                if (sink(sink_context, pixels + (size_t)delivered * (size_t)stride,
                         (size_t)width * 4) != 0) goto done;
                ++delivered;
            }
        }
        if (status == VP8_STATUS_OK) {
            if (delivered == (int)expected_height) result = 0;
            goto done;
        }
    }
done:
    if (decoder) WebPIDelete(decoder);
    if (input) fclose(input);
    return result;
}

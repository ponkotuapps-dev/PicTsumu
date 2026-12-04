#include "platform_io.h"
#include <webp/encode.h>
#include <stdlib.h>

struct webp_output {
    WebPPicture picture;
    WebPConfig config;
    FILE *file;
    unsigned next_row;
    pictsumu_cancel_fn cancel;
    void *context;
};
static int write_bytes(const uint8_t *data, size_t len, const WebPPicture *picture) {
    struct webp_output *out = picture->custom_ptr;
    if (out->cancel && out->cancel(out->context)) return 0;
    return fwrite(data, 1, len, out->file) == len;
}
static int progress(int percent, const WebPPicture *picture) {
    (void)percent;
    struct webp_output *out = picture->custom_ptr;
    return !out->cancel || !out->cancel(out->context);
}
void pictsumu_webp_encoder_abort(struct webp_output *out) {
    if (!out) return;
    WebPPictureFree(&out->picture);
    if (out->file) fclose(out->file);
    free(out);
}
struct webp_output *pictsumu_webp_encoder_start(intptr_t fd, unsigned width, unsigned height,
                                                float quality, int lossless, pictsumu_cancel_fn cancel, void *context) {
    if (!width || !height || width > WEBP_MAX_DIMENSION || height > WEBP_MAX_DIMENSION || quality < 0 || quality > 100) return NULL;
    struct webp_output *out = calloc(1, sizeof(*out));
    if (!out) return NULL;
    if (!WebPPictureInit(&out->picture) || !WebPConfigInit(&out->config)) { free(out); return NULL; }
    out->file = pictsumu_duplicate_output(fd);
    out->picture.width = (int)width;
    out->picture.height = (int)height;
    out->picture.use_argb = 1;
    out->picture.writer = write_bytes;
    out->picture.progress_hook = progress;
    out->picture.custom_ptr = out;
    out->config.quality = quality;
    out->config.lossless = lossless;
    out->config.exact = 1;
    /* Lossy encoding may overlap filtering/analysis without changing quality.
       Keep the lossless encoder's existing memory/concurrency behaviour. */
    out->config.thread_level = !lossless;
    out->cancel = cancel;
    out->context = context;
    if (!out->file || !WebPValidateConfig(&out->config) || !WebPPictureAlloc(&out->picture)) {
        pictsumu_webp_encoder_abort(out); return NULL;
    }
    return out;
}
int pictsumu_webp_encoder_row(struct webp_output *out, const unsigned char *rgba, size_t len) {
    if (!out || !rgba || out->next_row >= (unsigned)out->picture.height || len != (size_t)out->picture.width * 4) return 1;
    uint32_t *dst = out->picture.argb + (size_t)out->next_row * out->picture.argb_stride;
    for (int x = 0; x < out->picture.width; ++x)
        dst[x] = ((uint32_t)rgba[4*x+3] << 24) | ((uint32_t)rgba[4*x] << 16) | ((uint32_t)rgba[4*x+1] << 8) | rgba[4*x+2];
    ++out->next_row;
    return 0;
}
int pictsumu_webp_encoder_finish(struct webp_output *out) {
    if (!out) return 1;
    int ok = out->next_row == (unsigned)out->picture.height && WebPEncode(&out->config, &out->picture);
    if (fflush(out->file)) ok = 0;
    pictsumu_webp_encoder_abort(out);
    return ok ? 0 : 1;
}

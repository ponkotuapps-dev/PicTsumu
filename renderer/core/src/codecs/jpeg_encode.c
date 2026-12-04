#include "platform_io.h"
#include <jpeglib.h>
#include <setjmp.h>
#include <stdlib.h>

struct jpeg_output {
    struct jpeg_compress_struct encoder;
    struct jpeg_error_mgr errors;
    jmp_buf jump;
    FILE *file;
    unsigned char *rgb;
    unsigned width;
    unsigned char background[3];
    int created;
};
extern void pictsumu_codec_diagnostic(const char *message);
static void on_message(j_common_ptr c, int level) {
    if (level < 0) {
        char message[JMSG_LENGTH_MAX];
        (*c->err->format_message)(c, message);
        pictsumu_codec_diagnostic(message);
    }
}
static void on_error(j_common_ptr c) {
    char message[JMSG_LENGTH_MAX];
    (*c->err->format_message)(c, message);
    pictsumu_codec_diagnostic(message);
    struct jpeg_output *out = c->client_data;
    longjmp(out->jump, 1);
}
void pictsumu_jpeg_encoder_abort(struct jpeg_output *out) {
    if (!out) return;
    if (out->created) jpeg_destroy_compress(&out->encoder);
    if (out->file) fclose(out->file);
    free(out->rgb);
    free(out);
}
struct jpeg_output *pictsumu_jpeg_encoder_start(intptr_t fd, unsigned width, unsigned height,
                                                int quality, unsigned background) {
    if (!width || !height || width > 65000 || height > 65000 || quality < 1 || quality > 100) return NULL;
    struct jpeg_output *volatile out = calloc(1, sizeof(*out));
    if (!out) return NULL;
    out->encoder.err = jpeg_std_error(&out->errors);
    out->errors.error_exit = on_error;
    out->errors.emit_message = on_message;
    out->encoder.client_data = out;
    if (setjmp(out->jump)) { pictsumu_jpeg_encoder_abort(out); return NULL; }
    jpeg_create_compress(&out->encoder);
    out->created = 1;
    out->file = pictsumu_duplicate_output(fd);
    out->rgb = malloc((size_t)width * 3);
    if (!out->file || !out->rgb) { pictsumu_jpeg_encoder_abort(out); return NULL; }
    out->width = width;
    out->background[0] = (background >> 16) & 255;
    out->background[1] = (background >> 8) & 255;
    out->background[2] = background & 255;
    jpeg_stdio_dest(&out->encoder, out->file);
    out->encoder.image_width = width;
    out->encoder.image_height = height;
    out->encoder.input_components = 3;
    out->encoder.in_color_space = JCS_RGB;
    jpeg_set_defaults(&out->encoder);
    jpeg_set_quality(&out->encoder, quality, TRUE);
    out->encoder.optimize_coding = FALSE;
    jpeg_start_compress(&out->encoder, TRUE);
    return out;
}
int pictsumu_jpeg_encoder_row(struct jpeg_output *out, const unsigned char *rgba, size_t len) {
    if (!out || !rgba || len != (size_t)out->width * 4 || out->encoder.next_scanline >= out->encoder.image_height) return 1;
    if (setjmp(out->jump)) return 1;
    for (unsigned x = 0; x < out->width; ++x) {
        unsigned a = rgba[4*x+3];
        // Opaque and transparent pixels need no background interpolation.
        if (a == 255) {
            for (unsigned c = 0; c < 3; ++c) out->rgb[3*x+c] = rgba[4*x+c];
        } else if (a == 0) {
            for (unsigned c = 0; c < 3; ++c) out->rgb[3*x+c] = out->background[c];
        } else {
            for (unsigned c = 0; c < 3; ++c)
                out->rgb[3*x+c] = (unsigned char)((rgba[4*x+c] * a + out->background[c] * (255-a) + 127) / 255);
        }
    }
    JSAMPROW row = out->rgb;
    return jpeg_write_scanlines(&out->encoder, &row, 1) != 1;
}
int pictsumu_jpeg_encoder_finish(struct jpeg_output *out) {
    if (!out) return 1;
    volatile int result = 1;
    if (!setjmp(out->jump) && out->encoder.next_scanline == out->encoder.image_height) {
        jpeg_finish_compress(&out->encoder);
        if (!fflush(out->file)) result = 0;
    }
    jpeg_destroy_compress(&out->encoder);
    out->created = 0;
    if (fclose(out->file)) result = 1;
    out->file = NULL;
    pictsumu_jpeg_encoder_abort(out);
    return result;
}

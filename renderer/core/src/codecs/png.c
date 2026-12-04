#include "platform_io.h"
#include <png.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>

extern void pictsumu_codec_diagnostic(const char *message);

static void png_diagnostic_warning(png_structp png, png_const_charp message) {
    (void)png;
    pictsumu_codec_diagnostic(message);
}
static void png_diagnostic_error(png_structp png, png_const_charp message) {
    pictsumu_codec_diagnostic(message);
    png_longjmp(png, 1);
}

#define MAX_ROW_BYTES (64u * 1024u * 1024u)
struct png_encoder {
    png_structp png;
    png_infop info;
    FILE *output;
    uint32_t width, height, written;
    int failed;
};
void pictsumu_png_encoder_abort(struct png_encoder *w) {
    if (!w) return;
    if (w->png) png_destroy_write_struct(&w->png, w->info ? &w->info : NULL);
    if (w->output) fclose(w->output);
    free(w);
}
static struct png_encoder *png_encoder_start(intptr_t output_fd, uint32_t width, uint32_t height, int srgb, int compression) {
    if (!width || !height || width > MAX_ROW_BYTES / 4 || width > 0x7fffffff || height > 0x7fffffff) return NULL;
    struct png_encoder *volatile w = calloc(1, sizeof(*w));
    if (!w) return NULL;
    w->width = width; w->height = height;
    w->output = pictsumu_duplicate_output(output_fd);
    if (!w->output) goto fail;
    w->png = png_create_write_struct(PNG_LIBPNG_VER_STRING, NULL, png_diagnostic_error, png_diagnostic_warning);
    if (!w->png) goto fail;
    w->info = png_create_info_struct(w->png);
    if (!w->info) goto fail;
    if (setjmp(png_jmpbuf(w->png))) goto fail;
    png_init_io(w->png, w->output);
    if (compression >= 0) {
        png_set_compression_level(w->png, compression);
        // Levels 1–6 favor saving time: compare three inexpensive row filters.
        // Keep all adaptive filters at higher levels, where size takes priority.
        if (compression >= 1 && compression <= 6)
            png_set_filter(w->png, PNG_FILTER_TYPE_BASE, PNG_FILTER_NONE | PNG_FILTER_SUB | PNG_FILTER_UP);
    }
    png_set_IHDR(w->png, w->info, width, height, 8, PNG_COLOR_TYPE_RGBA,
                 PNG_INTERLACE_NONE, PNG_COMPRESSION_TYPE_DEFAULT, PNG_FILTER_TYPE_DEFAULT);
    if (srgb) png_set_sRGB(w->png, w->info, PNG_sRGB_INTENT_PERCEPTUAL);
    png_write_info(w->png, w->info);
    return w;
fail:
    pictsumu_png_encoder_abort(w);
    return NULL;
}
struct png_encoder *pictsumu_png_encoder_start(intptr_t fd, uint32_t width, uint32_t height) {
    return png_encoder_start(fd, width, height, 0, -1);
}
struct png_encoder *pictsumu_png_encoder_start_srgb(intptr_t fd, uint32_t width, uint32_t height) {
    return png_encoder_start(fd, width, height, 1, -1);
}
struct png_encoder *pictsumu_png_encoder_start_compressed(intptr_t fd, uint32_t width, uint32_t height, int compression) {
    if (compression < 0 || compression > 9) return NULL;
    return png_encoder_start(fd, width, height, 1, compression);
}
int pictsumu_png_encoder_finish(struct png_encoder *w) {
    if (!w) return 1;
    volatile int result = 1;
    if (!w->failed && w->written == w->height) {
        if (!setjmp(png_jmpbuf(w->png))) {
            png_write_end(w->png, w->info);
            if (!fflush(w->output)) result = 0;
        }
    }
    if (w->png) png_destroy_write_struct(&w->png, w->info ? &w->info : NULL);
    if (w->output && fclose(w->output)) result = 1;
    free(w);
    return result;
}

/* Append one complete RGBA8 row to an open output encoder. */
int pictsumu_png_encoder_write_row(struct png_encoder *w, const unsigned char *row, size_t length) {
    if (!w || w->failed || !row || length != (size_t)w->width * 4 || w->written >= w->height) return 1;
    if (setjmp(png_jmpbuf(w->png))) { w->failed = 1; return 1; }
    png_write_row(w->png, row);
    ++w->written;
    return 0;
}

struct raw_decode {
    png_structp png;
    png_infop info;
    FILE *input;
    FILE *interlace;
    unsigned char *row;
};
/* Decode PNG to RGBA rows, transferring each row to the caller. */
static int png_to_rgba(intptr_t input_fd, uint32_t width, uint32_t height,
                       const pictsumu_path_char *work_dir, uint64_t temporary_budget,
                       int (*cancel)(void *), void *context,
                       int (*row_sink)(void *, const unsigned char *, size_t), void *row_context) {
    if (!width || !height || width > MAX_ROW_BYTES / 4) return 1;
    struct raw_decode *r = calloc(1, sizeof(*r));
    if (!r) return 1;
    volatile int result = 1;
    r->input = pictsumu_duplicate_input(input_fd);
    if (!r->input || pictsumu_seek(r->input, 0)) goto done;
    r->png = png_create_read_struct(PNG_LIBPNG_VER_STRING, NULL, png_diagnostic_error, png_diagnostic_warning);
    if (!r->png) goto done;
    r->info = png_create_info_struct(r->png);
    if (!r->info) goto done;
    if (setjmp(png_jmpbuf(r->png))) goto done;
    png_init_io(r->png, r->input);
    png_read_info(r->png, r->info);
    int color = png_get_color_type(r->png, r->info);
    int depth = png_get_bit_depth(r->png, r->info);
    int transparent = png_get_valid(r->png, r->info, PNG_INFO_tRNS) != 0;
    if (png_get_image_width(r->png, r->info) != width || png_get_image_height(r->png, r->info) != height) goto done;
    if (depth == 16) png_set_strip_16(r->png);
    if (color == PNG_COLOR_TYPE_PALETTE) png_set_palette_to_rgb(r->png);
    if (color == PNG_COLOR_TYPE_GRAY && depth < 8) png_set_expand_gray_1_2_4_to_8(r->png);
    if (transparent) png_set_tRNS_to_alpha(r->png);
    if (color == PNG_COLOR_TYPE_GRAY || color == PNG_COLOR_TYPE_GRAY_ALPHA) png_set_gray_to_rgb(r->png);
    if (!(color & PNG_COLOR_MASK_ALPHA) && !transparent) png_set_filler(r->png, 255, PNG_FILLER_AFTER);
    int passes = png_set_interlace_handling(r->png);
    png_read_update_info(r->png, r->info);
    size_t row_bytes = (size_t)width * 4;
    if (png_get_rowbytes(r->png, r->info) != row_bytes) goto done;
    r->row = malloc(row_bytes);
    if (!r->row) goto done;
    if (passes > 1) {
        uint64_t size = (uint64_t)row_bytes * height;
        if (size > temporary_budget) { result = 2; goto done; }
        r->interlace = pictsumu_work_file(work_dir);
        if (!r->interlace || pictsumu_set_length(r->interlace, size)) goto done;
    }
    for (int pass = 0; pass < passes; ++pass) {
        for (uint32_t y = 0; y < height; ++y) {
            if (cancel && cancel(context)) { result = 5; goto done; }
            if (passes > 1) {
                uint64_t offset = (uint64_t)y * row_bytes;
                if (pass == 0) memset(r->row, 0, row_bytes);
                else if (pictsumu_seek(r->interlace, offset) || fread(r->row, 1, row_bytes, r->interlace) != row_bytes) goto done;
            }
            png_read_row(r->png, r->row, NULL);
            if (pass == passes - 1) {
                if (row_sink(row_context, r->row, row_bytes)) goto done;
            } else if (pictsumu_seek(r->interlace, (uint64_t)y * row_bytes) || fwrite(r->row, 1, row_bytes, r->interlace) != row_bytes) goto done;
        }
    }
    if (cancel && cancel(context)) { result = 5; goto done; }
    png_read_end(r->png, r->info);
    result = 0;
done:
    if (r->png) png_destroy_read_struct(&r->png, r->info ? &r->info : NULL, NULL);
    if (r->input) fclose(r->input);
    if (r->interlace) fclose(r->interlace);
    free(r->row);
    free(r);
    return result;
}
int pictsumu_png_to_rows(intptr_t input_fd, uint32_t width, uint32_t height,
                        const pictsumu_path_char *work_dir, uint64_t temporary_budget,
                        int (*cancel)(void *), void *context,
                        int (*row_sink)(void *, const unsigned char *, size_t), void *row_context) {
    if (!row_sink) return 1;
    return png_to_rgba(input_fd, width, height, work_dir, temporary_budget, cancel, context, row_sink, row_context);
}

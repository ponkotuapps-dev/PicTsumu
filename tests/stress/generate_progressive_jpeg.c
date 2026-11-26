/* Test-only progressive grayscale JPEG generator with disk-backed coefficients.
 * This reuses the production virtual-array backend to keep fixture generation
 * bounded. Validate fixtures with an independent JPEG decoder before use. */
#define _FILE_OFFSET_BITS 64
#define _POSIX_C_SOURCE 200809L
#include "../../renderer/core/src/codecs/jpeg_decode.c"
#include <errno.h>
#include <string.h>
#include <time.h>

void pictsumu_codec_diagnostic(const char *message) {
    fprintf(stderr, "%s\n", message);
}

static int number(const pictsumu_path_char *s, uint32_t *out) {
    pictsumu_path_char *end = NULL;
    errno = 0;
#ifdef _WIN32
    unsigned long n = wcstoul(s, &end, 10);
#else
    unsigned long n = strtoul(s, &end, 10);
#endif
    if (errno || !*s || *end || n == 0 || n > 65000ul) return 0;
    *out = (uint32_t)n;
    return 1;
}

/* Stable coordinate-derived pseudo-random bytes, independent of scan order. */
static unsigned char noise(uint32_t x, uint32_t y) {
    uint32_t value = x * 0x9e3779b1u ^ y * 0x85ebca77u ^ 0x31415926u;
    value ^= value >> 16;
    value *= 0x7feb352du;
    value ^= value >> 15;
    return (unsigned char)(value >> 24);
}

#ifdef _WIN32
int wmain(int argc, wchar_t **argv) {
    int noisy = argc == 6 && !wcscmp(argv[5], L"--noise");
#else
int main(int argc, char **argv) {
    int noisy = argc == 6 && !strcmp(argv[5], "--noise");
#endif
    uint32_t width, height;
    if ((argc != 5 && !noisy) || !number(argv[2], &width) || !number(argv[3], &height)) {
        fprintf(stderr, "usage: generate_progressive_jpeg OUTPUT WIDTH HEIGHT WORK_DIR [--noise]\n");
        return 2;
    }
    struct jpeg_context *ctx = calloc(1, sizeof(*ctx));
    struct jpeg_compress_struct *encoder = calloc(1, sizeof(*encoder));
    unsigned char *row = malloc(width);
#ifdef _WIN32
    FILE *output = _wfopen(argv[1], L"wb");
#else
    FILE *output = fopen(argv[1], "wb");
#endif
    if (!ctx || !encoder || !row || !output) {
        fprintf(stderr, "generator initialization failed\n");
        free(ctx); free(encoder); free(row); if (output) fclose(output);
        return 1;
    }
    ctx->work_dir = argv[4];
    ctx->coefficient_budget = UINT64_MAX;
    encoder->err = jpeg_std_error(&ctx->error.base);
    ctx->error.base.error_exit = fail_jpeg;
    ctx->error.base.emit_message = jpeg_message;
    volatile int created = 0;
    int result = 1;
    if (setjmp(ctx->error.jump)) goto done;
    jpeg_create_compress(encoder);
    created = 1;
    encoder->client_data = ctx;
    encoder->mem->request_virt_barray = request_disk_barray;
    encoder->mem->access_virt_barray = access_disk_barray;
    jpeg_stdio_dest(encoder, output);
    encoder->image_width = width;
    encoder->image_height = height;
    encoder->input_components = 1;
    encoder->in_color_space = JCS_GRAYSCALE;
    jpeg_set_defaults(encoder);
    jpeg_set_quality(encoder, 100, TRUE);
    jpeg_simple_progression(encoder);
    jpeg_start_compress(encoder, TRUE);
    time_t last_progress = 0;
    fprintf(stderr, "PROGRESS 0 %u\n", height);
    fflush(stderr);
    while (encoder->next_scanline < height) {
        uint32_t y = encoder->next_scanline;
        for (uint32_t x = 0; x < width; ++x)
            row[x] = noisy ? noise(x, y) : (unsigned char)(8 + 8 * (((x / 8) * 3 + (y / 8) * 7) % 31));
        JSAMPROW ptr = row;
        if (jpeg_write_scanlines(encoder, &ptr, 1) != 1) goto done;
        time_t now = time(NULL);
        if (now != (time_t)-1 && now - last_progress >= 2) {
            fprintf(stderr, "PROGRESS %u %u\n", encoder->next_scanline, height);
            fflush(stderr);
            last_progress = now;
        }
    }
    fprintf(stderr, "PROGRESS %u %u\n", height, height);
    fprintf(stderr, "Encoding progressive scans; row progress above covers input rows only.\n");
    fflush(stderr);
    jpeg_finish_compress(encoder);
    fprintf(stderr, "coefficientDiskBytes=%llu coefficientWindowBytes=%llu\n",
            (unsigned long long)ctx->coefficient_bytes, (unsigned long long)ctx->coefficient_ram);
    result = 0;
done:
    if (created) jpeg_destroy_compress(encoder);
    close_disk_arrays(ctx);
    if (fclose(output)) result = 1;
    free(row); free(encoder); free(ctx);
    return result;
}

/* Stream an RGB8 PNG with coordinate markers spanning more than 256 pixels. */
#include <errno.h>
#include <inttypes.h>
#include <png.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

static int number(const char *s, uint32_t *out) {
    char *end = NULL;
    errno = 0;
    unsigned long n = strtoul(s, &end, 10);
    if (errno || !*s || *end || n == 0 || n > 1000000ul) return 0;
    *out = (uint32_t)n;
    return 1;
}

static uint32_t noise(uint32_t x, uint32_t y) {
    uint32_t value = x * 0x9e3779b1u ^ y * 0x85ebca77u ^ 0x31415926u;
    value ^= value >> 16;
    value *= 0x7feb352du;
    return value ^ (value >> 15);
}

int main(int argc, char **argv) {
    uint32_t width, height;
    volatile int adam7 = 0, noisy = 0;
    for (int i = 4; i < argc; ++i) {
        if (!strcmp(argv[i], "--adam7")) adam7 = 1;
        else if (!strcmp(argv[i], "--noise")) noisy = 1;
        else { fprintf(stderr, "unknown option\n"); return 2; }
    }
    if (argc < 4 || !number(argv[2], &width) || !number(argv[3], &height)) {
        fprintf(stderr, "usage: generate_coordinate_png OUTPUT WIDTH HEIGHT [--adam7] [--noise]\n");
        return 2;
    }
    FILE *output = fopen(argv[1], "wb");
    if (!output) { perror("fopen"); return 1; }
    png_structp png = png_create_write_struct(PNG_LIBPNG_VER_STRING, NULL, NULL, NULL);
    png_infop info = png ? png_create_info_struct(png) : NULL;
    unsigned char *row = malloc((size_t)width * 3);
    if (!png || !info || !row) {
        fprintf(stderr, "could not allocate PNG writer\n");
        free(row);
        if (png) png_destroy_write_struct(&png, info ? &info : NULL);
        fclose(output);
        return 1;
    }
    if (setjmp(png_jmpbuf(png))) {
        free(row); png_destroy_write_struct(&png, &info); fclose(output); return 1;
    }
    png_init_io(png, output);
    png_set_IHDR(png, info, width, height, 8, PNG_COLOR_TYPE_RGB,
                 adam7 ? PNG_INTERLACE_ADAM7 : PNG_INTERLACE_NONE,
                 PNG_COMPRESSION_TYPE_DEFAULT, PNG_FILTER_TYPE_DEFAULT);
    png_set_compression_level(png, 1);
    png_write_info(png, info);
    int passes = png_set_interlace_handling(png);
    time_t last_progress = 0;
    uint64_t total_rows = (uint64_t)height * (unsigned)passes;
    fprintf(stderr, "PROGRESS 0 %" PRIu64 "\n", total_rows);
    fflush(stderr);
    for (int pass = 0; pass < passes; ++pass) {
    for (uint32_t y = 0; y < height; ++y) {
        for (uint32_t x = 0; x < width; ++x) {
            size_t i = (size_t)x * 3;
            row[i] = (unsigned char)x;
            row[i + 1] = (unsigned char)y;
            row[i + 2] = (unsigned char)((x >> 8) ^ (y >> 8) ^
                                         ((x >> 16) * 17u) ^ ((y >> 16) * 31u));
            if (noisy) {
                uint32_t value = noise(x, y);
                row[i] = (unsigned char)(value >> 24);
                row[i+1] = (unsigned char)(value >> 16);
                row[i+2] = (unsigned char)(value >> 8);
            }
        }
        png_write_row(png, row);
        time_t now = time(NULL);
        if (now != (time_t)-1 && now - last_progress >= 2) {
            fprintf(stderr, "PROGRESS %" PRIu64 " %" PRIu64 "\n",
                    (uint64_t)pass * height + y + 1, total_rows);
            fflush(stderr);
            last_progress = now;
        }
    }
    }
    fprintf(stderr, "PROGRESS %" PRIu64 " %" PRIu64 "\n", total_rows, total_rows);
    fflush(stderr);
    png_write_end(png, info);
    free(row);
    png_destroy_write_struct(&png, &info);
    if (fclose(output)) { perror("fclose"); return 1; }
    return 0;
}

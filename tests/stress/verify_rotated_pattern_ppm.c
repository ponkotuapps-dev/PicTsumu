/* Verify every pixel from a P6 stream in bounded memory.
 * Arguments are the original width and height before clockwise rotation.
 * An optional --wide-coordinates or --block-gray selects another test pattern. */
#include <errno.h>
#include <inttypes.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif

static int number(const char *s, uint32_t *out) {
    char *end = NULL;
    errno = 0;
    unsigned long n = strtoul(s, &end, 10);
    if (errno || !*s || *end || n == 0 || n > UINT32_MAX) return 0;
    *out = (uint32_t)n;
    return 1;
}

static unsigned char noise(uint32_t x, uint32_t y) {
    uint32_t value = x * 0x9e3779b1u ^ y * 0x85ebca77u ^ 0x31415926u;
    value ^= value >> 16;
    value *= 0x7feb352du;
    value ^= value >> 15;
    return (unsigned char)(value >> 24);
}

int main(int argc, char **argv) {
#ifdef _WIN32
    if (_setmode(_fileno(stdin), _O_BINARY) < 0) { perror("_setmode"); return 1; }
#endif
    uint32_t width, height;
    int wide = argc == 4 && strcmp(argv[3], "--wide-coordinates") == 0;
    int gray = argc == 4 && strcmp(argv[3], "--block-gray") == 0;
    int noisy = argc == 4 && strcmp(argv[3], "--noise") == 0;
    if ((argc != 3 && !wide && !gray && !noisy) || !number(argv[1], &width) || !number(argv[2], &height)) {
        fprintf(stderr, "usage: verify_rotated_pattern_ppm ORIGINAL_WIDTH ORIGINAL_HEIGHT [--wide-coordinates|--block-gray|--noise]\n");
        return 2;
    }
    char magic[3];
    uint32_t out_width, out_height, max;
    if (scanf("%2s %" SCNu32 " %" SCNu32 " %" SCNu32, magic, &out_width, &out_height, &max) != 4 ||
        strcmp(magic, "P6") || out_width != height || out_height != width || max != 255 ||
        getchar() != '\n') {
        fprintf(stderr, "unexpected PPM header\n");
        return 1;
    }
    size_t bytes = (size_t)height * 3;
    if (bytes / 3 != height) return 1;
    unsigned char *row = malloc(bytes);
    if (!row) { perror("malloc"); return 1; }
    time_t last_progress = 0;
    int max_error = 0;
    fprintf(stderr, "PROGRESS 0 %" PRIu32 "\n", width);
    fflush(stderr);
    for (uint32_t y = 0; y < width; ++y) {
        if (fread(row, 1, bytes, stdin) != bytes) {
            fprintf(stderr, "truncated PPM row %" PRIu32 "\n", y);
            free(row); return 1;
        }
        for (uint32_t x = 0; x < height; ++x) {
            uint32_t source_y = height - 1 - x;
            size_t i = (size_t)x * 3;
            unsigned char blue = wide
                ? (unsigned char)((y >> 8) ^ (source_y >> 8) ^ ((y >> 16) * 17u) ^ ((source_y >> 16) * 31u))
                : (unsigned char)(y * 3u + source_y * 7u);
            unsigned char red = (unsigned char)y, green = (unsigned char)source_y;
            if (gray) {
                red = (unsigned char)(8u + 8u * (((y / 8u) * 3u + (source_y / 8u) * 7u) % 31u));
                green = blue = red;
            }
            if (noisy) red = green = blue = noise(y, source_y);
            int tolerance = noisy ? 3 : 0;
            int errors[] = {abs((int)row[i] - red), abs((int)row[i+1] - green), abs((int)row[i+2] - blue)};
            for (size_t channel = 0; channel < 3; ++channel)
                if (errors[channel] > max_error) max_error = errors[channel];
            if (errors[0] > tolerance || errors[1] > tolerance || errors[2] > tolerance) {
                fprintf(stderr, "pixel mismatch at %" PRIu32 ",%" PRIu32 "\n", x, y);
                free(row); return 1;
            }
        }
        time_t now = time(NULL);
        if (now != (time_t)-1 && now - last_progress >= 2) {
            fprintf(stderr, "PROGRESS %" PRIu32 " %" PRIu32 "\n", y + 1, width);
            fflush(stderr);
            last_progress = now;
        }
    }
    fprintf(stderr, "PROGRESS %" PRIu32 " %" PRIu32 "\n", width, width);
    fprintf(stderr, "MAX_COMPONENT_ERROR %d\n", max_error);
    fflush(stderr);
    free(row);
    if (getchar() != EOF || ferror(stdin)) {
        fprintf(stderr, "unexpected trailing data or read error\n");
        return 1;
    }
    printf("verified %" PRIu32 "x%" PRIu32 " clockwise pixels\n", height, width);
    return 0;
}

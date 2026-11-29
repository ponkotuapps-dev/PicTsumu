/* Verify a P6 image tiled from generate_coordinate_png's RGB pattern. */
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

static uint32_t noise(uint32_t x, uint32_t y) {
    uint32_t value = x * 0x9e3779b1u ^ y * 0x85ebca77u ^ 0x31415926u;
    value ^= value >> 16;
    value *= 0x7feb352du;
    return value ^ (value >> 15);
}

int main(int argc, char **argv) {
#ifdef _WIN32
    if (_setmode(_fileno(stdin), _O_BINARY) < 0) { perror("_setmode"); return 1; }
#endif
    int noisy = argc == 5 && !strcmp(argv[4], "--noise");
    int rectangular = argc == 6 && !strcmp(argv[4], "--tile-height");
    if (argc != 4 && !noisy && !rectangular) return 2;
    uint32_t tile = (uint32_t)strtoul(argv[1], NULL, 10);
    uint32_t tile_height = rectangular ? (uint32_t)strtoul(argv[5], NULL, 10) : tile;
    uint32_t columns = (uint32_t)strtoul(argv[2], NULL, 10);
    uint32_t rows = (uint32_t)strtoul(argv[3], NULL, 10);
    if (!tile || !tile_height || !columns || !rows || (uint64_t)tile * columns > UINT32_MAX ||
        (uint64_t)tile_height * rows > UINT32_MAX) return 2;
    uint32_t width = tile * columns, height = tile_height * rows, w, h, max;
    char magic[3];
    if (scanf("%2s %" SCNu32 " %" SCNu32 " %" SCNu32, magic, &w, &h, &max) != 4 ||
        magic[0] != 'P' || magic[1] != '6' || w != width || h != height || max != 255 || getchar() != '\n') return 1;
    size_t bytes = (size_t)width * 3;
    if (bytes / 3 != width) return 1;
    unsigned char *row = malloc(bytes);
    if (!row) return 1;
    time_t last = 0;
    fprintf(stderr, "PROGRESS 0 %" PRIu32 "\n", height);
    fflush(stderr);
    for (uint32_t y = 0; y < height; ++y) {
        if (fread(row, 1, bytes, stdin) != bytes) { free(row); return 1; }
        uint32_t sy = y % tile_height;
        for (uint32_t x = 0; x < width; ++x) {
            uint32_t sx = x % tile;
            unsigned char b = (unsigned char)((sx >> 8) ^ (sy >> 8) ^ ((sx >> 16) * 17u) ^ ((sy >> 16) * 31u));
            unsigned char r = (unsigned char)sx, g = (unsigned char)sy;
            if (noisy) {
                uint32_t value = noise(sx, sy);
                r = (unsigned char)(value >> 24); g = (unsigned char)(value >> 16); b = (unsigned char)(value >> 8);
            }
            size_t i = (size_t)x * 3;
            if (row[i] != r || row[i+1] != g || row[i+2] != b) {
                fprintf(stderr, "pixel mismatch at %" PRIu32 ",%" PRIu32 "\n", x, y);
                free(row); return 1;
            }
        }
        time_t now = time(NULL);
        if (now != (time_t)-1 && now - last >= 2) {
            fprintf(stderr, "PROGRESS %" PRIu32 " %" PRIu32 "\n", y + 1, height);
            fflush(stderr); last = now;
        }
    }
    fprintf(stderr, "PROGRESS %" PRIu32 " %" PRIu32 "\n", height, height);
    fflush(stderr);
    free(row);
    if (getchar() != EOF || ferror(stdin)) return 1;
    printf("verified %" PRIu32 "x%" PRIu32 " tiled pixels\n", width, height);
    return 0;
}

/* Test-only independent libwebp decoder. libwebp retains the complete image. */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <webp/decode.h>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif

int main(int argc, char **argv) {
    int opaque = argc == 3 && !strcmp(argv[2], "--opaque");
    if (argc != 2 && !opaque) return 2;
#ifdef _WIN32
    if (_setmode(_fileno(stdout), _O_BINARY) < 0) { perror("_setmode"); return 1; }
#endif
    FILE *file = fopen(argv[1], "rb");
    if (!file) return 1;
    WebPIDecoder *decoder = WebPINewRGB(opaque ? MODE_RGBA : MODE_RGB, NULL, 0, 0);
    if (!decoder) { fclose(file); return 1; }
    unsigned char data[16384];
    int delivered = 0, header = 0, result = 1;
    unsigned char *row = NULL;
    for (;;) {
        size_t n = fread(data, 1, sizeof(data), file);
        if (!n) break;
        VP8StatusCode status = WebPIAppend(decoder, data, n);
        if (status != VP8_STATUS_OK && status != VP8_STATUS_SUSPENDED) break;
        int last_y = 0, width = 0, height = 0, stride = 0;
        uint8_t *pixels = WebPIDecGetRGB(decoder, &last_y, &width, &height, &stride);
        if (pixels) {
            if (width <= 0 || height <= 0 || stride < width * (opaque ? 4 : 3) || last_y > height || last_y < delivered) break;
            if (!header) {
                if (printf("P6\n%d %d\n255\n", width, height) < 0) break;
                if (opaque) { row = malloc((size_t)width * 3); if (!row) break; }
                header = 1;
            }
            while (delivered < last_y) {
                const unsigned char *source = pixels + (size_t)delivered * stride;
                if (opaque) {
                    for (int x = 0; x < width; ++x) {
                        if (source[x * 4 + 3] != 255) goto done;
                        memcpy(row + x * 3, source + x * 4, 3);
                    }
                    source = row;
                }
                if (fwrite(source, 1, (size_t)width * 3, stdout) != (size_t)width * 3) goto done;
                ++delivered;
            }
        }
        if (status == VP8_STATUS_OK) {
            if (delivered == height && !fflush(stdout)) result = 0;
            break;
        }
    }
done:
    free(row);
    WebPIDelete(decoder);
    fclose(file);
    return result;
}

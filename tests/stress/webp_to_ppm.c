/* Test-only independent libwebp decoder. libwebp retains the complete image. */
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <webp/decode.h>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif

int main(int argc, char **argv) {
    if (argc != 2) return 2;
#ifdef _WIN32
    if (_setmode(_fileno(stdout), _O_BINARY) < 0) { perror("_setmode"); return 1; }
#endif
    FILE *file = fopen(argv[1], "rb");
    if (!file) return 1;
    WebPIDecoder *decoder = WebPINewRGB(MODE_RGB, NULL, 0, 0);
    if (!decoder) { fclose(file); return 1; }
    unsigned char data[16384];
    int delivered = 0, header = 0, result = 1;
    for (;;) {
        size_t n = fread(data, 1, sizeof(data), file);
        if (!n) break;
        VP8StatusCode status = WebPIAppend(decoder, data, n);
        if (status != VP8_STATUS_OK && status != VP8_STATUS_SUSPENDED) break;
        int last_y = 0, width = 0, height = 0, stride = 0;
        uint8_t *pixels = WebPIDecGetRGB(decoder, &last_y, &width, &height, &stride);
        if (pixels) {
            if (width <= 0 || height <= 0 || stride < width * 3 || last_y > height || last_y < delivered) break;
            if (!header) {
                if (printf("P6\n%d %d\n255\n", width, height) < 0) break;
                header = 1;
            }
            while (delivered < last_y) {
                if (fwrite(pixels + (size_t)delivered * stride, 1, (size_t)width * 3, stdout) != (size_t)width * 3) goto done;
                ++delivered;
            }
        }
        if (status == VP8_STATUS_OK) {
            if (delivered == height && !fflush(stdout)) result = 0;
            break;
        }
    }
done:
    WebPIDelete(decoder);
    fclose(file);
    return result;
}

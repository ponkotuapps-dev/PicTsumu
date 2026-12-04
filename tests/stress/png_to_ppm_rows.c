/* Decode a non-interlaced stress-test PNG to PPM or RGBA using one row of memory. */
#include <png.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#ifdef _WIN32
#include <fcntl.h>
#include <io.h>
#endif

int main(int argc, char **argv) {
    int opaque = argc == 3 && !strcmp(argv[2], "--opaque");
    int rgba = argc == 3 && !strcmp(argv[2], "--rgba");
    if (argc != 2 && !opaque && !rgba) return 2;
#ifdef _WIN32
    if (_setmode(_fileno(stdout), _O_BINARY) < 0) { perror("_setmode"); return 1; }
#endif
    FILE *input = fopen(argv[1], "rb");
    if (!input) { perror("fopen"); return 1; }
    png_structp png = png_create_read_struct(PNG_LIBPNG_VER_STRING, NULL, NULL, NULL);
    png_infop info = png ? png_create_info_struct(png) : NULL;
    unsigned char *row = NULL;
    int result = 1;
    if (!png || !info) goto done;
    if (setjmp(png_jmpbuf(png))) goto done;
    png_init_io(png, input);
    png_read_info(png, info);
    png_uint_32 width = png_get_image_width(png, info), height = png_get_image_height(png, info);
    int color = png_get_color_type(png, info);
    if (png_get_bit_depth(png, info) != 8 || png_get_interlace_type(png, info) != PNG_INTERLACE_NONE ||
        (color != PNG_COLOR_TYPE_RGB && color != PNG_COLOR_TYPE_RGBA)) {
        fprintf(stderr, "unsupported PNG format for stress-test verification\n"); goto done;
    }
    int check_alpha = opaque && color == PNG_COLOR_TYPE_RGBA;
    if (rgba && color != PNG_COLOR_TYPE_RGBA) goto done;
    if (color == PNG_COLOR_TYPE_RGBA && !check_alpha && !rgba) png_set_strip_alpha(png);
    png_read_update_info(png, info);
    size_t row_bytes = png_get_rowbytes(png, info);
    if (row_bytes != (size_t)width * (check_alpha || rgba ? 4 : 3)) goto done;
    row = malloc(row_bytes);
    if (!row) goto done;
    if (printf(rgba ? "RGBA8\n%u %u\n" : "P6\n%u %u\n255\n", width, height) < 0) goto done;
    for (png_uint_32 y = 0; y < height; ++y) {
        png_read_row(png, row, NULL);
        if (check_alpha) {
            for (png_uint_32 x = 0; x < width; ++x) {
                size_t src = (size_t)x * 4, dst = (size_t)x * 3;
                if (row[src + 3] != 255) { fprintf(stderr, "non-opaque pixel at %u,%u\n", x, y); goto done; }
                memmove(row + dst, row + src, 3);
            }
        }
        size_t rgb_bytes = (size_t)width * (rgba ? 4 : 3);
        if (fwrite(row, 1, rgb_bytes, stdout) != rgb_bytes) goto done;
    }
    png_read_end(png, info);
    if (fflush(stdout)) goto done;
    result = 0;
done:
    free(row);
    if (png) png_destroy_read_struct(&png, info ? &info : NULL, NULL);
    fclose(input);
    return result;
}

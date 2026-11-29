/* Optional Linux reference benchmark for libyuv's ARGBRotate.
 * Same deterministic RGBA pixels and rectangles as get_range.rs.
 * 32-bit pixels are moved without channel conversion; ARGBRotate's name
 * does not imply a reinterpretation of the RGBA bytes.
 */
#define _POSIX_C_SOURCE 200809L
#include <assert.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>

enum { EDGE = 4096, MAX_EDGE = 64, COUNT = 10000, ROW_BYTES = EDGE * 4 };
typedef struct { int x, y, w, h; } Request;

/* libyuv rotate_argb.h: rotation enum has the integer value 90. */
extern int ARGBRotate(const uint8_t *src, int src_stride, uint8_t *dst,
                      int dst_stride, int width, int height, int mode);

/* Reproduce the Rust bench's SplitMix64 random sequence. */
static uint64_t next(uint64_t *state) {
    uint64_t z = (*state += UINT64_C(0x9e3779b97f4a7c15));
    z = (z ^ (z >> 30)) * UINT64_C(0xbf58476d1ce4e5b9);
    z = (z ^ (z >> 27)) * UINT64_C(0x94d049bb133111eb);
    return z ^ (z >> 31);
}

/* Prepare source ROI either directly with its stride or as a packed block. */
static void read_range(const uint8_t *image, Request r, uint8_t *scratch,
                       uint8_t *output, int packed) {
    const uint8_t *src = image + (EDGE - r.x - r.w) * ROW_BYTES + r.y * 4;
    int stride = ROW_BYTES;
    if (packed) {
        stride = r.h * 4;
        for (int y = 0; y < r.w; ++y) {
            memcpy(scratch + y * stride, src + y * ROW_BYTES, (size_t)stride);
        }
        src = scratch;
    }
    if (ARGBRotate(src, stride, output, r.w * 4, r.h, r.w, 90) != 0) {
        abort();
    }
}

/* Verify every rotated pixel against independent inverse-coordinate indexing. */
static void verify(const uint8_t *image, const Request *requests,
                   uint8_t *scratch, uint8_t *output, int packed) {
    for (int i = 0; i < COUNT; ++i) {
        Request r = requests[i];
        read_range(image, r, scratch, output, packed);
        for (int y = 0; y < r.h; ++y) {
            for (int x = 0; x < r.w; ++x) {
                const uint8_t *src = image + (EDGE - 1 - r.x - x) * ROW_BYTES + (r.y + y) * 4;
                assert(memcmp(output + (y * r.w + x) * 4, src, 4) == 0);
            }
        }
    }
}

/* Return monotonic time in seconds. */
static double now(void) {
    struct timespec t;
    if (clock_gettime(CLOCK_MONOTONIC, &t) != 0) abort();
    return (double)t.tv_sec + (double)t.tv_nsec / 1e9;
}

/* Time the same fixed rectangle sequence for five seconds. */
static void measure(const uint8_t *image, const Request *requests,
                    uint8_t *scratch, uint8_t *output, int packed) {
    verify(image, requests, scratch, output, packed);
    uint64_t count = 0, bytes = 0;
    int i = 0;
    double start = now();
    for (;;) {
        Request r = requests[i];
        read_range(image, r, scratch, output, packed);
        if (now() - start >= 5.) break;
        ++count;
        bytes += (uint64_t)r.w * r.h * 4;
        if (++i == COUNT) i = 0;
    }
    printf("libyuv %s: %llu reads / 5 s = %.0f reads/s, %.2f MiB/s (all rectangles verified)\n",
           packed ? "packed" : "direct", (unsigned long long)count,
           (double)count / 5., (double)bytes / 5. / 1048576.);
}

/* Generate the same 64 MiB noise image and rectangle list, then compare. */
int main(void) {
    const size_t length = (size_t)EDGE * ROW_BYTES;
    uint8_t *image = malloc(length);
    Request *requests = malloc(COUNT * sizeof(Request));
    uint8_t *scratch = malloc(MAX_EDGE * MAX_EDGE * 4);
    uint8_t *output = malloc(MAX_EDGE * MAX_EDGE * 4);
    if (!image || !requests || !scratch || !output) abort();
    uint64_t state = UINT64_C(0x5049435453554d55);
    for (size_t i = 0; i < length; i += 8) {
        uint64_t value = next(&state);
        for (int j = 0; j < 8; ++j) image[i + j] = (uint8_t)(value >> (j * 8));
    }
    state = UINT64_C(0x52454354414e474c);
    for (int i = 0; i < COUNT; i++) {
        int w = next(&state) % MAX_EDGE + 1;
        int h = next(&state) % MAX_EDGE + 1;
        int x = next(&state) % (EDGE - w + 1);
        int y = next(&state) % (EDGE - h + 1);
        requests[i] = (Request){x, y, w, h};
    }
    measure(image, requests, scratch, output, 0);
    measure(image, requests, scratch, output, 1);
    free(output);
    free(scratch);
    free(requests);
    free(image);
    return 0;
}

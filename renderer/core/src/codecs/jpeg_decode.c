/* JPEG -> row-major RGB spool. Progressive coefficient arrays use disk. */
#define _FILE_OFFSET_BITS 64
#define _POSIX_C_SOURCE 200809L
#include <stddef.h>
#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <setjmp.h>
#include <jpeglib.h>
#include "platform_io.h"
#include <jerror.h>

#include <sys/types.h>

#define MAX_ROW_BYTES (64u * 1024u * 1024u)

struct jpeg_error {
struct jpeg_error_mgr base;
jmp_buf jump;
};
struct jpeg_context {
struct jpeg_decompress_struct decoder;
struct jpeg_error error;
unsigned char *row;
int created;
int backing_error;
uint64_t coefficient_budget, coefficient_bytes, coefficient_ram;
struct jvirt_barray_control *arrays;
const pictsumu_path_char *work_dir;
pictsumu_cancel_fn cancel;
void *cancel_context;
uint32_t cancel_checks;
};

/* Custom bounded virtual coefficient arrays. Each has a disk file and exactly
 * up to maxaccess rows in memory. The libjpeg memory manager never owns these arrays.
 * File offsets and budget accounting are checked in 64-bit arithmetic. */
struct jvirt_barray_control {
struct jvirt_barray_control *next;
FILE *file;
JBLOCKROW *rows;
unsigned char *window;
uint64_t row_bytes;
JDIMENSION total_rows, max_rows, start, count;
int dirty;
};

#define COEFFICIENT_RAM_LIMIT (32u * 1024u * 1024u)

static jvirt_barray_ptr request_disk_barray(j_common_ptr cinfo, int pool,
boolean pre_zero, JDIMENSION blocks, JDIMENSION rows, JDIMENSION maxaccess) {
struct jpeg_context *ctx = cinfo->client_data;
if (maxaccess > rows) maxaccess = rows;
uint64_t row_bytes = (uint64_t)blocks * sizeof(JBLOCK);
(void)pre_zero; /* ftruncate supplies zero-filled unread bytes. */
if (pool != JPOOL_IMAGE || !blocks || !rows || !maxaccess ||
row_bytes > INT64_MAX || row_bytes > UINT64_MAX / rows ||
row_bytes > UINT64_MAX / maxaccess) {
ctx->backing_error = 2;
ERREXIT1(cinfo, JERR_OUT_OF_MEMORY, 10);
}
uint64_t disk_bytes = row_bytes * rows;
uint64_t window_bytes = row_bytes * maxaccess;
uint64_t pointers_bytes = (uint64_t)maxaccess * sizeof(JBLOCKROW);
if (window_bytes > UINT64_MAX - pointers_bytes) {
ctx->backing_error = 2;
ERREXIT1(cinfo, JERR_OUT_OF_MEMORY, 10);
}
uint64_t memory_bytes = window_bytes + pointers_bytes;
if (disk_bytes > INT64_MAX || window_bytes > SIZE_MAX ||
pointers_bytes > SIZE_MAX || memory_bytes > COEFFICIENT_RAM_LIMIT ||
ctx->coefficient_ram > COEFFICIENT_RAM_LIMIT - memory_bytes) {
ctx->backing_error = 4;
ERREXIT1(cinfo, JERR_OUT_OF_MEMORY, 10);
}
if (disk_bytes > ctx->coefficient_budget - ctx->coefficient_bytes) {
ctx->backing_error = 2;
ERREXIT1(cinfo, JERR_OUT_OF_MEMORY, 11);
}
struct jvirt_barray_control *p = calloc(1, sizeof(*p));
if (!p) ERREXIT1(cinfo, JERR_OUT_OF_MEMORY, 12);
p->next = ctx->arrays;
ctx->arrays = p;
p->row_bytes = row_bytes;
p->total_rows = rows;
p->max_rows = maxaccess;
p->file = pictsumu_work_file(ctx->work_dir);
p->rows = malloc((size_t)maxaccess * sizeof(*p->rows));
p->window = malloc((size_t)window_bytes);
if (!p->file || !p->rows || !p->window) ERREXIT1(cinfo, JERR_OUT_OF_MEMORY, 13);
if (pictsumu_set_length(p->file, disk_bytes)) ERREXIT(cinfo, JERR_FILE_WRITE);
for (JDIMENSION i = 0; i < maxaccess; ++i)
p->rows[i] = (JBLOCKROW)(p->window + (size_t)i * (size_t)row_bytes);
ctx->coefficient_bytes += disk_bytes;
ctx->coefficient_ram += memory_bytes;
return p;
}

static JBLOCKARRAY access_disk_barray(j_common_ptr cinfo, jvirt_barray_ptr p,
JDIMENSION start, JDIMENSION count, boolean writable) {
struct jpeg_context *ctx = cinfo->client_data;
if ((ctx->cancel_checks++ & 63u) == 0 && ctx->cancel && ctx->cancel(ctx->cancel_context)) {
ctx->backing_error = 5;
ERREXIT(cinfo, JERR_FILE_READ);
}
if (!p || count == 0 || count > p->max_rows || start > p->total_rows || count > p->total_rows - start)
ERREXIT(cinfo, JERR_BAD_VIRTUAL_ACCESS);
if (p->dirty) {
uint64_t offset = (uint64_t)p->start * p->row_bytes;
size_t length = (size_t)p->count * (size_t)p->row_bytes;
if (pictsumu_seek(p->file, offset) || fwrite(p->window, 1, length, p->file) != length)
ERREXIT(cinfo, JERR_FILE_WRITE);
p->dirty = 0;
}
uint64_t offset = (uint64_t)start * p->row_bytes;
size_t length = (size_t)count * (size_t)p->row_bytes;
if (pictsumu_seek(p->file, offset) || fread(p->window, 1, length, p->file) != length)
ERREXIT(cinfo, JERR_FILE_READ);
p->start = start;
p->count = count;
p->dirty = writable;
return p->rows;
}

static void close_disk_arrays(struct jpeg_context *ctx) {
while (ctx->arrays) {
struct jvirt_barray_control *p = ctx->arrays;
ctx->arrays = p->next;
if (p->file) fclose(p->file);
free(p->rows);
free(p->window);
free(p);
}
}

extern void pictsumu_codec_diagnostic(const char *message);
static void report_jpeg(j_common_ptr decoder) {
char message[JMSG_LENGTH_MAX];
(*decoder->err->format_message)(decoder, message);
pictsumu_codec_diagnostic(message);
}
static void fail_jpeg(j_common_ptr decoder) {
report_jpeg(decoder);
struct jpeg_error *error = (struct jpeg_error *)decoder->err;
longjmp(error->jump, 1);
}
static void jpeg_message(j_common_ptr decoder, int level) {
/* A premature EOF is otherwise repaired by libjpeg with an invented EOI. */
if (level < 0) fail_jpeg(decoder);
}

/* 0 success, 1 codec or I/O failure, 2 disk budget, 3 unsupported, 4 memory, 5 cancelled. */
static int decode_jpeg(FILE *input, uint64_t budget,
uint32_t *width, uint32_t *height, const pictsumu_path_char *work_dir,
pictsumu_cancel_fn cancel, void *cancel_context,
uint64_t row_budget, uint32_t expected_width, uint32_t expected_height,
int (*row_sink)(void *, const unsigned char *, size_t), void *row_context) {
struct jpeg_context *ctx = calloc(1, sizeof(*ctx));
volatile int result = 1;
if (!ctx) return 1;
ctx->work_dir = work_dir;
ctx->cancel = cancel;
ctx->cancel_context = cancel_context;
if (cancel && cancel(cancel_context)) {
free(ctx); return 5; }
ctx->decoder.err = jpeg_std_error(&ctx->error.base);
ctx->error.base.error_exit = fail_jpeg;
ctx->error.base.emit_message = jpeg_message;
if (setjmp(ctx->error.jump)) {
result = ctx->backing_error ? ctx->backing_error : 1;
goto done;
}
jpeg_create_decompress(&ctx->decoder);
ctx->created = 1;
ctx->decoder.client_data = ctx;
ctx->decoder.mem->request_virt_barray = request_disk_barray;
ctx->decoder.mem->access_virt_barray = access_disk_barray;
jpeg_stdio_src(&ctx->decoder, input);
if (jpeg_read_header(&ctx->decoder, TRUE) != JPEG_HEADER_OK) goto done;
if (ctx->decoder.data_precision != 8 ||
(ctx->decoder.jpeg_color_space != JCS_GRAYSCALE &&
ctx->decoder.jpeg_color_space != JCS_RGB &&
ctx->decoder.jpeg_color_space != JCS_YCbCr)) {
result = 3;
goto done;
}
*width = ctx->decoder.image_width;
*height = ctx->decoder.image_height;
if (expected_width && (*width != expected_width || *height != expected_height)) {
result = 3; goto done; }
const unsigned channels = 4u;
if (*width == 0 || *height == 0 || *width > 65000 || *height > 65000 ||
*width > MAX_ROW_BYTES / channels || *height > MAX_ROW_BYTES / 3 ||
(uint64_t)*width * channels > row_budget) {
result = 3;
goto done;
}
if ((uint64_t)*width * *height * channels > budget) {
result = 2;
goto done;
}
ctx->coefficient_budget = budget - (uint64_t)*width * *height * channels;
ctx->decoder.out_color_space = JCS_RGB;
if (!jpeg_start_decompress(&ctx->decoder) || ctx->decoder.output_components != 3) goto done;
size_t row_bytes = (size_t)*width * channels;
ctx->row = malloc(row_bytes);
if (!ctx->row) goto done;
while (ctx->decoder.output_scanline < ctx->decoder.output_height) {
if (cancel && cancel(cancel_context)) {
result = 5; goto done; }
JSAMPROW row = ctx->row;
if (jpeg_read_scanlines(&ctx->decoder, &row, 1) != 1) goto done;
for (uint32_t x = *width; x-- > 0;) {
ctx->row[4*x+3] = 255;
ctx->row[4*x+2] = ctx->row[3*x+2];
ctx->row[4*x+1] = ctx->row[3*x+1];
ctx->row[4*x] = ctx->row[3*x];
}
if (row_sink(row_context, ctx->row, row_bytes)) goto done;
}
if (!jpeg_finish_decompress(&ctx->decoder)) goto done;
result = 0;
done:
free(ctx->row);
if (ctx->created) jpeg_destroy_decompress(&ctx->decoder);
close_disk_arrays(ctx);
free(ctx);
return result;
}

int pictsumu_jpeg_to_rows(intptr_t input_fd, uint64_t budget, uint64_t row_budget,
uint32_t width, uint32_t height, const pictsumu_path_char *work_dir,
pictsumu_cancel_fn cancel, void *context,
int (*row_sink)(void *, const unsigned char *, size_t), void *row_context) {
FILE *input = pictsumu_duplicate_input(input_fd);
uint32_t actual_width = 0, actual_height = 0;
int result = 1;
if (input && row_sink && !pictsumu_seek(input, 0))
result = decode_jpeg(input, budget, &actual_width, &actual_height, work_dir,
cancel, context, row_budget, width, height, row_sink, row_context);
if (input) fclose(input);
return result;
}

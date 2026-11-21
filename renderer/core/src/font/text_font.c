/* A small FreeType bridge. Input bytes remain owned by Rust until close. */
#include <ft2build.h>
#include FT_FREETYPE_H
#include <stdint.h>
#include <stdlib.h>
#include <limits.h>

struct text_font { FT_Library library; FT_Face face; };
struct text_glyph {
    const unsigned char *pixels;
    int width, height, pitch, left, top;
    int pixel_mode, num_grays;
    int64_t advance;
    unsigned int index;
};

void *pictsumu_font_open(const unsigned char *bytes, size_t len, int64_t size_26_6) {
    if (!bytes || !len || len > LONG_MAX || size_26_6 <= 0 || size_26_6 > LONG_MAX) return NULL;
    struct text_font *font = calloc(1, sizeof(*font));
    if (!font) return NULL;
    if (FT_Init_FreeType(&font->library)) { free(font); return NULL; }
    if (FT_New_Memory_Face(font->library, bytes, (FT_Long)len, 0, &font->face) ||
        FT_Set_Char_Size(font->face, 0, (FT_F26Dot6)size_26_6, 72, 72)) {
        if (font->face) FT_Done_Face(font->face);
        FT_Done_FreeType(font->library);
        free(font);
        return NULL;
    }
    return font;
}
/* FreeType reports recommended baseline distance in 26.6 pixels. */
int64_t pictsumu_font_line_height(void *handle) {
    struct text_font *font = handle;
    return font && font->face && font->face->size ? (int64_t)font->face->size->metrics.height : 0;
}
void pictsumu_font_close(void *handle) {
    struct text_font *font = handle;
    if (!font) return;
    FT_Done_Face(font->face);
    FT_Done_FreeType(font->library);
    free(font);
}
int pictsumu_font_glyph(void *handle, uint32_t codepoint, unsigned int previous, struct text_glyph *out, int64_t *kerning) {
    struct text_font *font = handle;
    FT_UInt index = FT_Get_Char_Index(font->face, codepoint);
    FT_Vector delta = {0, 0};
    if (previous && index && FT_HAS_KERNING(font->face) && FT_Get_Kerning(font->face, previous, index, FT_KERNING_DEFAULT, &delta)) return 0;
    if (FT_Load_Glyph(font->face, index, FT_LOAD_DEFAULT) || FT_Render_Glyph(font->face->glyph, FT_RENDER_MODE_NORMAL)) return 0;
    FT_GlyphSlot slot = font->face->glyph;
    if (slot->bitmap.pixel_mode != FT_PIXEL_MODE_GRAY && slot->bitmap.pixel_mode != FT_PIXEL_MODE_MONO && slot->bitmap.width && slot->bitmap.rows) return 0;
    if (slot->bitmap.width > INT_MAX || slot->bitmap.rows > INT_MAX) return 0;
    out->pixels = slot->bitmap.buffer;
    out->width = (int)slot->bitmap.width;
    out->height = (int)slot->bitmap.rows;
    out->pitch = slot->bitmap.pitch;
    out->pixel_mode = slot->bitmap.pixel_mode;
    out->num_grays = slot->bitmap.num_grays;
    out->left = slot->bitmap_left;
    out->top = slot->bitmap_top;
    out->advance = slot->advance.x;
    out->index = index;
    *kerning = delta.x;
    return 1;
}

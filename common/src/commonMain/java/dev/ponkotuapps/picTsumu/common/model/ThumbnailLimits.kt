package dev.ponkotuapps.picTsumu.common.model

/** GPUテクスチャ寸法を考慮した表示画像の絶対上限。面積上限より優先する。 */
const val MAX_DISPLAY_IMAGE_EDGE = 4096

/** サムネイルはプレビューと同じGPU寸法制限を使う。 */
const val MAX_THUMBNAIL_EDGE = MAX_DISPLAY_IMAGE_EDGE

/** プレビュー画素数設定の絶対上限。 */
const val MAX_PREVIEW_PIXELS = MAX_DISPLAY_IMAGE_EDGE * 1L * MAX_DISPLAY_IMAGE_EDGE

/** 圧縮データの読込みには最大RGBAバイト数とエンコードの余裕分を上限とする。 */
const val MAX_THUMBNAIL_FILE_BYTES = MAX_THUMBNAIL_EDGE * 4L * MAX_THUMBNAIL_EDGE + 1024 * 1024

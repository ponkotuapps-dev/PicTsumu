#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include "pictsumu_renderer_android.h"


/* JNI's modified UTF-8 is not filesystem UTF-8. Convert UTF-16 explicitly,
 * rejecting embedded NUL and unmatched surrogates rather than changing paths. */
static char *path_utf8(JNIEnv *env, jstring value) {
    jsize length = (*env)->GetStringLength(env, value);
    if (length < 0 || (size_t)length > (SIZE_MAX - 1) / 3) return NULL;
    const jchar *units = (*env)->GetStringChars(env, value, NULL);
    if (!units) return NULL;
    char *output = malloc((size_t)length * 3 + 1);
    if (!output) { (*env)->ReleaseStringChars(env, value, units); return NULL; }
    size_t pos = 0;
    for (jsize i = 0; i < length; ++i) {
        uint32_t c = units[i];
        if (c == 0) goto invalid;
        if (c >= 0xd800 && c <= 0xdbff) {
            if (++i >= length || units[i] < 0xdc00 || units[i] > 0xdfff) goto invalid;
            c = 0x10000 + ((c - 0xd800) << 10) + (units[i] - 0xdc00);
        } else if (c >= 0xdc00 && c <= 0xdfff) goto invalid;
        if (c < 0x80) output[pos++] = (char)c;
        else if (c < 0x800) {
            output[pos++] = (char)(0xc0 | (c >> 6));
            output[pos++] = (char)(0x80 | (c & 0x3f));
        } else if (c < 0x10000) {
            output[pos++] = (char)(0xe0 | (c >> 12));
            output[pos++] = (char)(0x80 | ((c >> 6) & 0x3f));
            output[pos++] = (char)(0x80 | (c & 0x3f));
        } else {
            output[pos++] = (char)(0xf0 | (c >> 18));
            output[pos++] = (char)(0x80 | ((c >> 12) & 0x3f));
            output[pos++] = (char)(0x80 | ((c >> 6) & 0x3f));
            output[pos++] = (char)(0x80 | (c & 0x3f));
        }
    }
    output[pos] = '\0';
    (*env)->ReleaseStringChars(env, value, units);
    return output;
invalid:
    free(output);
    (*env)->ReleaseStringChars(env, value, units);
    return NULL;
}

struct render_progress { JNIEnv *env; jobject callback; jmethodID progress, warning, log, error; uint64_t handle; };
static void on_render_event(uint32_t kind, uint32_t row, uint32_t total, const uint16_t *text, size_t length, void *context) {
    struct render_progress *state = context;
    if ((*state->env)->ExceptionCheck(state->env)) return;
    if (kind == 0) {
        (*state->env)->CallVoidMethod(state->env, state->callback, state->progress, (jlong)row, (jlong)total);
    } else if (kind <= 3 && length <= INT32_MAX) {
        jmethodID method = kind == 1 ? state->warning : kind == 2 ? state->log : state->error;
        jstring message = (*state->env)->NewString(state->env, (const jchar *)text, (jsize)length);
        if (message) {
            (*state->env)->CallVoidMethod(state->env, state->callback, method, message);
            (*state->env)->DeleteLocalRef(state->env, message);
        }
    } else {
        (void)pictsumu_android_cancel_request(state->handle);
    }
    if ((*state->env)->ExceptionCheck(state->env)) (void)pictsumu_android_cancel_request(state->handle);
}
static int pictsumu_jni_render(JNIEnv *env, jstring request, jlong handle, jobject progress) {
    if (!env || !request || handle <= 0 || !progress) return 2;
    jclass cls = (*env)->GetObjectClass(env, progress);
    if (!cls) return 2;
    jmethodID progress_method = (*env)->GetMethodID(env, cls, "onProgress", "(JJ)V");
    if (!progress_method) { (*env)->DeleteLocalRef(env, cls); return 2; }
    jmethodID warning_method = (*env)->GetMethodID(env, cls, "onWarning", "(Ljava/lang/String;)V");
    if (!warning_method) { (*env)->DeleteLocalRef(env, cls); return 2; }
    jmethodID log_method = (*env)->GetMethodID(env, cls, "onLog", "(Ljava/lang/String;)V");
    if (!log_method) { (*env)->DeleteLocalRef(env, cls); return 2; }
    jmethodID error_method = (*env)->GetMethodID(env, cls, "onError", "(Ljava/lang/String;)V");
    (*env)->DeleteLocalRef(env, cls);
    if (!error_method) return 2;
    char *path = path_utf8(env, request);
    if (!path) return 2;
    struct render_progress state = { env, progress, progress_method, warning_method, log_method, error_method, (uint64_t)handle };
    int result = pictsumu_android_render(path, (uint64_t)handle, on_render_event, &state);
    free(path);
    return result;
}

/* Kotlin application JNI entry points. The renderer exposes only a C ABI. */

JNIEXPORT jint JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_recoverWork(JNIEnv *env, jclass cls, jstring directory) {
    (void)cls;
    if (!directory) return 2;
    char *path = path_utf8(env, directory);
    if (!path) return 2;
    int result = pictsumu_android_recover_work(path);
    free(path);
    return result;
}

JNIEXPORT jlong JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_createCancelHandle(JNIEnv *env, jclass cls) {
    (void)env; (void)cls;
    return (jlong)pictsumu_android_cancel_create();
}
JNIEXPORT jint JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_cancelHandle(JNIEnv *env, jclass cls, jlong handle) {
    (void)env; (void)cls;
    return handle <= 0 ? 1 : pictsumu_android_cancel_request((uint64_t)handle);
}
JNIEXPORT jint JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_releaseCancelHandle(JNIEnv *env, jclass cls, jlong handle) {
    (void)env; (void)cls;
    return handle <= 0 ? 1 : pictsumu_android_cancel_release((uint64_t)handle);
}
JNIEXPORT jint JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_render(JNIEnv *env, jclass cls, jstring request, jlong handle, jobject events) {
    (void)cls;
    return pictsumu_jni_render(env, request, handle, events);
}

struct thumbnail_progress { struct render_progress base; jmethodID result; };
static void on_thumbnail_result(uint64_t source_width, uint64_t source_height, uint32_t width, uint32_t height, void *context) {
    struct thumbnail_progress *state = context;
    if (!(*state->base.env)->ExceptionCheck(state->base.env))
        (*state->base.env)->CallVoidMethod(state->base.env, state->base.callback, state->result,
                                          (jlong)source_width, (jlong)source_height, (jlong)width, (jlong)height);
}
JNIEXPORT jint JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_thumbnail(JNIEnv *env, jclass cls, jstring request, jlong handle, jobject events) {
    (void)cls;
    if (!request || handle <= 0 || !events) return 2;
    jclass type = (*env)->GetObjectClass(env, events);
    if (!type) return 2;
    struct thumbnail_progress state = {0};
    state.base.env = env; state.base.callback = events; state.base.handle = (uint64_t)handle;
    state.base.progress = (*env)->GetMethodID(env, type, "onProgress", "(JJ)V");
    if (!state.base.progress) goto invalid;
    state.base.warning = (*env)->GetMethodID(env, type, "onWarning", "(Ljava/lang/String;)V");
    if (!state.base.warning) goto invalid;
    state.base.log = (*env)->GetMethodID(env, type, "onLog", "(Ljava/lang/String;)V");
    if (!state.base.log) goto invalid;
    state.base.error = (*env)->GetMethodID(env, type, "onError", "(Ljava/lang/String;)V");
    if (!state.base.error) goto invalid;
    state.result = (*env)->GetMethodID(env, type, "onThumbnailResult", "(JJJJ)V");
    if (!state.result) goto invalid;
    (*env)->DeleteLocalRef(env, type);
    char *path = path_utf8(env, request);
    if (!path) return 2;
    int status = pictsumu_android_thumbnail(path, (uint64_t)handle, on_render_event, on_thumbnail_result, &state);
    free(path);
    return status;
invalid:
    (*env)->DeleteLocalRef(env, type);
    return 2;
}

struct text_bounds_progress { struct render_progress base; jmethodID result; };
static void on_text_bounds_result(int64_t left, int64_t top, int64_t right, int64_t bottom, uint64_t line_height, uint64_t last_base_line, const int32_t *starts, const int64_t *ends, size_t count, void *context) {
    struct text_bounds_progress *state = context;
    JNIEnv *env = state->base.env;
    if ((*env)->ExceptionCheck(env) || count > INT32_MAX) return;
    jintArray start_array = (*env)->NewIntArray(env, (jsize)count);
    if (!start_array) return;
    jlongArray end_array = (*env)->NewLongArray(env, (jsize)count);
    if (end_array) {
        (*env)->SetIntArrayRegion(env, start_array, 0, (jsize)count, (const jint *)starts);
        if (!(*env)->ExceptionCheck(env))
            (*env)->SetLongArrayRegion(env, end_array, 0, (jsize)count, (const jlong *)ends);
        if (!(*env)->ExceptionCheck(env))
            (*env)->CallVoidMethod(env, state->base.callback, state->result,
                (jlong)left, (jlong)top, (jlong)right, (jlong)bottom, (jlong)line_height,
                (jlong)last_base_line, start_array, end_array);
        (*env)->DeleteLocalRef(env, end_array);
    }
    (*env)->DeleteLocalRef(env, start_array);
}
JNIEXPORT jint JNICALL
Java_dev_ponkotuapps_picTsumu_appAndroid_engine_NativeBridge_textBounds(JNIEnv *env, jclass cls, jstring request, jlong handle, jobject events) {
    (void)cls;
    if (!request || handle <= 0 || !events) return 2;
    jclass type = (*env)->GetObjectClass(env, events);
    if (!type) return 2;
    struct text_bounds_progress state = {0};
    state.base.env = env; state.base.callback = events; state.base.handle = (uint64_t)handle;
    state.base.progress = (*env)->GetMethodID(env, type, "onProgress", "(JJ)V");
    if (!state.base.progress) goto invalid;
    state.base.warning = (*env)->GetMethodID(env, type, "onWarning", "(Ljava/lang/String;)V");
    if (!state.base.warning) goto invalid;
    state.base.log = (*env)->GetMethodID(env, type, "onLog", "(Ljava/lang/String;)V");
    if (!state.base.log) goto invalid;
    state.base.error = (*env)->GetMethodID(env, type, "onError", "(Ljava/lang/String;)V");
    if (!state.base.error) goto invalid;
    state.result = (*env)->GetMethodID(env, type, "onTextBoundsResult", "(JJJJJJ[I[J)V");
    if (!state.result) goto invalid;
    (*env)->DeleteLocalRef(env, type);
    char *path = path_utf8(env, request);
    if (!path) return 2;
    int status = pictsumu_android_text_bounds(path, (uint64_t)handle, on_render_event, on_text_bounds_result, &state);
    free(path);
    return status;
invalid:
    (*env)->DeleteLocalRef(env, type);
    return 2;
}

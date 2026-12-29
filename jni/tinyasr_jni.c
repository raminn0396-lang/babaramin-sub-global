#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <android/log.h>
#include "tinyasr.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "BabaRaminJNI", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "BabaRaminJNI", __VA_ARGS__)

JNIEXPORT jlong JNICALL
Java_com_babaramin_sub_TinyAsrNative_nativeLoad(JNIEnv *env, jclass clazz,
                                                jstring asrPath, jstring vadPath) {
    const char *asr = (*env)->GetStringUTFChars(env, asrPath, NULL);
    const char *vad = (*env)->GetStringUTFChars(env, vadPath, NULL);
    char err[512] = {0};
    tinyasr_models *m = tinyasr_load_file(asr, vad, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, asrPath, asr);
    (*env)->ReleaseStringUTFChars(env, vadPath, vad);
    if (!m) {
        LOGE("tinyasr_load_file failed: %s", err);
        return 0;
    }
    tinyasr_set_threads(m, 4);
    LOGI("tinyasr_load_file OK");
    return (jlong)(intptr_t)m;
}

JNIEXPORT void JNICALL
Java_com_babaramin_sub_TinyAsrNative_nativeFree(JNIEnv *env, jclass clazz, jlong handle) {
    if (handle != 0) {
        tinyasr_free((tinyasr_models *)(intptr_t)handle);
    }
}

JNIEXPORT jstring JNICALL
Java_com_babaramin_sub_TinyAsrNative_nativeTranscribe(JNIEnv *env, jclass clazz,
                                                      jlong handle, jstring langJ,
                                                      jfloatArray pcmArray) {
    tinyasr_models *m = (tinyasr_models *)(intptr_t)handle;
    if (!m) return (*env)->NewStringUTF(env, "[]");

    const char *lang = (*env)->GetStringUTFChars(env, langJ, NULL);
    char err[512] = {0};
    tinyasr_file *f = tinyasr_file_new(m, lang, 4, err, sizeof(err));
    (*env)->ReleaseStringUTFChars(env, langJ, lang);
    if (!f) {
        LOGE("tinyasr_file_new failed: %s", err);
        return (*env)->NewStringUTF(env, "[]");
    }

    jsize total = (*env)->GetArrayLength(env, pcmArray);
    jfloat *pcm = (*env)->GetFloatArrayElements(env, pcmArray, NULL);

    size_t cap = 4096;
    size_t used = 0;
    char *buf = malloc(cap);
    buf[used++] = '[';
    int first = 1;

    size_t chunk = 16000;
    for (size_t off = 0; off < (size_t)total; off += chunk) {
        size_t len = (off + chunk <= (size_t)total) ? chunk : ((size_t)total - off);
        tinyasr_file_push(f, pcm + off, len);
        const char *out;
        while ((out = tinyasr_file_next(f)) != NULL) {
            size_t olen = strlen(out);
            if (olen > 2) {
                const char *inner = out + 1;
                size_t ilen = olen - 2;
                while (used + ilen + 8 > cap) {
                    cap *= 2;
                    buf = realloc(buf, cap);
                }
                if (!first) buf[used++] = ',';
                memcpy(buf + used, inner, ilen);
                used += ilen;
                first = 0;
            }
        }
    }
    tinyasr_file_finish(f);
    const char *out;
    while ((out = tinyasr_file_next(f)) != NULL) {
        size_t olen = strlen(out);
        if (olen > 2) {
            const char *inner = out + 1;
            size_t ilen = olen - 2;
            while (used + ilen + 8 > cap) {
                cap *= 2;
                buf = realloc(buf, cap);
            }
            if (!first) buf[used++] = ',';
            memcpy(buf + used, inner, ilen);
            used += ilen;
            first = 0;
        }
    }
    buf[used++] = ']';
    buf[used] = '\0';

    (*env)->ReleaseFloatArrayElements(env, pcmArray, pcm, JNI_ABORT);
    tinyasr_file_free(f);

    jstring res = (*env)->NewStringUTF(env, buf);
    free(buf);
    return res;
}

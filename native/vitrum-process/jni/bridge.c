/* Candidate bridge: JNI argument handling only; process ownership is in Rust. */
#include <jni.h>
#include <stddef.h>

extern int vitrum_spawn(const char *, const char *, const char *, const char *, int);
extern int vitrum_alive(int);
extern void vitrum_stop(int);

JNIEXPORT jint JNICALL Java_app_rayclient_RustNativeCandidate_spawn(
        JNIEnv *env, jclass cls, jstring exe, jstring cfg, jstring assets, jstring log, jint fd) {
    (void)cls;
    if (!exe || !cfg || !assets || !log) return -1;
    const char *e = NULL, *c = NULL, *a = NULL, *l = NULL;
    jint result = -1;
    if (!(e = (*env)->GetStringUTFChars(env, exe, NULL))) goto cleanup;
    if (!(c = (*env)->GetStringUTFChars(env, cfg, NULL))) goto cleanup;
    if (!(a = (*env)->GetStringUTFChars(env, assets, NULL))) goto cleanup;
    if (!(l = (*env)->GetStringUTFChars(env, log, NULL))) goto cleanup;
    result = vitrum_spawn(e, c, a, l, fd);
cleanup:
    if (l) (*env)->ReleaseStringUTFChars(env, log, l);
    if (a) (*env)->ReleaseStringUTFChars(env, assets, a);
    if (c) (*env)->ReleaseStringUTFChars(env, cfg, c);
    if (e) (*env)->ReleaseStringUTFChars(env, exe, e);
    return result;
}
JNIEXPORT jboolean JNICALL Java_app_rayclient_RustNativeCandidate_alive(JNIEnv *env, jclass cls, jint handle) {
    (void)env; (void)cls;
    return vitrum_alive(handle) ? JNI_TRUE : JNI_FALSE;
}
JNIEXPORT void JNICALL Java_app_rayclient_RustNativeCandidate_stop(JNIEnv *env, jclass cls, jint handle) {
    (void)env; (void)cls;
    vitrum_stop(handle);
}

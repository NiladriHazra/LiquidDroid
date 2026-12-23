#include <jni.h>
#include <stdint.h>
#include <stdlib.h>

extern int32_t liquiddroid_decimate(const int64_t *, const double *, int32_t, int32_t, int32_t *);

JNIEXPORT jintArray JNICALL
Java_dev_liquiddroid_series_NativeSeries_selectIndices(
    JNIEnv *env, jclass cls, jlongArray times, jdoubleArray values, jint columns
) {
    (void)cls;
    if (!times || !values || columns <= 0) return NULL;
    jsize n = (*env)->GetArrayLength(env, times);
    if (n <= 0 || n != (*env)->GetArrayLength(env, values)
        || (size_t)n > PTRDIFF_MAX / sizeof(jlong)) return NULL;

    // Copy instead of pinning the Java heap or borrowing mutable VM buffers from Rust.
    jlong *ts = malloc((size_t)n * sizeof(*ts));
    jdouble *vs = malloc((size_t)n * sizeof(*vs));
    jint *out = calloc((size_t)n, sizeof(*out));
    jintArray result = NULL;
    if (!ts || !vs || !out) goto done;
    (*env)->GetLongArrayRegion(env, times, 0, n, ts);
    if ((*env)->ExceptionCheck(env)) goto done;
    (*env)->GetDoubleArrayRegion(env, values, 0, n, vs);
    if ((*env)->ExceptionCheck(env)) goto done;
    jint used = liquiddroid_decimate((const int64_t *)ts, vs, n, columns, out);
    if (used <= 0 || used > n) goto done;
    result = (*env)->NewIntArray(env, used);
    if (result) (*env)->SetIntArrayRegion(env, result, 0, used, out);
done:
    free(out);
    free(vs);
    free(ts);
    return result;
}

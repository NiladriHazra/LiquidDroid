// SPDX-License-Identifier: Apache-2.0
// Use the NDK's typed JNIEnv dispatch instead of hard-coding function table offsets in Rust.
#include <android/hardware_buffer.h>
#include <android/hardware_buffer_jni.h>
#include <jni.h>
#include <stdint.h>

_Static_assert(sizeof(AHardwareBuffer_Desc) == 40, "Unexpected NDK descriptor size");
_Static_assert(sizeof(jint) == sizeof(int32_t), "Unexpected JNI int size");

int32_t rd_array_length(JNIEnv *env, jintArray out) {
    return (*env)->GetArrayLength(env, out);
}

jboolean rd_copy_pixels(JNIEnv *env, jintArray out, jint count, const jint *pixels) {
    (*env)->SetIntArrayRegion(env, out, 0, count, pixels);
    return (*env)->ExceptionCheck(env) ? JNI_FALSE : JNI_TRUE;
}

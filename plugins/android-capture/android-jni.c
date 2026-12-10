#include "android-capture.h"

#include <android/native_window_jni.h>

static JavaVM *java_vm;
static jclass capture_class;

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM *vm, void *reserved)
{
	UNUSED_PARAMETER(reserved);
	JNIEnv *env = NULL;

	if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK)
		return JNI_ERR;

	jclass local = (*env)->FindClass(env, "org/obsproject/studio/ObsCapture");
	if (!local)
		return JNI_ERR;

	capture_class = (*env)->NewGlobalRef(env, local);
	(*env)->DeleteLocalRef(env, local);
	java_vm = vm;
	return JNI_VERSION_1_6;
}

static JNIEnv *attach(bool *attached)
{
	JNIEnv *env = NULL;
	*attached = false;

	if (!java_vm)
		return NULL;

	if ((*java_vm)->GetEnv(java_vm, (void **)&env, JNI_VERSION_1_6) == JNI_OK)
		return env;

	if ((*java_vm)->AttachCurrentThread(java_vm, &env, NULL) != JNI_OK)
		return NULL;

	*attached = true;
	return env;
}

static void detach(bool attached)
{
	if (attached)
		(*java_vm)->DetachCurrentThread(java_vm);
}

static void call_void(const char *name)
{
	bool attached;
	JNIEnv *env = attach(&attached);
	if (!env)
		return;

	jmethodID method = (*env)->GetStaticMethodID(env, capture_class, name, "()V");
	if (method)
		(*env)->CallStaticVoidMethod(env, capture_class, method);
	if ((*env)->ExceptionCheck(env)) {
		(*env)->ExceptionDescribe(env);
		(*env)->ExceptionClear(env);
	}

	detach(attached);
}

void android_jni_video_start(void)
{
	call_void("startVideo");
}

void android_jni_video_stop(void)
{
	call_void("stopVideo");
}

void android_jni_audio_start(void)
{
	call_void("startAudio");
}

void android_jni_audio_stop(void)
{
	call_void("stopAudio");
}

void android_jni_request_access(void)
{
	call_void("requestAccess");
}

int android_jni_display_rotation(void)
{
	bool attached;
	JNIEnv *env = attach(&attached);
	if (!env)
		return 0;

	int rotation = 0;
	jmethodID method = (*env)->GetStaticMethodID(env, capture_class, "displayRotation", "()I");
	if (method)
		rotation = (*env)->CallStaticIntMethod(env, capture_class, method);
	if ((*env)->ExceptionCheck(env))
		(*env)->ExceptionClear(env);

	detach(attached);
	return rotation;
}

JNIEXPORT jobject JNICALL Java_org_obsproject_studio_ObsCapture_nativeCreateSurface(JNIEnv *env, jclass cls,
										    jint width, jint height)
{
	UNUSED_PARAMETER(cls);
	ANativeWindow *window = android_screen_resize(width, height);
	return window ? ANativeWindow_toSurface(env, window) : NULL;
}

JNIEXPORT void JNICALL Java_org_obsproject_studio_ObsCapture_nativeAudio(JNIEnv *env, jclass cls, jobject buffer,
									 jint frames, jint sample_rate)
{
	UNUSED_PARAMETER(cls);
	const void *data = (*env)->GetDirectBufferAddress(env, buffer);
	if (data && frames > 0)
		android_output_audio_data(data, (uint32_t)frames, (uint32_t)sample_rate);
}

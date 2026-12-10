#pragma once

#include <jni.h>
#include <obs-module.h>

#include <android/native_window.h>

void android_output_audio_data(const void *data, uint32_t frames, uint32_t sample_rate);

void android_jni_video_start(void);
void android_jni_video_stop(void);
void android_jni_audio_start(void);
void android_jni_audio_stop(void);
void android_jni_request_access(void);
int android_jni_display_rotation(void);

ANativeWindow *android_screen_resize(int width, int height);

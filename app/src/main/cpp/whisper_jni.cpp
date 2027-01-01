#include <jni.h>
#include <string>
#include <vector>
#include "whisper.h"

extern "C" {

JNIEXPORT jlong JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_initContext(
        JNIEnv *env, jobject, jstring modelPath) {
    const char *path = env->GetStringUTFChars(modelPath, nullptr);
    whisper_context_params params = whisper_context_default_params();
    params.use_gpu = false;
    whisper_context *context = whisper_init_from_file_with_params(path, params);
    env->ReleaseStringUTFChars(modelPath, path);
    return reinterpret_cast<jlong>(context);
}

JNIEXPORT void JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_freeContext(
        JNIEnv *, jobject, jlong contextPtr) {
    auto *context = reinterpret_cast<whisper_context *>(contextPtr);
    if (context != nullptr) {
        whisper_free(context);
    }
}

JNIEXPORT jint JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_transcribe(
        JNIEnv *env, jobject, jlong contextPtr, jfloatArray samples, jstring language,
        jint threads, jstring initialPrompt, jboolean translate) {
    auto *context = reinterpret_cast<whisper_context *>(contextPtr);
    if (context == nullptr) {
        return -1;
    }

    const jsize sampleCount = env->GetArrayLength(samples);
    std::vector<float> pcm(static_cast<size_t>(sampleCount));
    env->GetFloatArrayRegion(samples, 0, sampleCount, pcm.data());

    whisper_full_params params = whisper_full_default_params(WHISPER_SAMPLING_GREEDY);
    params.print_realtime = false;
    params.print_progress = false;
    params.print_timestamps = false;
    params.print_special = false;
    params.translate = translate == JNI_TRUE;
    params.single_segment = false;
    params.no_timestamps = false;
    params.n_threads = threads > 0 ? threads : 4;

    const char *lang = env->GetStringUTFChars(language, nullptr);
    params.language = lang;

    const char *prompt = nullptr;
    if (initialPrompt != nullptr) {
        prompt = env->GetStringUTFChars(initialPrompt, nullptr);
        params.initial_prompt = prompt;
    }

    const int result = whisper_full(context, params, pcm.data(), sampleCount);

    env->ReleaseStringUTFChars(language, lang);
    if (initialPrompt != nullptr && prompt != nullptr) {
        env->ReleaseStringUTFChars(initialPrompt, prompt);
    }
    return result;
}

JNIEXPORT jint JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_segmentCount(
        JNIEnv *, jobject, jlong contextPtr) {
    auto *context = reinterpret_cast<whisper_context *>(contextPtr);
    return context == nullptr ? 0 : whisper_full_n_segments(context);
}

JNIEXPORT jstring JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_segmentText(
        JNIEnv *env, jobject, jlong contextPtr, jint index) {
    auto *context = reinterpret_cast<whisper_context *>(contextPtr);
    if (context == nullptr) {
        return env->NewStringUTF("");
    }
    const char *text = whisper_full_get_segment_text(context, index);
    return env->NewStringUTF(text == nullptr ? "" : text);
}

JNIEXPORT jlong JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_segmentStartMs(
        JNIEnv *, jobject, jlong contextPtr, jint index) {
    auto *context = reinterpret_cast<whisper_context *>(contextPtr);
    return context == nullptr ? 0 : whisper_full_get_segment_t0(context, index) * 10;
}

JNIEXPORT jlong JNICALL
Java_info_proteo_cupcakelims_transcription_data_WhisperNative_segmentEndMs(
        JNIEnv *, jobject, jlong contextPtr, jint index) {
    auto *context = reinterpret_cast<whisper_context *>(contextPtr);
    return context == nullptr ? 0 : whisper_full_get_segment_t1(context, index) * 10;
}

}

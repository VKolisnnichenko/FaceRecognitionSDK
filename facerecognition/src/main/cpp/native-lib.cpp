#include <jni.h>
#include <vector>
#include <cmath>
#include <algorithm>

extern "C"
JNIEXPORT jfloat JNICALL
Java_com_vkolisnichenko_facerecognition_FaceRecognitionSDK_verifyFaceNative(
        JNIEnv* env,
        jobject thiz,
        jfloatArray new_embedding_jni,
        jfloatArray centroid_embedding_jni) {

    jfloat* new_emb = env->GetFloatArrayElements(new_embedding_jni, nullptr);
    jfloat* centroid_emb = env->GetFloatArrayElements(centroid_embedding_jni, nullptr);

    int vector_length = 512;

    float dot_product = 0.0f;
    float norm_a = 0.0f;
    float norm_b = 0.0f;

    for (int i = 0; i < vector_length; ++i) {
        dot_product += new_emb[i] * centroid_emb[i];
        norm_a += new_emb[i] * new_emb[i];
        norm_b += centroid_emb[i] * centroid_emb[i];
    }

    env->ReleaseFloatArrayElements(new_embedding_jni, new_emb, JNI_ABORT);
    env->ReleaseFloatArrayElements(centroid_embedding_jni, centroid_emb, JNI_ABORT);

    if (norm_a == 0.0f || norm_b == 0.0f) return 0.0f;

    float cosine_similarity = dot_product / (std::sqrt(norm_a) * std::sqrt(norm_b));

    float confidence = (cosine_similarity + 1.0f) / 2.0f * 100.0f;

    return confidence;
}
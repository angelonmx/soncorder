/*
 * Puente JNI hacia el codificador MP3 libre Shine (LGPL-2.1).
 * La app graba en PCM y este codificador produce el MP3.
 */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "shine/shine.h"

typedef struct {
  shine_t shine;
  int samples_per_pass;
  int channels;
} mp3_encoder_t;

JNIEXPORT jlong JNICALL
Java_com_angelonmx_soncorder_audio_encode_Mp3EncoderNative_open(
    JNIEnv *env, jclass clazz, jint sampleRate, jint channels, jint bitrateKbps) {
  shine_config_t config;
  memset(&config, 0, sizeof(config));
  shine_set_config_mpeg_defaults(&config.mpeg);
  config.wave.samplerate = sampleRate;
  config.wave.channels = channels;
  config.mpeg.bitrate = bitrateKbps;
  config.mpeg.mode = (channels == 1) ? SHINE_MONO : SHINE_JOINT_STEREO;
  if (shine_check_config(config.wave.samplerate, config.mpeg.bitrate) < 0) {
    return 0;
  }
  shine_t s = shine_initialise(&config);
  if (s == NULL) {
    return 0;
  }
  mp3_encoder_t *e = (mp3_encoder_t *) malloc(sizeof(mp3_encoder_t));
  if (e == NULL) {
    shine_close(s);
    return 0;
  }
  e->shine = s;
  e->channels = channels;
  e->samples_per_pass = shine_samples_per_pass(s);
  return (jlong) (intptr_t) e;
}

JNIEXPORT jint JNICALL
Java_com_angelonmx_soncorder_audio_encode_Mp3EncoderNative_samplesPerPass(
    JNIEnv *env, jclass clazz, jlong handle) {
  mp3_encoder_t *e = (mp3_encoder_t *) (intptr_t) handle;
  if (e == NULL) return 0;
  return (jint) e->samples_per_pass;
}

JNIEXPORT jbyteArray JNICALL
Java_com_angelonmx_soncorder_audio_encode_Mp3EncoderNative_encode(
    JNIEnv *env, jclass clazz, jlong handle, jshortArray pcm, jint sampleCount) {
  mp3_encoder_t *e = (mp3_encoder_t *) (intptr_t) handle;
  if (e == NULL) return NULL;
  int needed = e->samples_per_pass * e->channels;
  if (sampleCount != needed) return NULL;

  jshort *samples = (*env)->GetShortArrayElements(env, pcm, NULL);
  if (samples == NULL) return NULL;
  int written = 0;
  unsigned char *data = shine_encode_buffer_interleaved(
      e->shine, (int16_t *) samples, &written);
  (*env)->ReleaseShortArrayElements(env, pcm, samples, JNI_ABORT);

  if (written <= 0 || data == NULL) {
    return (*env)->NewByteArray(env, 0);
  }
  jbyteArray out = (*env)->NewByteArray(env, written);
  if (out != NULL) {
    (*env)->SetByteArrayRegion(env, out, 0, written, (const jbyte *) data);
  }
  return out;
}

JNIEXPORT jbyteArray JNICALL
Java_com_angelonmx_soncorder_audio_encode_Mp3EncoderNative_flush(
    JNIEnv *env, jclass clazz, jlong handle) {
  mp3_encoder_t *e = (mp3_encoder_t *) (intptr_t) handle;
  if (e == NULL) return NULL;
  int written = 0;
  unsigned char *data = shine_flush(e->shine, &written);
  if (written <= 0 || data == NULL) {
    return (*env)->NewByteArray(env, 0);
  }
  jbyteArray out = (*env)->NewByteArray(env, written);
  if (out != NULL) {
    (*env)->SetByteArrayRegion(env, out, 0, written, (const jbyte *) data);
  }
  return out;
}

JNIEXPORT void JNICALL
Java_com_angelonmx_soncorder_audio_encode_Mp3EncoderNative_close(
    JNIEnv *env, jclass clazz, jlong handle) {
  mp3_encoder_t *e = (mp3_encoder_t *) (intptr_t) handle;
  if (e == NULL) return;
  shine_close(e->shine);
  free(e);
}

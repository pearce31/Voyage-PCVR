/* Voyage PCVR — thin JNI bridge to ALVR's client library (libalvr_client_core.so, ALVR v20.8.0).
   No libc: everything else (GL, timing, input) lives in Java. Built with clang for aarch64 Android. */
#include <stdint.h>
#include <stdbool.h>
#include <stddef.h>
#include <jni.h>

#define HIDDEN __attribute__((visibility("hidden")))
HIDDEN void *memset(void *d, int c, size_t n) { unsigned char *p = d; while (n--) *p++ = (unsigned char)c; return d; }
HIDDEN void *memcpy(void *d, const void *s, size_t n) { unsigned char *a = d; const unsigned char *b = s; while (n--) *a++ = *b++; return d; }

/* ---- ALVR C API (layouts from alvr/client_core/src/c_api.rs @ v20.8.0) ---- */
typedef struct { float x, y, z, w; } AlvrQuat;
typedef struct { AlvrQuat orientation; float position[3]; } AlvrPose;                 /* 28 */
typedef struct { float left, right, up, down; } AlvrFov;                               /* 16 */
typedef struct { AlvrPose pose; AlvrFov fov; } AlvrViewParams;                         /* 44 */
typedef struct { uint64_t device_id; AlvrPose pose; float linear_velocity[3]; float angular_velocity[3]; } AlvrDeviceMotion; /* 64 */
typedef struct { AlvrPose pose; AlvrFov fov; uint32_t swapchain_index; } AlvrViewInput; /* 48 */
typedef struct {
  uint32_t default_view_width, default_view_height; bool external_decoder;
  const float *refresh_rates; int32_t refresh_rates_count;
  bool foveated_encoding, encoder_high_profile, encoder_10_bits, encoder_av1;
} AlvrClientCapabilities;
typedef struct {
  uint32_t view_resolution_width, view_resolution_height;
  const uint32_t **swapchain_textures; uint32_t swapchain_length;
  bool enable_foveation;
  float foveation_center_size_x, foveation_center_size_y, foveation_center_shift_x, foveation_center_shift_y,
        foveation_edge_ratio_x, foveation_edge_ratio_y;
} AlvrStreamConfig;
typedef struct { uint32_t tag; union { bool binary; float scalar; } v; } AlvrButtonValue; /* repr(C) enum */
typedef struct { _Alignas(8) unsigned char raw[64]; } AlvrEventBuf;  /* repr(u8) enum: union of {u8 tag, fields...} */

extern void alvr_initialize_android_context(void *vm, void *ctx);
extern void alvr_initialize(AlvrClientCapabilities caps);
extern void alvr_destroy(void);
extern void alvr_resume(void);
extern void alvr_pause(void);
extern bool alvr_poll_event(AlvrEventBuf *ev);
extern uint64_t alvr_get_settings_json(char *buf);
extern uint64_t alvr_hud_message(char *buf);
extern void alvr_send_battery(uint64_t id, float gauge, bool plugged);
extern void alvr_send_active_interaction_profile(uint64_t device_id, uint64_t profile_id);
extern void alvr_send_button(uint64_t path_id, AlvrButtonValue value);
extern void alvr_send_tracking(uint64_t ts, const AlvrViewParams *views, const AlvrDeviceMotion *motions, uint64_t count,
                               const AlvrPose *const *hand_skeletons, const AlvrPose *const *eye_gazes);
extern uint64_t alvr_get_head_prediction_offset_ns(void);
extern uint64_t alvr_get_tracker_prediction_offset_ns(void);
extern void alvr_report_submit(uint64_t ts, uint64_t vsync_queue_ns);
extern int64_t alvr_get_frame(AlvrViewParams *views, void **out_buffer);
extern uint64_t alvr_path_string_to_id(const char *path);
extern void alvr_initialize_opengl(void);
extern void alvr_destroy_opengl(void);
extern void alvr_resume_opengl(uint32_t w, uint32_t h, const uint32_t **swapchains, uint32_t len, bool srgb);
extern void alvr_pause_opengl(void);
extern void alvr_update_hud_message_opengl(const char *msg);
extern void alvr_start_stream_opengl(AlvrStreamConfig cfg);
extern void alvr_render_lobby_opengl(const AlvrViewInput *inputs);
extern void alvr_render_stream_opengl(void *hw_buffer, const uint32_t *indices);
extern void alvr_request_idr(void);

static JavaVM *g_vm;
static jobject g_ctx;
static float g_rates[1];
static char g_text[65536];

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *r) { g_vm = vm; return JNI_VERSION_1_6; }

#define FN(name) Java_com_pearce_voyagepcvr_Native_##name

JNIEXPORT void JNICALL FN(initialize)(JNIEnv *env, jclass c, jobject ctx, jint vw, jint vh, jfloat rate) {
  g_ctx = (*env)->NewGlobalRef(env, ctx);
  alvr_initialize_android_context((void *)g_vm, (void *)g_ctx);
  g_rates[0] = rate;
  AlvrClientCapabilities caps;
  memset(&caps, 0, sizeof caps);
  caps.default_view_width = (uint32_t)vw; caps.default_view_height = (uint32_t)vh;
  caps.external_decoder = false;
  caps.refresh_rates = g_rates; caps.refresh_rates_count = 1;
  caps.foveated_encoding = true; caps.encoder_high_profile = true; caps.encoder_10_bits = true; caps.encoder_av1 = true;
  alvr_initialize(caps);
}
JNIEXPORT void JNICALL FN(destroy)(JNIEnv *e, jclass c) { alvr_destroy(); }
JNIEXPORT void JNICALL FN(resume)(JNIEnv *e, jclass c) { alvr_resume(); }
JNIEXPORT void JNICALL FN(pause)(JNIEnv *e, jclass c) { alvr_pause(); }
JNIEXPORT void JNICALL FN(initGL)(JNIEnv *e, jclass c) { alvr_initialize_opengl(); }
JNIEXPORT void JNICALL FN(destroyGL)(JNIEnv *e, jclass c) { alvr_destroy_opengl(); }
JNIEXPORT void JNICALL FN(pauseGL)(JNIEnv *e, jclass c) { alvr_pause_opengl(); }
JNIEXPORT void JNICALL FN(requestIdr)(JNIEnv *e, jclass c) { alvr_request_idr(); }

static uint32_t g_lobbyTex[2], g_streamTex[2];
JNIEXPORT void JNICALL FN(resumeGL)(JNIEnv *e, jclass c, jint w, jint h, jint texL, jint texR) {
  g_lobbyTex[0] = (uint32_t)texL; g_lobbyTex[1] = (uint32_t)texR;
  const uint32_t *sc[2] = { &g_lobbyTex[0], &g_lobbyTex[1] };
  alvr_resume_opengl((uint32_t)w, (uint32_t)h, sc, 1, true);
}

/* returns event tag (0 Hud,1 Started,2 Stopped,3 Haptics,4 DecoderConfig,5 FrameReady) or -1; fills out[] */
JNIEXPORT jint JNICALL FN(pollEvent)(JNIEnv *env, jclass c, jfloatArray out) {
  AlvrEventBuf ev;
  memset(&ev, 0, sizeof ev);
  if (!alvr_poll_event(&ev)) return -1;
  int tag = ev.raw[0];
  float f[6] = {0, 0, 0, 0, 0, 0};
  if (tag == 1) {                    /* {u8 tag; u32 w; u32 h; f32 rate; bool ffe} */
    uint32_t w, h; float r;
    memcpy(&w, ev.raw + 4, 4); memcpy(&h, ev.raw + 8, 4); memcpy(&r, ev.raw + 12, 4);
    f[0] = (float)w; f[1] = (float)h; f[2] = r; f[3] = ev.raw[16] ? 1.f : 0.f;
  } else if (tag == 3) {             /* {u8 tag; u64 id; f32 dur; f32 freq; f32 amp} */
    uint64_t id; float d, fr, a;
    memcpy(&id, ev.raw + 8, 8); memcpy(&d, ev.raw + 16, 4); memcpy(&fr, ev.raw + 20, 4); memcpy(&a, ev.raw + 24, 4);
    f[0] = (float)(id & 0xffffff); f[1] = d; f[2] = fr; f[3] = a;
    memcpy(&f[4], &id, 8);           /* full id in f[4..5] bits */
  }
  (*env)->SetFloatArrayRegion(env, out, 0, 6, f);
  return tag;
}

JNIEXPORT jstring JNICALL FN(hudMessage)(JNIEnv *env, jclass c) {
  uint64_t n = alvr_hud_message(NULL);
  if (n == 0 || n >= sizeof g_text) return (*env)->NewStringUTF(env, "");
  alvr_hud_message(g_text); g_text[n - 1 < sizeof g_text ? n : sizeof g_text - 1] = 0;
  return (*env)->NewStringUTF(env, g_text);
}
JNIEXPORT void JNICALL FN(updateHudGL)(JNIEnv *env, jclass c, jstring s) {
  const char *t = (*env)->GetStringUTFChars(env, s, NULL);
  alvr_update_hud_message_opengl(t);
  (*env)->ReleaseStringUTFChars(env, s, t);
}
JNIEXPORT jstring JNICALL FN(settingsJson)(JNIEnv *env, jclass c) {
  uint64_t n = alvr_get_settings_json(NULL);
  if (n == 0 || n >= sizeof g_text) return (*env)->NewStringUTF(env, "{}");
  alvr_get_settings_json(g_text); g_text[n < sizeof g_text ? n : sizeof g_text - 1] = 0;
  return (*env)->NewStringUTF(env, g_text);
}

JNIEXPORT void JNICALL FN(startStream)(JNIEnv *env, jclass c, jint w, jint h, jint texL, jint texR, jfloatArray ffe) {
  g_streamTex[0] = (uint32_t)texL; g_streamTex[1] = (uint32_t)texR;
  static const uint32_t *sc[2];
  sc[0] = &g_streamTex[0]; sc[1] = &g_streamTex[1];
  float f[7]; (*env)->GetFloatArrayRegion(env, ffe, 0, 7, f);
  AlvrStreamConfig cfg;
  memset(&cfg, 0, sizeof cfg);
  cfg.view_resolution_width = (uint32_t)w; cfg.view_resolution_height = (uint32_t)h;
  cfg.swapchain_textures = sc; cfg.swapchain_length = 1;
  cfg.enable_foveation = f[0] > 0.5f;
  cfg.foveation_center_size_x = f[1]; cfg.foveation_center_size_y = f[2];
  cfg.foveation_center_shift_x = f[3]; cfg.foveation_center_shift_y = f[4];
  cfg.foveation_edge_ratio_x = f[5]; cfg.foveation_edge_ratio_y = f[6];
  alvr_start_stream_opengl(cfg);
}

/* returns frame timestamp or -1 */
JNIEXPORT jlong JNICALL FN(renderStream)(JNIEnv *e, jclass c) {
  AlvrViewParams v[2]; void *buf = NULL;
  int64_t ts = alvr_get_frame(v, &buf);
  if (ts == -1) return -1;
  uint32_t idx[2] = {0, 0};
  alvr_render_stream_opengl(buf, idx);
  return (jlong)ts;
}
JNIEXPORT void JNICALL FN(reportSubmit)(JNIEnv *e, jclass c, jlong ts, jlong vsync) { alvr_report_submit((uint64_t)ts, (uint64_t)vsync); }

static void fill_pose(AlvrPose *p, const float *f) {   /* qx qy qz qw px py pz */
  p->orientation.x = f[0]; p->orientation.y = f[1]; p->orientation.z = f[2]; p->orientation.w = f[3];
  p->position[0] = f[4]; p->position[1] = f[5]; p->position[2] = f[6];
}
static void fill_fov(AlvrFov *v, const float *f) { v->left = f[0]; v->right = f[1]; v->up = f[2]; v->down = f[3]; }

/* views: 2 x (pose7 + fov4) = 22 floats */
JNIEXPORT void JNICALL FN(renderLobby)(JNIEnv *env, jclass c, jfloatArray views) {
  float f[22]; (*env)->GetFloatArrayRegion(env, views, 0, 22, f);
  AlvrViewInput in[2];
  memset(in, 0, sizeof in);
  for (int i = 0; i < 2; i++) { fill_pose(&in[i].pose, f + i * 11); fill_fov(&in[i].fov, f + i * 11 + 7); in[i].swapchain_index = 0; }
  alvr_render_lobby_opengl(in);
}

/* views: 22 floats; ids: n device ids; motions: n x (pose7 + lin3 + ang3) */
JNIEXPORT void JNICALL FN(sendTracking)(JNIEnv *env, jclass c, jlong ts, jfloatArray views, jlongArray ids, jfloatArray motions, jint n) {
  float vf[22]; (*env)->GetFloatArrayRegion(env, views, 0, 22, vf);
  AlvrViewParams v[2];
  memset(v, 0, sizeof v);
  for (int i = 0; i < 2; i++) { fill_pose(&v[i].pose, vf + i * 11); fill_fov(&v[i].fov, vf + i * 11 + 7); }
  if (n > 4) n = 4;
  jlong id[4]; float mf[4 * 13];
  (*env)->GetLongArrayRegion(env, ids, 0, n, id);
  (*env)->GetFloatArrayRegion(env, motions, 0, n * 13, mf);
  AlvrDeviceMotion m[4];
  memset(m, 0, sizeof m);
  for (int i = 0; i < n; i++) {
    m[i].device_id = (uint64_t)id[i];
    fill_pose(&m[i].pose, mf + i * 13);
    for (int k = 0; k < 3; k++) { m[i].linear_velocity[k] = mf[i * 13 + 7 + k]; m[i].angular_velocity[k] = mf[i * 13 + 10 + k]; }
  }
  alvr_send_tracking((uint64_t)ts, v, m, (uint64_t)n, NULL, NULL);
}

JNIEXPORT jlong JNICALL FN(pathId)(JNIEnv *env, jclass c, jstring s) {
  const char *t = (*env)->GetStringUTFChars(env, s, NULL);
  uint64_t id = alvr_path_string_to_id(t);
  (*env)->ReleaseStringUTFChars(env, s, t);
  return (jlong)id;
}
JNIEXPORT void JNICALL FN(sendButtonBinary)(JNIEnv *e, jclass c, jlong path, jboolean v) {
  AlvrButtonValue b; memset(&b, 0, sizeof b); b.tag = 0; b.v.binary = v ? true : false; alvr_send_button((uint64_t)path, b);
}
JNIEXPORT void JNICALL FN(sendButtonScalar)(JNIEnv *e, jclass c, jlong path, jfloat v) {
  AlvrButtonValue b; memset(&b, 0, sizeof b); b.tag = 1; b.v.scalar = v; alvr_send_button((uint64_t)path, b);
}
JNIEXPORT void JNICALL FN(sendProfile)(JNIEnv *e, jclass c, jlong dev, jlong prof) { alvr_send_active_interaction_profile((uint64_t)dev, (uint64_t)prof); }
JNIEXPORT void JNICALL FN(sendBattery)(JNIEnv *e, jclass c, jlong dev, jfloat g, jboolean p) { alvr_send_battery((uint64_t)dev, g, p ? true : false); }
JNIEXPORT jlong JNICALL FN(headPredictionNs)(JNIEnv *e, jclass c) { return (jlong)alvr_get_head_prediction_offset_ns(); }
JNIEXPORT jlong JNICALL FN(trackerPredictionNs)(JNIEnv *e, jclass c) { return (jlong)alvr_get_tracker_prediction_offset_ns(); }

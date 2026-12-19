package com.pearce.voyagepcvr;

/* JNI bridge to ALVR's client library (v20.8.0, from PhoneVR 2.0.0-beta). */
public class Native {
  // libvpcvr pulls in libGfxPluginCardboard (C++ runtime for ALVR) and libalvr_client_core as dependencies
  static { System.loadLibrary("vpcvr"); }
  static native void initialize(Object activity, int viewW, int viewH, float refreshRate);
  static native void destroy();
  static native void resume();
  static native void pause();
  static native void initGL();
  static native void destroyGL();
  static native void pauseGL();
  static native void resumeGL(int w, int h, int texL, int texR);
  static native void requestIdr();
  static native int pollEvent(float[] out);
  static native String hudMessage();
  static native void updateHudGL(String msg);
  static native String settingsJson();
  static native void startStream(int w, int h, int texL, int texR, float[] ffe);
  static native long renderStream();
  static native void reportSubmit(long ts, long vsyncQueueNs);
  static native void renderLobby(float[] views);
  static native void sendTracking(long ts, float[] views, long[] ids, float[] motions, int n);
  static native long pathId(String path);
  static native void sendButtonBinary(long path, boolean v);
  static native void sendButtonScalar(long path, float v);
  static native void sendProfile(long device, long profile);
  static native void sendBattery(long device, float gauge, boolean plugged);
  static native long headPredictionNs();
  static native long trackerPredictionNs();
}

package com.pearce.zt;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;

/* ZTE Voyage eye tracking (from vrstream v4): ZTE's own tracker + stock view formula with this phone's
   calibration, auto-zeroed to the fixed view at startup. Two-finger hold (1 s) cycles A/B/C/D/OFF. */
public class Track {
  static final float ACOEF = -6.115563f, BCOEF = 2.632535f;
  static final float WC1 = 4.48E-4f, WC2 = -0.056975f, WC3 = 0.588628f;
  static final float[] DH_D = { 25, 30, 33, 35, 40, 45, 50, 55, 60 };
  static final float[] DH_G = { 1.3f, 1.3f, 1.3f, 1.2f, 1.2f, 1.2f, 1.2f, 1.3f, 1.3f };
  static final float[][] MODES = { {1f,-1f,1f}, {1f,1f,1f}, {-1f,-1f,1f}, {-1f,1f,1f}, {1f,1f,0f} };
  static final String[] MODE_NAMES = { "Tracking: A", "Tracking: B", "Tracking: C", "Tracking: D", "Tracking: OFF (fixed view)" };
  static final float EASE = 0.3f;
  static volatile float dir = 1f, dirV = -1f, gain = 1f;
  static int modeIdx;
  static float viewNow = Float.NaN, zOffset, zCalSum;
  static boolean zCal; static long zCalStart; static int zCalN;
  static long zDoneAt; static boolean zSecond; static float zHold = Float.NaN;
  static boolean started;

  static float g(float d) {
    if (d <= DH_D[0]) return DH_G[0];
    for (int i = 1; i < DH_D.length; i++) if (d <= DH_D[i]) { float t = (d - DH_D[i-1]) / (DH_D[i] - DH_D[i-1]); return DH_G[i-1] + (DH_G[i] - DH_G[i-1]) * t; }
    return DH_G[DH_G.length - 1];
  }
  static float quad(float d) { return WC1 * d * d + WC2 * d + WC3; }

  /* Called every frame with the app's fixed view value; returns the tracked view. */
  public static float view(float base) {
    if (Float.isNaN(viewNow)) viewNow = base;
    long now = android.os.SystemClock.uptimeMillis();
    float target = base;
    if (ZteTrack.active && ZteTrack.I >= 0f && now - ZteTrack.last < 800 && gain > 0f) {
      float Hd = Math.max(20f, Math.min(80f, ZteTrack.H));
      float K = g(Hd) + ACOEF * ZteTrack.I + BCOEF * (1f - ZteTrack.J) - dirV * quad(Hd) - 0.740625f;
      float k = dir * K;
      if (!zCal) {
        if (zCalStart == 0) { zCalStart = now; zCalSum = 0; zCalN = 0; }
        zCalSum += k; zCalN++;
        if (now - zCalStart > 1500) { zOffset = base - zCalSum / zCalN; zCal = true; zDoneAt = now; zHold = Float.NaN; }
        else if (!Float.isNaN(zHold)) target = zHold;   // re-zero: hold the current view while averaging
      } else {
        target = k + zOffset;
        // automatic second zero ~4 s after eyes were first found (same as a manual re-zero)
        if (!zSecond && now - zDoneAt > 2500) { zSecond = true; rezeroHold(viewNow); }
      }
    }
    viewNow += (target - viewNow) * EASE;
    return viewNow;
  }

  static Activity act(Context c) {
    while (c instanceof ContextWrapper) { if (c instanceof Activity) return (Activity) c; c = ((ContextWrapper) c).getBaseContext(); }
    return null;
  }
  public static void startCtx(Context c) { Activity a = act(c); if (a != null) start(a); }

  static java.lang.ref.WeakReference<Activity> hooked;
  static boolean trackerStarting;

  public static synchronized void start(final Activity a) {
    // every new screen (each Artemis/Chiaki stream is a new Activity): fresh zero + gestures on its window
    Activity prev = hooked == null ? null : hooked.get();
    if (prev != a) {
      hooked = new java.lang.ref.WeakReference<Activity>(a);
      zCal = false; zCalStart = 0; zSecond = false; zHold = Float.NaN; viewNow = Float.NaN;
      if (!started) {
        final android.content.SharedPreferences sp = a.getSharedPreferences("voyage3d_track", 0);
        modeIdx = Math.max(0, Math.min(MODES.length - 1, sp.getInt("trackMode", 0)));
        dir = MODES[modeIdx][0]; dirV = MODES[modeIdx][1]; gain = MODES[modeIdx][2];
      }
      started = true;
      hookTwoFingerHold(a);
    }
    if (ZteTrack.active || trackerStarting) return;
    trackerStarting = true;
    new Thread(new Runnable() { public void run() {
      try {
        if (android.os.Build.VERSION.SDK_INT >= 23 && a.checkSelfPermission(android.Manifest.permission.CAMERA) != 0) {
          a.runOnUiThread(new Runnable() { public void run() { a.requestPermissions(new String[]{ android.Manifest.permission.CAMERA }, 7301); } });
          for (int i = 0; i < 600 && a.checkSelfPermission(android.Manifest.permission.CAMERA) != 0; i++) Thread.sleep(500);
          if (a.checkSelfPermission(android.Manifest.permission.CAMERA) != 0) { trackerStarting = false; return; }
        }
        a.runOnUiThread(new Runnable() { public void run() { try { ZteTrack.start(a); } catch (Throwable t) {} trackerStarting = false; } });
      } catch (Throwable t) { trackerStarting = false; }
    }}).start();
  }

  static void rezeroHold(float hold) { zHold = hold; zCal = false; zCalStart = 0; }

  static void rezero(Activity a) {
    rezeroHold(viewNow);
    try { android.widget.Toast.makeText(a, "Tracking re-centered", android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable t) {}
  }

  static void apply() { dir = MODES[modeIdx][0]; dirV = MODES[modeIdx][1]; gain = MODES[modeIdx][2]; zCal = false; zCalStart = 0; zHold = Float.NaN; }

  static void cycleMode(Activity a) {
    modeIdx = (modeIdx + 1) % MODES.length;
    apply();
    a.getSharedPreferences("voyage3d_track", 0).edit().putInt("trackMode", modeIdx).apply();
    try { android.widget.Toast.makeText(a, MODE_NAMES[modeIdx], android.widget.Toast.LENGTH_SHORT).show(); } catch (Throwable t) {}
  }

  static void hookTwoFingerHold(final Activity a) {
    try {
      final android.view.Window w = a.getWindow();
      final android.view.Window.Callback orig = w.getCallback();
      final long[] since = { 0 };
      final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
      final Runnable fire = new Runnable() { public void run() { if (since[0] > 0) { since[0] = 0; rezero(a); } } };
      final Runnable fire3 = new Runnable() { public void run() { if (since[0] > 0) { since[0] = 0; cycleMode(a); } } };
      Object proxy = java.lang.reflect.Proxy.newProxyInstance(android.view.Window.Callback.class.getClassLoader(),
          new Class[]{ android.view.Window.Callback.class }, new java.lang.reflect.InvocationHandler() {
        public Object invoke(Object p, java.lang.reflect.Method m, Object[] args) throws Throwable {
          if ("dispatchTouchEvent".equals(m.getName()) && args != null && args[0] instanceof android.view.MotionEvent) {
            android.view.MotionEvent e = (android.view.MotionEvent) args[0];
            int ac = e.getActionMasked();
            if (ac == android.view.MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 2) { since[0] = 1; ui.removeCallbacks(fire); ui.removeCallbacks(fire3); ui.postDelayed(fire, 1000); }
            else if (ac == android.view.MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() == 3) { since[0] = 1; ui.removeCallbacks(fire); ui.removeCallbacks(fire3); ui.postDelayed(fire3, 1000); }
            else if (ac == android.view.MotionEvent.ACTION_UP || ac == android.view.MotionEvent.ACTION_CANCEL
                  || (ac == android.view.MotionEvent.ACTION_POINTER_DOWN && e.getPointerCount() > 3)
                  || ac == android.view.MotionEvent.ACTION_POINTER_UP) { since[0] = 0; ui.removeCallbacks(fire); ui.removeCallbacks(fire3); }
          }
          try { return m.invoke(orig, args); } catch (java.lang.reflect.InvocationTargetException ite) { throw ite.getCause(); }
        }
      });
      w.setCallback((android.view.Window.Callback) proxy);
    } catch (Throwable t) {}
  }
}

package com.pearce.zt;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.graphics.PointF;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/* Runs ZTE's own eye tracker (qas_tool.Eyetracking / com.tdim.qas face detector) out of the installed
   ZTE app, with its code, resources, models and native libs, but this app's camera permission and a
   private copy of the phone's 3D calibration prefs. Feeds VoyageOut with the stock eye midpoint + distance. */
public class ZteTrack {
  static final String[] PKGS = { "com.zte.videoplayer", "com.zte.videoplayer2", "com.zte.convert3d", "com.ssv.svvtool" };
  static volatile boolean active;
  static volatile float I = -1f, J = 0.5f, H = 35f;
  static volatile long last, hLast;
  static volatile int hCount;
  static Object tracker;

  static void prefill(Context me) {
    SharedPreferences sp = me.getSharedPreferences("zte_com.tdim.qas", 0);
    if (!sp.contains("DHVOList")) {
      SharedPreferences.Editor e = sp.edit();
      e.putFloat("PgdRy1", 0.333f);
      e.putFloat("Shift1", 0.0f);
      e.putFloat("PgdRy2", 0.3333f);
      e.putBoolean("oled", false);
      e.putFloat("gainr", 1.0f);
      e.putFloat("Acoef", -6.115563f);
      e.putFloat("shift_dist_35", 0.0f);
      e.putBoolean("lept", true);
      e.putFloat("PgdBy1", -0.3333f);
      e.putFloat("gaing", 1.0f);
      e.putFloat("PgdBy2", -0.3333f);
      e.putFloat("shift_dist_35_p", 0.0f);
      e.putFloat("gainb", 1.0f);
      e.putFloat("Cam coef N_p", 0.0f);
      e.putFloat("Shift3", -0.740625f);
      e.putFloat("Shift2", 0.0f);
      e.putFloat("vPitch", 0.0f);
      e.putFloat("Bcoef", 2.632535f);
      e.putFloat("shift_dist_z2_p", 0.0f);
      e.putFloat("Shift4", 0.0f);
      e.putFloat("shift_dist_z1", 0.0f);
      e.putFloat("s3EyeZ", 35.0f);
      e.putFloat("shift_dist_z2", 0.0f);
      e.putFloat("s3EyeY", 0.0f);
      e.putFloat("shift_dist_z3", 0.0f);
      e.putFloat("RefLensPositionY", 0.0f);
      e.putFloat("RefLensPositionX", 0.0f);
      e.putFloat("hPitch", 0.0f);
      e.putLong("ept", 1622174400000L);
      e.putFloat("PgdGx2", 0.0f);
      e.putFloat("s3EyeX", 0.0f);
      e.putFloat("PgdGx1", 0.0f);
      e.putFloat("Yperiod", 0.0f);
      e.putInt("Film-Type", 0);
      e.putFloat("adjustAngle", 0.0f);
      e.putFloat("RefLRDistLength", 0.145886f);
      e.putInt("etlibtype", 4);
      e.putInt("pixelGeom", 1);
      e.putFloat("Cam coef D1", 5.112786f);
      e.putFloat("Vcoef2", 0.041440003f);
      e.putFloat("Vcoef1", 0.0f);
      e.putFloat("HPitchErr", 0.0f);
      e.putFloat("PgdGy2", 0.0f);
      e.putFloat("PgdGy1", 0.0f);
      e.putFloat("adjustViewOffset", 0.0f);
      e.putFloat("Wcoef1", 0.000448f);
      e.putFloat("Wcoef2", -0.056975f);
      e.putFloat("Wcoef3", 0.588628f);
      e.putFloat("Vcoef3", 0.0f);
      e.putFloat("Cam coef D2", 0.3258667f);
      e.putFloat("MirrorCalibDist", 33.0f);
      e.putFloat("shift_dist_z3_p", 0.0f);
      e.putInt("MeasuredVersion", 14);
      e.putFloat("Cam coef K_p", 0.0f);
      e.putFloat("shift_dist_z1_p", 0.0f);
      e.putFloat("PgdRx2", 0.0f);
      e.putFloat("PgdRx1", 0.0f);
      e.putFloat("MCoeff", 1.0f);
      e.putInt("ori", 0);
      e.putFloat("Xpitch", 0.0f);
      e.putFloat("PgdBx2", 0.0f);
      e.putFloat("PgdBx1", 0.0f);
      e.putFloat("Hcoef1", 0.0f);
      e.putFloat("Hcoef2", -0.008175001f);
      e.putFloat("Hcoef3", 0.0f);
      e.putString("Enhanced3DParamsStr", "blk_lv,0.1012704,white_lv,1.173914,gamma_comp,1.144718,r_comp_p,0.1562748,g_comp_p,0.1562748,b_comp_p,0.1562748,r_comp_n,0.07246599,g_comp_n,0.07246599,b_comp_n,0.07246599,nokoCoef,1.719888,nokoBias,0,nokoPow,1.649619,");
      e.putString("DHVOList", "25,4.888564,2.126424,3.540792,1.3,30,5.778378,2.126224,3.540292,1.3,33,6.362079,2.125924,3.539992,1.3,35,6.761232,2.125824,3.539692,1.2,40,7.747055,2.125624,3.539092,1.2,45,8.755812,2.125624,3.538892,1.2,50,9.697374,2.125424,3.538592,1.2,55,10.70644,2.125324,3.538392,1.3,60,11.6838,2.125124,3.538592,1.3,");
      e.putString("kS4FeaturesDescription", "");
      e.putString("camera_size", "640,480");
      e.commit();
    }
    SharedPreferences sp2 = me.getSharedPreferences("zte_com.ucircuit.demoplayer", 0);
    if (!sp2.contains("pref_uuid")) {
      SharedPreferences.Editor e = sp2.edit();
      e.putString("pref_iv", "2bHCPhAF/SekCtlqiXONMw\n    ");
      e.putString("qas_lic_key", "");
      e.putString("last_sync_time", "12/07/2026");
      e.putString("pref_uuid", "V1W/AmNhSKnSZmBsHt1xGFNTfev01o0oxIAHGPkgEQQ\n    ");
      e.commit();
    }
  }

  static class Ctx extends ContextWrapper {
    final Context me;
    Ctx(Context zte, Context me) { super(zte); this.me = me; }
    @Override public Context getApplicationContext() { return this; }
    @Override public SharedPreferences getSharedPreferences(String name, int mode) { return me.getSharedPreferences("zte_" + name, 0); }
    @Override public Object getSystemService(String name) { return me.getSystemService(name); }
    @Override public String getSystemServiceName(Class<?> c) { return me.getSystemServiceName(c); }
    @Override public java.io.File getFilesDir() { return me.getFilesDir(); }
    @Override public java.io.File getCacheDir() { return me.getCacheDir(); }
    @Override public java.io.File getNoBackupFilesDir() { return me.getNoBackupFilesDir(); }
    @Override public java.io.File getCodeCacheDir() { return me.getCodeCacheDir(); }
    @Override public java.io.File getExternalFilesDir(String t) { return me.getExternalFilesDir(t); }
    @Override public java.io.File getExternalCacheDir() { return me.getExternalCacheDir(); }
    @Override public java.io.File getDir(String n, int m) { return me.getDir("zte_" + n, m); }
    @Override public java.io.File getDatabasePath(String n) { return me.getDatabasePath("zte_" + n); }
    @Override public java.io.FileInputStream openFileInput(String n) throws java.io.FileNotFoundException { return me.openFileInput(n); }
    @Override public java.io.FileOutputStream openFileOutput(String n, int m) throws java.io.FileNotFoundException { return me.openFileOutput(n, m); }
    @Override public int checkSelfPermission(String p) { return me.checkSelfPermission(p); }
    @Override public int checkCallingOrSelfPermission(String p) { return me.checkCallingOrSelfPermission(p); }
    @Override public int checkPermission(String p, int pid, int uid) { return me.checkPermission(p, pid, uid); }
    @Override public android.content.ContentResolver getContentResolver() { return me.getContentResolver(); }
    @Override public void sendBroadcast(android.content.Intent i) { try { me.sendBroadcast(i); } catch (Throwable t) {} }
    @Override public android.content.Intent registerReceiver(android.content.BroadcastReceiver r, android.content.IntentFilter f) { try { return me.registerReceiver(r, f); } catch (Throwable t) { return null; } }
    @Override public android.os.Looper getMainLooper() { return me.getMainLooper(); }
    public String getOpPackageName() { return me.getPackageName(); }
  }

  static String trace(Throwable t) {
    Throwable c = t; while (c.getCause() != null && c.getCause() != c) c = c.getCause();
    StringBuilder sb = new StringBuilder(c.toString());
    StackTraceElement[] st = c.getStackTrace();
    for (int i = 0; i < Math.min(6, st.length); i++) sb.append("\n  at ").append(st[i].getClassName().replaceAll("^.*\\.", "")).append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber());
    return sb.toString();
  }

  /* Must be called on the main thread after the camera permission is granted. Returns a status message
     (or the full error report, which the caller shows in a dialog). */
  static String start(final Activity a) {
    StringBuilder report = new StringBuilder();
    for (String used : PKGS) {
      Context zc;
      try {
        zc = a.createPackageContext(used, Context.CONTEXT_INCLUDE_CODE | Context.CONTEXT_IGNORE_SECURITY);
        zc.getClassLoader().loadClass("qas_tool.Eyetracking");
      } catch (Throwable t) { report.append(used).append(": not usable (").append(t.getClass().getSimpleName()).append(")\n"); continue; }
      try {
        prefill(a.getApplicationContext());
        Ctx ctx = new Ctx(zc, a.getApplicationContext());
        ClassLoader cl = zc.getClassLoader();
        // ZTE's tracker uses Google ML Kit face detection, which its own app initialises at startup
        // (MlKitInitProvider). Do the same here inside ZTE's class loader.
        try {
          Class<?> mk = cl.loadClass("com.google.mlkit.common.sdkinternal.MlKitContext");
          mk.getMethod("initializeIfNeeded", Context.class).invoke(null, ctx);
        } catch (ClassNotFoundException e) {
        } catch (Throwable t) { report.append(used).append(" ML Kit init: ").append(trace(t)).append("\n"); }
        Class<?> E = cl.loadClass("qas_tool.Eyetracking");
        tracker = E.getConstructor(Context.class).newInstance(ctx);
        Class<?> eyeL = cl.loadClass("com.tdim.qas.FaceDetectorBase$EyePositionListener");
        Class<?> offL = cl.loadClass("com.tdim.qas.FaceDetectorBase$ViewOffsetListener");
        Object eye = Proxy.newProxyInstance(cl, new Class[]{ eyeL }, new InvocationHandler() {
          public Object invoke(Object p, Method m, Object[] args) {
            if ("onEyePosition".equals(m.getName()) && args != null && args.length == 2) {
              PointF l = (PointF) args[0], r = (PointF) args[1];
              I = (l.x + r.x) / 2f; J = (l.y + r.y) / 2f; last = android.os.SystemClock.uptimeMillis();
              if (!saidEye) { saidEye = true;  }
            }
            return defaultFor(m);
          }
        });
        Object off = Proxy.newProxyInstance(cl, new Class[]{ offL }, new InvocationHandler() {
          public Object invoke(Object p, Method m, Object[] args) {
            if ("onViewOffset".equals(m.getName()) && args != null && args.length == 2) { H = (Float) args[1]; hLast = android.os.SystemClock.uptimeMillis(); hCount++; }
            return defaultFor(m);
          }
        });
        E.getMethod("setEyeListener", eyeL).invoke(tracker, eye);
        E.getMethod("setOffsetListener", offL).invoke(tracker, off);
        try { E.getMethod("update_rotation").invoke(tracker); } catch (Throwable t) {}
        E.getMethod("start").invoke(tracker);
        active = true;
        return "ZTE tracker: started from " + used;
      } catch (Throwable t) {
        report.append(used).append(" FAILED:\n").append(trace(t)).append("\n\n");
      }
    }
    return "ERR" + report;
  }
  static volatile boolean saidEye;

  static Object defaultFor(Method m) {
    Class<?> r = m.getReturnType();
    if (r == boolean.class) return false;
    if (r == int.class) return 0;
    if (r == float.class) return 0f;
    if (r == long.class) return 0L;
    if (r == double.class) return 0d;
    return null;
  }
}

package com.pearce.voyagepcvr;

import android.app.Activity;
import android.graphics.Color;
import android.hardware.input.InputManager;
import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class MainActivity extends Activity implements InputManager.InputDeviceListener {
  GLSurfaceView gl;
  TextView status;
  ScrollView panel;
  volatile int screenW, screenH;
  volatile boolean streaming;
  Thread trackThread;
  long HEAD_ID, LEFT_ID, RIGHT_ID, QUEST_PROFILE;
  volatile String hud = "";

  @Override protected void onCreate(Bundle b) {
    super.onCreate(b);
    Settings.load(getSharedPreferences("voyagepcvr", 0));
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
    try { WindowManager.LayoutParams lp = getWindow().getAttributes();
          WindowManager.LayoutParams.class.getField("layoutInDisplayCutoutMode").setInt(lp, 1); getWindow().setAttributes(lp); } catch (Throwable t) {}

    android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
    getWindowManager().getDefaultDisplay().getRealMetrics(dm);
    int w = Math.max(dm.widthPixels, dm.heightPixels), h = Math.min(dm.widthPixels, dm.heightPixels);
    float rate = getWindowManager().getDefaultDisplay().getRefreshRate();
    Native.initialize(this, w / 2, h, rate);
    HEAD_ID = Native.pathId("/user/head"); LEFT_ID = Native.pathId("/user/hand/left"); RIGHT_ID = Native.pathId("/user/hand/right");
    QUEST_PROFILE = Native.pathId("/interaction_profiles/oculus/touch_controller");

    FrameLayout root = new FrameLayout(this);
    gl = new GLSurfaceView(this);
    gl.setEGLContextClientVersion(3);
    gl.setEGLConfigChooser(8, 8, 8, 8, 0, 0);
    gl.setPreserveEGLContextOnPause(true);
    gl.setRenderer(new Ren());
    gl.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
    root.addView(gl, new FrameLayout.LayoutParams(-1, -1));

    status = new TextView(this);
    status.setTextColor(Color.WHITE); status.setTextSize(12); status.setBackgroundColor(0xAA000000); status.setPadding(16, 10, 16, 10);
    root.addView(status, new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.START));
    panel = buildPanel();
    panel.setVisibility(View.GONE);
    root.addView(panel, new FrameLayout.LayoutParams(dp(420), -1, Gravity.END));
    setContentView(root);
    immersive();

    gl.setOnTouchListener(new View.OnTouchListener() {
      public boolean onTouch(View v, MotionEvent e) {
        if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getPointerCount() == 1 && e.getEventTime() - e.getDownTime() < 300)
          panel.setVisibility(panel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        return true;
      }
    });

    InputManager im = (InputManager) getSystemService(INPUT_SERVICE);
    im.registerInputDeviceListener(this, null);
    for (int id : im.getInputDeviceIds()) { InputDevice d = im.getInputDevice(id); if (Pads.isPad(d)) Pads.get(d); }

    status.post(statusTick);
    com.pearce.zt.Track.start(this);   // ZTE eye tracking: two-finger hold = re-center, three-finger hold = mode
  }

  int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

  void immersive() {
    getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
  }
  @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) immersive(); }

  /* ---------------- status + settings ---------------- */
  final Runnable statusTick = new Runnable() { public void run() {
    StringBuilder s = new StringBuilder();
    s.append(streaming ? "Streaming" : "Waiting for ALVR on your PC").append("   (tap screen = settings)\n");
    synchronized (Pads.class) {
      if (Pads.devs.isEmpty()) s.append("No controller — pair Joy-Cons (hold the sync button) or a DualSense in Bluetooth settings\n");
      for (Pads.Dev d : Pads.devs) {
        String role = d.kind == Pads.KIND_LEFT ? "left hand" : d.kind == Pads.KIND_RIGHT ? "right hand" : "both hands";
        s.append(d.name).append(" → ").append(role).append("   gyro: ")
         .append(d.gyro ? (d.gyroSamples > 0 ? "yes" : "found, no data yet") : "NO (aim follows your view)").append('\n');
      }
    }
    Pads.Dev pd = Pads.find(Pads.KIND_FULL);
    if (pd != null && pd.gyro) s.append("Aiming with: ").append(pd.name).append(Rig.gyroLeft ? " (LEFT hand)" : " (right hand)").append("   D-pad Down: swap hand\n");
    s.append("Right stick: look   Hold R3 + tilt: lean (left stick slides)   PS/Create: re-center");
    status.setText(s.toString());
    status.setVisibility(streaming && panel.getVisibility() != View.VISIBLE ? View.GONE : View.VISIBLE);
    status.postDelayed(this, 500);
  }};

  ScrollView buildPanel() {
    ScrollView sv = new ScrollView(this);
    sv.setBackgroundColor(0xE0101418);
    LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(dp(14), dp(10), dp(14), dp(10));
    sv.addView(l);
    title(l, "3D");
    slider(l, "Eye separation (mm)", "ipdMm", 0, 100, 1);
    slider(l, "Converge (m)", "convM", 0.3f, 6, 0.1f);
    slider(l, "Field of view (°)", "fovDeg", 40, 110, 1);
    slider(l, "View (sweet spot)", "view", -1.5f, 2.5f, 0.01f);
    slider(l, "Brightness", "bright", 0.5f, 3.0f, 0.05f);
    slider(l, "Gamma (lift shadows)", "gamma", 0.6f, 2.5f, 0.05f);
    check(l, "Swap eyes", "swap");
    title(l, "Movement");
    slider(l, "Look speed (°/s)", "lookSpeed", 30, 300, 5);
    slider(l, "Lean reach", "leanReach", 0.2f, 2.0f, 0.05f);
    slider(l, "Eye height (m)", "eyeHeight", 0.8f, 2.0f, 0.05f);
    slider(l, "Slide speed (m/s)", "moveSpeed", 0.2f, 3.0f, 0.1f);
    check(l, "Invert look up/down", "invLookY");
    title(l, "Gyro");
    slider(l, "Hand aim angle (°)", "aimDeg", -30, 90, 1);
    slider(l, "Gyro gain", "gyroGain", 0.5f, 2f, 0.05f);
    check(l, "Left: invert up/down", "lInvX"); check(l, "Left: invert left/right", "lInvY"); check(l, "Left: invert roll", "lInvZ");
    check(l, "Right / pad: invert up/down", "rInvX"); check(l, "Right / pad: invert left/right", "rInvY"); check(l, "Right / pad: invert roll", "rInvZ");
    TextView reset = new TextView(this); reset.setText("  Reset to defaults  "); reset.setTextColor(Color.WHITE); reset.setBackgroundColor(0xFF2A3A4C);
    reset.setPadding(dp(10), dp(10), dp(10), dp(10));
    reset.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { Settings.resetDefaults(); rebuildPanel(); } });
    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = dp(14); l.addView(reset, lp);
    return sv;
  }
  void rebuildPanel() {
    FrameLayout root = (FrameLayout) panel.getParent(); int vis = panel.getVisibility();
    root.removeView(panel); panel = buildPanel(); panel.setVisibility(vis);
    root.addView(panel, new FrameLayout.LayoutParams(dp(420), -1, Gravity.END));
  }
  void title(LinearLayout l, String t) { TextView v = new TextView(this); v.setText(t); v.setTextColor(0xFF99CCFF); v.setTextSize(15); v.setPadding(0, dp(10), 0, dp(4)); l.addView(v); }
  void slider(LinearLayout l, final String label, final String key, final float min, final float max, final float step) {
    final TextView t = new TextView(this); t.setTextColor(Color.WHITE);
    final SeekBar sb = new SeekBar(this);
    final int steps = Math.round((max - min) / step);
    sb.setMax(steps);
    float v = Settings.getF(key);
    sb.setProgress(Math.round((v - min) / step));
    t.setText(label + ": " + fmt(v, step));
    sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      public void onProgressChanged(SeekBar s, int p, boolean user) { if (!user) return; float nv = min + p * step; Settings.setF(key, nv); t.setText(label + ": " + fmt(nv, step)); }
      public void onStartTrackingTouch(SeekBar s) {} public void onStopTrackingTouch(SeekBar s) {}
    });
    l.addView(t); l.addView(sb);
  }
  String fmt(float v, float step) { return step >= 1 ? String.valueOf(Math.round(v)) : String.format(java.util.Locale.US, step >= 0.1f ? "%.1f" : "%.2f", v); }
  void check(LinearLayout l, String label, final String key) {
    CheckBox c = new CheckBox(this); c.setText(label); c.setTextColor(Color.WHITE); c.setChecked(Settings.getB(key));
    c.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
      public void onCheckedChanged(android.widget.CompoundButton b, boolean on) { Settings.setB(key, on); } });
    l.addView(c);
  }

  /* ---------------- input ---------------- */
  @Override public boolean dispatchKeyEvent(KeyEvent e) {
    if (Pads.key(e)) return true;
    if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && e.getAction() == KeyEvent.ACTION_UP) {
      if (panel.getVisibility() == View.VISIBLE) panel.setVisibility(View.GONE); else finish();
      return true;
    }
    return super.dispatchKeyEvent(e);
  }
  @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { if (Pads.motion(e)) return true; return super.dispatchGenericMotionEvent(e); }
  @Override public void onInputDeviceAdded(int id) { InputDevice d = ((InputManager) getSystemService(INPUT_SERVICE)).getInputDevice(id); if (Pads.isPad(d)) Pads.get(d); }
  @Override public void onInputDeviceRemoved(int id) { Pads.removed(id); }
  @Override public void onInputDeviceChanged(int id) {}

  /* ---------------- views: head -> two eyes ---------------- */
  final float[] eyeViews(float[] headPose) {
    float[] out = new float[22];
    float aspect = screenH > 0 ? (float) screenW / screenH : 2408f / 1080f;
    float tv = (float) Math.tan(Math.toRadians(Settings.fovDeg) / 2), th = tv * aspect;
    float ipd = Settings.ipdMm / 1000f, d = (ipd / 2) / Math.max(0.2f, Settings.convM);
    float[] q = { headPose[0], headPose[1], headPose[2], headPose[3] };
    for (int e = 0; e < 2; e++) {
      float side = e == 0 ? -1 : 1;
      float[] off = Rig.rot(q, new float[]{ side * ipd / 2, 0, 0 });
      int o = e * 11;
      out[o] = q[0]; out[o + 1] = q[1]; out[o + 2] = q[2]; out[o + 3] = q[3];
      out[o + 4] = headPose[4] + off[0]; out[o + 5] = headPose[5] + off[1]; out[o + 6] = headPose[6] + off[2];
      float shift = e == 0 ? d : -d;   // converge: the zero-parallax plane sits at convM metres
      out[o + 7] = (float) Math.atan(-th + shift); out[o + 8] = (float) Math.atan(th + shift);
      out[o + 9] = (float) Math.atan(tv); out[o + 10] = (float) -Math.atan(tv);
    }
    return out;
  }

  void startTracking() {
    stopTracking();
    trackThread = new Thread(new Runnable() { public void run() {
      long[] ids = { HEAD_ID, LEFT_ID, RIGHT_ID };
      float[] motions = new float[3 * 13];
      long next = SystemClock.elapsedRealtimeNanos();
      while (streaming && !Thread.currentThread().isInterrupted()) {
        long now = SystemClock.elapsedRealtimeNanos();
        long ts = now + Native.headPredictionNs();
        Rig.step(now);
        float[] hp, lp, rp;
        synchronized (Rig.class) { hp = Rig.head.clone(); lp = Rig.left.clone(); rp = Rig.right.clone(); }
        java.util.Arrays.fill(motions, 0f);
        System.arraycopy(hp, 0, motions, 0, 7); System.arraycopy(lp, 0, motions, 13, 7); System.arraycopy(rp, 0, motions, 26, 7);
        Native.sendTracking(ts, eyeViews(hp), ids, motions, 3);
        synchronized (Rig.class) { Rig.sendButtons(); }
        next += 5_555_555L;   // ~180 Hz, like PhoneVR
        long sl = (next - SystemClock.elapsedRealtimeNanos()) / 1_000_000L;
        if (sl > 0) try { Thread.sleep(sl); } catch (InterruptedException ie) { break; }
        else next = SystemClock.elapsedRealtimeNanos();
      }
    }}, "vpcvr-tracking");
    trackThread.start();
  }
  void stopTracking() {
    Thread t = trackThread; trackThread = null;
    if (t != null) { t.interrupt(); try { t.join(500); } catch (InterruptedException e) {} }
  }

  /* ---------------- rendering ---------------- */
  static final String VS = "attribute vec2 aPos; varying vec2 v_T; void main(){ v_T = aPos*0.5+0.5; gl_Position = vec4(aPos,0.0,1.0); }";
  static final String FS = "precision highp float;\nuniform sampler2D u_eyeL;\nuniform sampler2D u_eyeR;\nvarying vec2 v_T;\nuniform float uSwap;\nuniform float uGamma;\n\n\nconst float blk_lv=0.1012704;\nconst float white_lv=1.173914;\nconst float gamma_comp=1.144718;\nconst float r_comp_p=0.1562748;\nconst float g_comp_p=0.1562748;\nconst float b_comp_p=0.1562748;\nconst float r_comp_n=0.07246599;\nconst float g_comp_n=0.07246599;\nconst float b_comp_n=0.07246599;\nconst float nokoCoef=1.719888;\nconst float nokoBias=0.0;\nconst float nokoPow=1.649619;\n\nuniform vec2 half_realDimension;\nuniform vec2 realDimension;\nuniform vec2 bottomLeftSurfacePos;\nuniform float pitch;\nuniform float u_view;\nuniform float tan_theta;\nuniform float pgd[12];\nuniform vec3 gainRgb;\n\n\nlowp vec4 AS_F()  {\n\n\n    lowp vec4 EyeR = texture2D(u_eyeR, v_T);\n    lowp vec4 EyeL = texture2D(u_eyeL, v_T);\n    EyeR.rgb = pow(EyeR.rgb, vec3(1.0/uGamma));\n    EyeL.rgb = pow(EyeL.rgb, vec3(1.0/uGamma));\n    lowp vec4 LeftColor = (uSwap>0.5) ? EyeL : EyeR;\n    lowp vec4 RightColor= (uSwap>0.5) ? EyeR : EyeL;\n\n    vec2 id = vec2(floor(gl_FragCoord.x) + bottomLeftSurfacePos.x, floor(gl_FragCoord.y) + bottomLeftSurfacePos.y);\n\n\n\n\n    float half_pitch = pitch / 2.0;\n\n    float Xc = id.x + u_view - half_realDimension.x + (pitch / 4.0);\n    float Yc = (realDimension.y - 1.0 - id.y) - half_realDimension.y;\n\n    vec4 color = vec4(0.0, 0.0, 0.0,1.0);\n    vec4 colorInv = vec4(0.0, 0.0, 0.0,1.0);\n\n\n    vec3 t2=vec3(0.0,0.0,0.0);\n    float RmoveX;\n    float RmoveY;\n    float GmoveX;\n    float GmoveY;\n    float BmoveX;\n    float BmoveY;\n\n    if (int(mod(float(id.x) + float(id.y), 2.0)) == 0)\n    {\n        RmoveX = pgd[0];\n        RmoveY = pgd[1];\n        GmoveX = pgd[2];\n        GmoveY = pgd[3];\n        BmoveX = pgd[4];\n        BmoveY = pgd[5];\n    }\n    else\n    {\n        RmoveX = pgd[6];\n        RmoveY = pgd[7];\n        GmoveX = pgd[8];\n        GmoveY = pgd[9];\n        BmoveX = pgd[10];\n        BmoveY = pgd[11];\n    }\n\n\n    float RX = Xc + RmoveX;\tfloat RY = Yc + RmoveY;\n    float GX = Xc + GmoveX;\tfloat GY = Yc + GmoveY;\n    float BX = Xc + BmoveX;\tfloat BY = Yc + BmoveY;\n\n    float DistFromStart;\n    float SubPitchsFromStart;\n    float nokoriDist;\n    vec3  nokoriDistArray = vec3(0.0);\n\n    DistFromStart = RX - RY * tan_theta;\n    SubPitchsFromStart = floor(DistFromStart / half_pitch);\n    t2[0] = mod(SubPitchsFromStart, 2.0);\n    nokoriDist = DistFromStart - SubPitchsFromStart * half_pitch;\n    nokoriDistArray.r = 1.0 - abs(0.5 - (nokoriDist / half_pitch)) *2.0;\n\n    DistFromStart = GX - GY * tan_theta;\n    SubPitchsFromStart = floor(DistFromStart / half_pitch);\n    t2[1] =  mod(SubPitchsFromStart, 2.0);\n    nokoriDist = DistFromStart - SubPitchsFromStart * half_pitch;\n    nokoriDistArray.g = 1.0 - abs(0.5 - (nokoriDist / half_pitch)) * 2.0;\n\n    DistFromStart = BX - BY * tan_theta;\n    SubPitchsFromStart = floor(DistFromStart / half_pitch);\n    t2[2] =  mod(SubPitchsFromStart, 2.0);\n    nokoriDist = DistFromStart - SubPitchsFromStart * half_pitch;\n    nokoriDistArray.b = 1.0 - abs(0.5 - (nokoriDist / half_pitch)) * 2.0;\n\n    vec3 t3 = vec3(0.0);\n    if (int(mod(float(id.x) + float(id.y), 2.0)) == 0)\n    {\n        RmoveX = -pgd[0];\n        RmoveY = -pgd[1];\n        GmoveX = -pgd[2];\n        GmoveY = -pgd[3];\n        BmoveX = -pgd[4];\n        BmoveY = -pgd[5];\n    }\n    else\n    {\n        RmoveX = -pgd[6];\n        RmoveY = -pgd[7];\n        GmoveX = -pgd[8];\n        GmoveY = -pgd[9];\n        BmoveX = -pgd[10];\n        BmoveY = -pgd[11];\n    }\n\n    RX = Xc + RmoveX;\tRY = Yc + RmoveY;\n    GX = Xc + GmoveX;\tGY = Yc + GmoveY;\n    BX = Xc + BmoveX;\tBY = Yc + BmoveY;\n\n\n    DistFromStart = RX - RY * tan_theta;\n    SubPitchsFromStart = floor(DistFromStart / half_pitch);\n    t3[0] =  mod(SubPitchsFromStart, 2.0);;\n\n    DistFromStart = GX - GY * tan_theta;\n    SubPitchsFromStart = floor(DistFromStart / half_pitch);\n    t3[1] =  mod(SubPitchsFromStart, 2.0);;\n\n    DistFromStart = BX - BY * tan_theta;\n    SubPitchsFromStart = floor(DistFromStart / half_pitch);\n    t3[2] =  mod(SubPitchsFromStart, 2.0);;\n\n\n    if (t2[1] != 0.0)    //-------> t2\u544a\u8a34\u4f60\u8981\u53d6\u53f3\u5716\u90a3\u5c31\u53d6\u53f3\u5716\n    {\n        color[1] = RightColor[1];\n        colorInv[1] = LeftColor[1];\n    }\n    else       // \u5982\u679ct2\u6c92\u8aaa\u53d6\u53f3\u5716 \u90a3\u5c31\u6309\u7167t3\u7684\u65b9\u5f0f\u53d6\n    {\n        if (t3[1] == 0.0)\n        {\n            color[1] = LeftColor[1];\n            colorInv[1] = RightColor[1];\n        }\n        else {\n            color[1] = RightColor[1];\n            colorInv[1] = LeftColor[1];\n        }\n    }\n\n    if (t2[1] == t2[0] && t2[0] == t3[0]) // \u6309\u7167t2\u53d6 r g\n    {\n        //------> r\n        if (t2[0] == 0.0)\n        {\n            color[0] = LeftColor[0];\n            colorInv[0] = RightColor[0];\n        }\n        else\n        {\n            color[0] = RightColor[0];\n            colorInv[0] = LeftColor[0];\n        }\n\n        //------> g\n        if (t2[1] == 0.0)\n        {\n            color[1] = LeftColor[1];\n            colorInv[1] = RightColor[1];\n        }\n        else\n        {\n            color[1] = RightColor[1];\n            colorInv[1] = LeftColor[1];\n        }\n    }\n\n    if (t2[1] == t2[2] && t2[2] == t3[2]) // \u6309\u7167t2\u53d6 bg\n    {\n        //------> b\n        if (t2[2] == 0.0)\n        {\n            color[2] = LeftColor[2];\n            colorInv[2] = RightColor[2];\n        }\n        else {\n            color[2] = RightColor[2];\n            colorInv[2] = LeftColor[2];\n        }\n\n        //------> g\n        if (t2[1] == 0.0)\n        {\n            color[1] = LeftColor[1];\n            colorInv[1] = RightColor[1];\n        }\n        else {\n            color[1] = RightColor[1];\n            colorInv[1] = LeftColor[1];\n        }\n    }\n\n\n    color.rgb=color.rgb*gainRgb;\n    colorInv.rgb=colorInv.rgb*gainRgb;\n\n    nokoriDistArray = nokoriDistArray * nokoCoef + nokoBias;\n    nokoriDistArray.r = pow(nokoriDistArray.r, nokoPow);\n    nokoriDistArray.g = pow(nokoriDistArray.g, nokoPow);\n    nokoriDistArray.b = pow(nokoriDistArray.b, nokoPow);\n\n    nokoriDistArray.r = clamp(nokoriDistArray.r, 0.0, 1.0);\n    nokoriDistArray.g = clamp(nokoriDistArray.g, 0.0, 1.0);\n    nokoriDistArray.b = clamp(nokoriDistArray.b, 0.0, 1.0);\n\n    mediump float white_lv_sub_blk_lv=white_lv - blk_lv;\n    float r_comp; float g_comp; float b_comp;\n    float r = blk_lv + pow(clamp(color.r, 0.0, 1.0), gamma_comp) * (white_lv_sub_blk_lv);\n    float r_inv = blk_lv + pow(clamp(colorInv.r, 0.0, 1.0), gamma_comp) * (white_lv_sub_blk_lv);\n\n    if (r < r_inv) {\n        r_comp = r_comp_p;\n    }\n    else {\n        r_comp = r_comp_n;\n    }\n    float output_r = r + (r - r_inv) * r_comp;\n    output_r = output_r * nokoriDistArray.r;\n\n\n    float g = blk_lv + pow(clamp(color.g, 0.0, 1.0), gamma_comp) * (white_lv_sub_blk_lv);\n    float g_inv = blk_lv + pow(clamp(colorInv.g, 0.0, 1.0), gamma_comp) * (white_lv_sub_blk_lv);\n    if (g < g_inv) {\n        g_comp = g_comp_p;\n    }\n    else {\n        g_comp = g_comp_n;\n    }\n    float output_g = g + (g - g_inv) * g_comp;\n    output_g = output_g * nokoriDistArray.g;\n\n\n    float b = blk_lv + pow(clamp(color.b, 0.0, 1.0), gamma_comp) * (white_lv_sub_blk_lv);\n    float b_inv = blk_lv + pow(clamp(colorInv.b, 0.0, 1.0), gamma_comp) * (white_lv_sub_blk_lv);\n    if (b < b_inv) {\n        b_comp = b_comp_p;\n    }\n    else {\n        b_comp = b_comp_n;\n    }\n    float output_b = b + (b - b_inv) * b_comp;\n    output_b = output_b * nokoriDistArray.b;\n\n    return vec4(output_r, output_g, output_b, 1);;\n}\nvoid main(){ gl_FragColor = AS_F(); }\n";

  class Ren implements GLSurfaceView.Renderer {
    boolean glRecreated, sizeChanged;
    int[] lobbyTex = new int[2], streamTex = new int[2];
    boolean haveLobby, haveStream;
    int prog, aPos, uL, uR, uSwap, uGam, uHalf, uReal, uBL, uPitch, uView, uTan, uPgd, uGain;
    java.nio.FloatBuffer quad;
    final float[] ev = new float[6];

    public void onSurfaceCreated(GL10 g, EGLConfig c) {
      Native.initGL();
      glRecreated = true; haveLobby = false; haveStream = false;
      prog = link(VS, FS);
      aPos = GLES20.glGetAttribLocation(prog, "aPos");
      uL = GLES20.glGetUniformLocation(prog, "u_eyeL"); uR = GLES20.glGetUniformLocation(prog, "u_eyeR");
      uSwap = GLES20.glGetUniformLocation(prog, "uSwap"); uGam = GLES20.glGetUniformLocation(prog, "uGamma");
      uHalf = GLES20.glGetUniformLocation(prog, "half_realDimension"); uReal = GLES20.glGetUniformLocation(prog, "realDimension");
      uBL = GLES20.glGetUniformLocation(prog, "bottomLeftSurfacePos"); uPitch = GLES20.glGetUniformLocation(prog, "pitch");
      uView = GLES20.glGetUniformLocation(prog, "u_view"); uTan = GLES20.glGetUniformLocation(prog, "tan_theta");
      uPgd = GLES20.glGetUniformLocation(prog, "pgd"); uGain = GLES20.glGetUniformLocation(prog, "gainRgb");
      quad = java.nio.ByteBuffer.allocateDirect(32).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();
      quad.put(new float[]{ -1, -1, 1, -1, -1, 1, 1, 1 }).position(0);
    }

    public void onSurfaceChanged(GL10 g, int w, int h) { screenW = w; screenH = h; sizeChanged = true; }

    void makeTex(int[] t, int w, int h) {
      GLES20.glGenTextures(2, t, 0);
      for (int i = 0; i < 2; i++) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, t[i]);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, w, h, 0, GLES20.GL_RGB, GLES20.GL_UNSIGNED_BYTE, null);
      }
    }

    public void onDrawFrame(GL10 g) {
      int W = screenW, H = screenH;
      if (W <= 0 || H <= 0) return;
      if (sizeChanged || glRecreated) {
        if (!glRecreated && haveLobby) { Native.pauseGL(); GLES20.glDeleteTextures(2, lobbyTex, 0); }
        makeTex(lobbyTex, W / 2, H);
        haveLobby = true;
        Native.resumeGL(W / 2, H, lobbyTex[0], lobbyTex[1]);
        if (hud.length() > 0) Native.updateHudGL(hud);
        sizeChanged = false; glRecreated = false;
      }

      int tag;
      while ((tag = Native.pollEvent(ev)) >= 0) {
        if (tag == 0) { String m = Native.hudMessage(); hud = m; if (m.length() > 0) Native.updateHudGL(m); }
        else if (tag == 1) onStreamStart((int) ev[0], (int) ev[1]);
        else if (tag == 2) onStreamStop();
        else if (tag == 3) {
          long id = ((long) Float.floatToRawIntBits(ev[5]) << 32) | (Float.floatToRawIntBits(ev[4]) & 0xffffffffL);
          long ms = (long) (ev[1] * 1000);
          Pads.Dev d = id == LEFT_ID ? Pads.find(Pads.KIND_LEFT) : Pads.find(Pads.KIND_RIGHT);
          if (d == null) d = Pads.find(Pads.KIND_FULL);
          if (d != null && ev[3] > 0.05f) d.vibrate(ms);
        }
      }

      int texL, texR;
      if (streaming && haveStream) {
        long ts = Native.renderStream();
        if (ts != -1) Native.reportSubmit(ts, 0);
        texL = streamTex[0]; texR = streamTex[1];
      } else {
        Rig.step(SystemClock.elapsedRealtimeNanos());
        float[] hp; synchronized (Rig.class) { hp = Rig.head.clone(); }
        Native.renderLobby(eyeViews(hp));
        texL = lobbyTex[0]; texR = lobbyTex[1];
      }
      weave(texL, texR, W, H);
    }

    void onStreamStart(int w, int h) {
      if (haveStream) { stopTracking(); GLES20.glDeleteTextures(2, streamTex, 0); }
      float[] ffe = new float[7];
      try {   // foveated encoding settings from the server, as PhoneVR does
        org.json.JSONObject s = new org.json.JSONObject(Native.settingsJson());
        Object fe = s.getJSONObject("video").opt("foveated_encoding");
        if (fe instanceof org.json.JSONObject && ((org.json.JSONObject) fe).has("Enabled")) {
          org.json.JSONObject en = ((org.json.JSONObject) fe).getJSONObject("Enabled");
          ffe[0] = 1; ffe[1] = (float) en.getDouble("center_size_x"); ffe[2] = (float) en.getDouble("center_size_y");
          ffe[3] = (float) en.getDouble("center_shift_x"); ffe[4] = (float) en.getDouble("center_shift_y");
          ffe[5] = (float) en.getDouble("edge_ratio_x"); ffe[6] = (float) en.getDouble("edge_ratio_y");
        }
      } catch (Throwable t) { ffe[0] = 0; }
      makeTex(streamTex, w, h);
      haveStream = true;
      Native.startStream(w, h, streamTex[0], streamTex[1], ffe);
      Native.sendProfile(LEFT_ID, QUEST_PROFILE);
      Native.sendProfile(RIGHT_ID, QUEST_PROFILE);
      synchronized (Rig.class) { Rig.resendAll(); }
      streaming = true;
      startTracking();
    }

    void onStreamStop() {
      streaming = false;
      stopTracking();
      if (haveStream) { GLES20.glDeleteTextures(2, streamTex, 0); haveStream = false; }
    }

    void weave(int texL, int texR, int W, int H) {
      GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
      GLES20.glViewport(0, 0, W, H);
      GLES20.glDisable(GLES20.GL_DEPTH_TEST); GLES20.glDisable(GLES20.GL_BLEND); GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
      GLES20.glDisable(GLES20.GL_CULL_FACE); GLES20.glDisable(GLES20.GL_STENCIL_TEST);
      try { android.opengl.GLES30.glBindVertexArray(0); } catch (Throwable t) {}
      GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
      GLES20.glUseProgram(prog);
      GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texL);
      GLES20.glActiveTexture(GLES20.GL_TEXTURE1); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texR);
      GLES20.glUniform1i(uL, 0); GLES20.glUniform1i(uR, 1);
      GLES20.glUniform1f(uSwap, Settings.swap ? 1f : 0f);
      GLES20.glUniform2f(uReal, W, H); GLES20.glUniform2f(uHalf, W / 2f, H / 2f); GLES20.glUniform2f(uBL, 0, 0);
      GLES20.glUniform1f(uPitch, 2.1177f); GLES20.glUniform1f(uTan, 0.5913f);
      GLES20.glUniform1f(uView, com.pearce.zt.Track.view(Settings.view));
      GLES20.glUniform1fv(uPgd, 12, new float[]{ 0, 0.333f, 0, 0, 0, -0.3333f, 0, 0.3333f, 0, 0, 0, -0.3333f }, 0);
      GLES20.glUniform1f(uGam, Settings.gamma);
      GLES20.glUniform3f(uGain, Settings.bright, Settings.bright, Settings.bright);
      GLES20.glEnableVertexAttribArray(aPos);
      GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 0, quad);
      GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
      GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
    }

    int link(String vs, String fs) {
      int v = sh(GLES20.GL_VERTEX_SHADER, vs), f = sh(GLES20.GL_FRAGMENT_SHADER, fs), p = GLES20.glCreateProgram();
      GLES20.glAttachShader(p, v); GLES20.glAttachShader(p, f); GLES20.glLinkProgram(p);
      return p;
    }
    int sh(int type, String src) { int s = GLES20.glCreateShader(type); GLES20.glShaderSource(s, src); GLES20.glCompileShader(s); return s; }
  }

  /* ---------------- lifecycle ---------------- */
  @Override protected void onResume() { super.onResume(); Native.resume(); gl.onResume(); immersive(); }
  @Override protected void onPause() { streaming = false; stopTracking(); gl.onPause(); Native.pause(); super.onPause(); }
  @Override protected void onDestroy() {
    try { ((InputManager) getSystemService(INPUT_SERVICE)).unregisterInputDeviceListener(this); } catch (Throwable t) {}
    Pads.releaseAll();
    Native.destroy();
    super.onDestroy();
  }
}

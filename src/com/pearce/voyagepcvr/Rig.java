package com.pearce.voyagepcvr;

import android.view.KeyEvent;

/* Turns controllers into a 3DoF head + two hands, and Quest Touch buttons.
   Head: fixed, turned by the right stick. Hold the lean button (right stick click / R3) and tilt the
   aiming controller to lean your head anywhere in front of you, down to the floor; let go or tilt back
   and you return. Left stick while leaning slides your standing spot. Home/PS/Capture = re-center. */
public class Rig {
  // --- outputs read by the tracking thread ---
  static final float[] head = new float[7];   // qx qy qz qw px py pz
  static final float[] left = new float[7], right = new float[7];

  static float yaw, pitch;                      // head look
  static float baseX, baseZ;                    // standing-spot slide
  static float leanX, leanY, leanZ;             // temporary lean
  static boolean leaning; static float[] leanAnchorQ; static float lAnchorX, lAnchorY, lAnchorZ;
  static long lastNs;
  static boolean recenterPrev, swapPrev;
  static volatile boolean gyroLeft;   // D-pad Down toggles which hand the gyro aims

  static float dz(float v) { return Math.abs(v) < 0.15f ? 0f : (v - Math.signum(v) * 0.15f) / 0.85f; }

  // quaternion helpers (x,y,z,w)
  static float[] mul(float[] a, float[] b) {
    return new float[]{ a[3]*b[0] + a[0]*b[3] + a[1]*b[2] - a[2]*b[1], a[3]*b[1] - a[0]*b[2] + a[1]*b[3] + a[2]*b[0],
                        a[3]*b[2] + a[0]*b[1] - a[1]*b[0] + a[2]*b[3], a[3]*b[3] - a[0]*b[0] - a[1]*b[1] - a[2]*b[2] };
  }
  static float[] conj(float[] q) { return new float[]{ -q[0], -q[1], -q[2], q[3] }; }
  static float[] yawQ(float y) { return new float[]{ 0, (float) Math.sin(y / 2), 0, (float) Math.cos(y / 2) }; }
  static float[] pitchQ(float p) { return new float[]{ (float) Math.sin(p / 2), 0, 0, (float) Math.cos(p / 2) }; }
  static float[] rot(float[] q, float[] v) {
    float tx = 2 * (q[1] * v[2] - q[2] * v[1]), ty = 2 * (q[2] * v[0] - q[0] * v[2]), tz = 2 * (q[0] * v[1] - q[1] * v[0]);
    return new float[]{ v[0] + q[3] * tx + (q[1] * tz - q[2] * ty), v[1] + q[3] * ty + (q[2] * tx - q[0] * tz), v[2] + q[3] * tz + (q[0] * ty - q[1] * tx) };
  }

  /* ---- buttons (Quest Touch layout) ---- */
  static final String[] PATHS = {
    "/user/hand/left/input/trigger/value", "/user/hand/left/input/trigger/touch", "/user/hand/left/input/squeeze/value",
    "/user/hand/left/input/x/click", "/user/hand/left/input/x/touch", "/user/hand/left/input/y/click", "/user/hand/left/input/y/touch",
    "/user/hand/left/input/menu/click", "/user/hand/left/input/thumbstick/x", "/user/hand/left/input/thumbstick/y",
    "/user/hand/left/input/thumbstick/click", "/user/hand/left/input/thumbstick/touch", "/user/hand/left/input/thumbrest/touch",
    "/user/hand/right/input/trigger/value", "/user/hand/right/input/trigger/touch", "/user/hand/right/input/squeeze/value",
    "/user/hand/right/input/a/click", "/user/hand/right/input/a/touch", "/user/hand/right/input/b/click", "/user/hand/right/input/b/touch",
    "/user/hand/right/input/thumbstick/x", "/user/hand/right/input/thumbstick/y",
    "/user/hand/right/input/thumbstick/click", "/user/hand/right/input/thumbstick/touch", "/user/hand/right/input/thumbrest/touch",
  };
  static final boolean[] SCALAR = { true, false, true, false, false, false, false, false, true, true, false, false, false,
                                    true, false, true, false, false, false, false, true, true, false, false, false };
  static long[] ids;
  static final float[] cur = new float[PATHS.length], sent = new float[PATHS.length];
  static boolean firstSend = true;

  static void initIds() { if (ids == null) { ids = new long[PATHS.length]; for (int i = 0; i < PATHS.length; i++) ids[i] = Native.pathId(PATHS[i]); } }

  static float b(Pads.Dev d, int k) { return d != null && d.key(k) ? 1f : 0f; }

  /* called ~180 Hz from the tracking thread */
  static synchronized void step(long nowNs) {
    float dt = lastNs == 0 ? 0f : Math.min(0.1f, (nowNs - lastNs) / 1e9f);
    lastNs = nowNs;
    Pads.Dev L = Pads.find(Pads.KIND_LEFT), R = Pads.find(Pads.KIND_RIGHT), P = Pads.find(Pads.KIND_FULL);
    boolean joycons = (L != null || R != null) && !(P != null && P.gyro);

    // ---- read controls ----
    float lx, ly, rx, ry, lTrig, lGrip, rTrig, rGrip, X, Y, A, B, menu, l3, lean, recenter;
    if (joycons) {
      float[] ls = L != null ? Pads.mainStick(L) : new float[2];
      float[] rs = R != null ? Pads.rightJoyConStick(R) : new float[2];
      lx = ls[0]; ly = ls[1]; rx = rs[0]; ry = rs[1];
      lTrig = Math.max(b(L, KeyEvent.KEYCODE_BUTTON_L2), L != null ? L.lt : 0); lGrip = b(L, KeyEvent.KEYCODE_BUTTON_L1);
      rTrig = Math.max(b(R, KeyEvent.KEYCODE_BUTTON_R2), R != null ? R.rt : 0); rGrip = b(R, KeyEvent.KEYCODE_BUTTON_R1);
      X = Math.max(b(L, KeyEvent.KEYCODE_DPAD_DOWN), L != null && L.hatY > 0.5f ? 1 : 0);
      Y = Math.max(b(L, KeyEvent.KEYCODE_DPAD_UP), L != null && L.hatY < -0.5f ? 1 : 0);
      // Joy-Con (R): A is the east button, B the south button (Android reports them positionally)
      A = Math.max(b(R, KeyEvent.KEYCODE_BUTTON_B), b(R, KeyEvent.KEYCODE_BUTTON_Y));
      B = Math.max(b(R, KeyEvent.KEYCODE_BUTTON_A), b(R, KeyEvent.KEYCODE_BUTTON_X));
      menu = Math.max(b(L, KeyEvent.KEYCODE_BUTTON_SELECT), b(R, KeyEvent.KEYCODE_BUTTON_START));
      l3 = b(L, KeyEvent.KEYCODE_BUTTON_THUMBL);
      lean = Math.max(b(R, KeyEvent.KEYCODE_BUTTON_THUMBR), b(R, KeyEvent.KEYCODE_BUTTON_THUMBL));
      recenter = Math.max(b(R, KeyEvent.KEYCODE_BUTTON_MODE), Math.max(b(L, KeyEvent.KEYCODE_BUTTON_MODE), Math.max(b(L, KeyEvent.KEYCODE_BUTTON_Z), b(L, KeyEvent.KEYCODE_MEDIA_RECORD))));
    } else if (P != null) {
      float[] ls = Pads.mainStick(P), rs = Pads.secondStick(P);
      lx = ls[0]; ly = ls[1]; rx = rs[0]; ry = rs[1];
      lTrig = Math.max(b(P, KeyEvent.KEYCODE_BUTTON_L2), P.lt); lGrip = b(P, KeyEvent.KEYCODE_BUTTON_L1);
      rTrig = Math.max(b(P, KeyEvent.KEYCODE_BUTTON_R2), P.rt); rGrip = b(P, KeyEvent.KEYCODE_BUTTON_R1);
      A = b(P, KeyEvent.KEYCODE_BUTTON_A); B = b(P, KeyEvent.KEYCODE_BUTTON_B);
      X = b(P, KeyEvent.KEYCODE_BUTTON_X); Y = b(P, KeyEvent.KEYCODE_BUTTON_Y);
      menu = b(P, KeyEvent.KEYCODE_BUTTON_START); l3 = b(P, KeyEvent.KEYCODE_BUTTON_THUMBL);
      lean = b(P, KeyEvent.KEYCODE_BUTTON_THUMBR);
      recenter = Math.max(b(P, KeyEvent.KEYCODE_BUTTON_MODE), b(P, KeyEvent.KEYCODE_BUTTON_SELECT));
    } else {
      lx = ly = rx = ry = lTrig = lGrip = rTrig = rGrip = X = Y = A = B = menu = l3 = lean = recenter = 0;
    }

    // ---- re-center ----
    boolean rc = recenter > 0.5f;
    if (rc && !recenterPrev) {
      yaw = 0; pitch = 0; baseX = 0; baseZ = 0; leanX = leanY = leanZ = 0;
      if (L != null) L.recenter(); if (R != null) R.recenter(); if (P != null) P.recenter();
    }
    recenterPrev = rc;

    // ---- head look (right stick) ----
    float rate = Settings.lookSpeed * (float) Math.PI / 180f;
    yaw -= dz(rx) * rate * dt;
    pitch -= dz(ry) * rate * dt * (Settings.invLookY ? -1 : 1);
    pitch = Math.max(-1.45f, Math.min(1.45f, pitch));
    float[] yq = yawQ(yaw), hq = mul(yq, pitchQ(pitch));

    // ---- controller orientations (world): gyro, re-centered to where you face ----
    // one-gyro pad: D-pad Down moves the aiming gyro between right and left hand (D-pad is unused on Quest Touch)
    if (!joycons && P != null) {
      boolean sw = P.key(KeyEvent.KEYCODE_DPAD_DOWN) || P.hatY > 0.5f;
      if (sw && !swapPrev) { gyroLeft = !gyroLeft; P.vibrate(gyroLeft ? 60 : 30); leaning = false; }
      swapPrev = sw;
    } else gyroLeft = false;
    float[] qr, ql;
    if (joycons) {
      qr = R != null && R.gyro ? mul(yq, R.quat()) : hq;
      ql = L != null && L.gyro ? mul(yq, L.quat()) : hq;
    } else {
      float[] qg = P != null && P.gyro ? mul(yq, P.quat()) : hq;
      qr = gyroLeft ? hq : qg;
      ql = gyroLeft ? qg : hq;
    }
    float[] qAim = gyroLeft ? ql : qr;   // the controller you're actually moving (used for leaning)

    // ---- lean: hold R3 and tilt the aiming controller; left stick slides the standing spot ----
    boolean leanOn = lean > 0.5f;
    if (leanOn && !leaning) { leanAnchorQ = qAim.clone(); lAnchorX = leanX; lAnchorY = leanY; lAnchorZ = leanZ; }
    leaning = leanOn;
    float tx, ty, tz;
    if (leanOn && leanAnchorQ != null) {
      // where the controller points now vs. when you pressed, as a point on a sphere in front of you
      // pointing direction relative to the anchor: left/right moves you sideways, down/up moves you down/up,
      // and the further you lean off-centre the more you also lean forward (everything stays in front of you)
      float[] d = rot(mul(conj(leanAnchorQ), qAim), new float[]{ 0, 0, -1 });
      float reach = Settings.leanReach * 1.6f;
      float lxw = d[0] * reach, lyw = d[1] * reach, lzw = -(Math.abs(d[0]) + Math.abs(d[1])) * 0.35f * reach;
      float[] w = rot(yq, new float[]{ lxw, lyw, lzw });
      tx = lAnchorX + w[0]; ty = lAnchorY + w[1]; tz = lAnchorZ + w[2];
      // slide standing spot with left stick while leaning (relative to view yaw)
      float sp = Settings.moveSpeed * dt;
      float[] mv = rot(yq, new float[]{ dz(lx) * sp, 0, dz(ly) * sp });
      baseX += mv[0]; baseZ += mv[2];
    } else { tx = 0; ty = 0; tz = 0; }
    float k = leanOn ? 1f : Math.min(1f, dt * 6f);   // release: glide back to the original spot
    leanX += (tx - leanX) * k; leanY += (ty - leanY) * k; leanZ += (tz - leanZ) * k;
    float minY = 0.25f - Settings.eyeHeight;
    if (leanY < minY) leanY = minY;

    float hx = baseX + leanX, hy = Settings.eyeHeight + leanY, hz = baseZ + leanZ;
    head[0] = hq[0]; head[1] = hq[1]; head[2] = hq[2]; head[3] = hq[3]; head[4] = hx; head[5] = hy; head[6] = hz;

    // ---- hands: simple arm model off the head's yaw ----
    hand(right, qr, yq, hx, hy, hz, +1);
    hand(left, ql, yq, hx, hy, hz, -1);

    // ---- buttons (sticks: left stick is only the game's thumbstick when not leaning) ----
    float tlx = leanOn ? 0 : lx, tly = leanOn ? 0 : -ly;
    float[] c = cur;
    c[0] = lTrig; c[1] = lTrig > 0.05f ? 1 : 0; c[2] = lGrip; c[3] = X; c[4] = X; c[5] = Y; c[6] = Y; c[7] = menu;
    c[8] = dz(tlx); c[9] = dz(tly); c[10] = l3; c[11] = (Math.abs(tlx) > 0.15f || Math.abs(tly) > 0.15f || l3 > 0) ? 1 : 0; c[12] = 1;
    c[13] = rTrig; c[14] = rTrig > 0.05f ? 1 : 0; c[15] = rGrip; c[16] = A; c[17] = A; c[18] = B; c[19] = B;
    c[20] = 0; c[21] = 0; c[22] = 0; c[23] = 0; c[24] = 1;   // right stick is your head, not the game's
  }

  static void hand(float[] out, float[] q, float[] yq, float hx, float hy, float hz, int side) {
    float[] shoulder = rot(yq, new float[]{ 0.18f * side, -0.40f, -0.05f });
    float[] fore = rot(q, new float[]{ 0, 0, -0.32f });
    float[] qa = mul(q, pitchQ((float) Math.toRadians(Settings.aimDeg)));
    out[0] = qa[0]; out[1] = qa[1]; out[2] = qa[2]; out[3] = qa[3];
    out[4] = hx + shoulder[0] + fore[0]; out[5] = hy + shoulder[1] + fore[1]; out[6] = hz + shoulder[2] + fore[2];
  }

  static void sendButtons() {
    initIds();
    for (int i = 0; i < PATHS.length; i++) {
      float v = cur[i];
      if (!firstSend && Math.abs(v - sent[i]) < 0.004f) continue;
      sent[i] = v;
      if (SCALAR[i]) Native.sendButtonScalar(ids[i], v); else Native.sendButtonBinary(ids[i], v > 0.5f);
    }
    firstSend = false;
  }
  static void resendAll() { firstSend = true; }
}

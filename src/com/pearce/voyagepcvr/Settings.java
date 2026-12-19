package com.pearce.voyagepcvr;

import android.content.SharedPreferences;

public class Settings {
  static SharedPreferences sp;
  // 3D
  static volatile float ipdMm = 63f, convM = 1.5f, fovDeg = 60f, view = 0.74f;
  static volatile boolean swap = false;
  // movement
  static volatile float lookSpeed = 120f, leanReach = 0.9f, eyeHeight = 1.6f, moveSpeed = 1.0f, aimDeg = 45f, bright = 1.4f, gamma = 1.25f;
  static volatile boolean invLookY = false;
  // gyro
  static volatile boolean lInvX, lInvY, lInvZ, rInvX, rInvY, rInvZ;
  static volatile float gyroGain = 1f;

  static final String[] F = { "ipdMm", "convM", "fovDeg", "view", "lookSpeed", "leanReach", "eyeHeight", "moveSpeed", "gyroGain", "aimDeg", "bright", "gamma" };
  static final String[] B = { "swap", "invLookY", "lInvX", "lInvY", "lInvZ", "rInvX", "rInvY", "rInvZ" };

  static void load(SharedPreferences p) {
    sp = p;
    ipdMm = p.getFloat("ipdMm", 63f); convM = p.getFloat("convM", 1.5f); fovDeg = p.getFloat("fovDeg", 60f); view = p.getFloat("view", 0.74f);
    lookSpeed = p.getFloat("lookSpeed", 120f); leanReach = p.getFloat("leanReach", 0.9f); eyeHeight = p.getFloat("eyeHeight", 1.6f);
    moveSpeed = p.getFloat("moveSpeed", 1.0f); gyroGain = p.getFloat("gyroGain", 1f); aimDeg = p.getFloat("aimDeg", 45f); bright = p.getFloat("bright", 1.4f); gamma = p.getFloat("gamma", 1.25f);
    swap = p.getBoolean("swap", false); invLookY = p.getBoolean("invLookY", false);
    lInvX = p.getBoolean("lInvX", false); lInvY = p.getBoolean("lInvY", false); lInvZ = p.getBoolean("lInvZ", false);
    rInvX = p.getBoolean("rInvX", false); rInvY = p.getBoolean("rInvY", false); rInvZ = p.getBoolean("rInvZ", false);
  }

  static float getF(String k) {
    switch (k) { case "ipdMm": return ipdMm; case "convM": return convM; case "fovDeg": return fovDeg; case "view": return view;
      case "lookSpeed": return lookSpeed; case "leanReach": return leanReach; case "eyeHeight": return eyeHeight;
      case "moveSpeed": return moveSpeed; case "aimDeg": return aimDeg; case "bright": return bright; case "gamma": return gamma; default: return gyroGain; }
  }
  static void setF(String k, float v) {
    switch (k) { case "ipdMm": ipdMm = v; break; case "convM": convM = v; break; case "fovDeg": fovDeg = v; break; case "view": view = v; break;
      case "lookSpeed": lookSpeed = v; break; case "leanReach": leanReach = v; break; case "eyeHeight": eyeHeight = v; break;
      case "moveSpeed": moveSpeed = v; break; case "aimDeg": aimDeg = v; break; case "bright": bright = v; break; case "gamma": gamma = v; break; default: gyroGain = v; }
    if (sp != null) sp.edit().putFloat(k, v).apply();
    reapplyGyro();
  }
  static boolean getB(String k) {
    switch (k) { case "swap": return swap; case "invLookY": return invLookY; case "lInvX": return lInvX; case "lInvY": return lInvY;
      case "lInvZ": return lInvZ; case "rInvX": return rInvX; case "rInvY": return rInvY; default: return rInvZ; }
  }
  static void setB(String k, boolean v) {
    switch (k) { case "swap": swap = v; break; case "invLookY": invLookY = v; break; case "lInvX": lInvX = v; break; case "lInvY": lInvY = v; break;
      case "lInvZ": lInvZ = v; break; case "rInvX": rInvX = v; break; case "rInvY": rInvY = v; break; default: rInvZ = v; }
    if (sp != null) sp.edit().putBoolean(k, v).apply();
    reapplyGyro();
  }
  static void resetDefaults() {
    if (sp != null) { SharedPreferences.Editor e = sp.edit(); for (String k : F) e.remove(k); for (String k : B) e.remove(k); e.apply(); load(sp); }
    reapplyGyro();
  }

  static void applyGyro(Pads.Dev d) {
    boolean left = d.kind == Pads.KIND_LEFT;
    d.invX = left ? lInvX : rInvX; d.invY = left ? lInvY : rInvY; d.invZ = left ? lInvZ : rInvZ; d.gain = gyroGain;
  }
  static void reapplyGyro() { synchronized (Pads.class) { for (Pads.Dev d : Pads.devs) applyGyro(d); } }
}

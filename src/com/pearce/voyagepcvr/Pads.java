package com.pearce.voyagepcvr;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.MotionEvent;
import java.util.ArrayList;

/* Wireless controllers as Android gamepads: Joy-Con (L) / Joy-Con (R) as two hands, or one full pad
   (DualSense, Pro Controller, Xbox...) driving both hands. Each device's own gyro (Android 12+
   InputDevice sensors) is integrated into an orientation. */
public class Pads {
  static final int KIND_FULL = 0, KIND_LEFT = 1, KIND_RIGHT = 2;

  static class Dev implements SensorEventListener {
    int id; String name; int kind;
    final java.util.HashSet<Integer> keys = new java.util.HashSet<Integer>();
    float x, y, z, rz, rx, ry, hatX, hatY, lt, rt;
    boolean hasZ, hasRx, hasLt, hasRt;
    double qx, qy, qz, qw = 1; long lastNs; volatile boolean gyro; volatile long gyroSamples;
    Object sensorMgr; android.os.Vibrator vib;
    boolean invX, invY, invZ; float gain = 1f;

    boolean key(int k) { synchronized (this) { return keys.contains(k); } }
    float[] quat() { synchronized (this) { return new float[]{ (float) qx, (float) qy, (float) qz, (float) qw }; } }

    @Override public void onSensorChanged(SensorEvent ev) {
      if (ev.sensor.getType() != Sensor.TYPE_GYROSCOPE) return;
      long ns = ev.timestamp; double dt = lastNs == 0 ? 0 : (ns - lastNs) / 1e9; lastNs = ns;
      gyroSamples++;
      if (dt <= 0 || dt > 0.1) return;
      double gx = ev.values[0] * gain * (invX ? -1 : 1), gy = ev.values[1] * gain * (invY ? -1 : 1), gz = ev.values[2] * gain * (invZ ? -1 : 1);
      double h = dt * 0.5, dx = gx * h, dy = gy * h, dz = gz * h;
      synchronized (this) {
        double nx = qw * dx + qx + qy * dz - qz * dy, ny = qw * dy - qx * dz + qy + qz * dx;
        double nz = qw * dz + qx * dy - qy * dx + qz, nw = qw - qx * dx - qy * dy - qz * dz;
        double n = Math.sqrt(nx * nx + ny * ny + nz * nz + nw * nw);
        qx = nx / n; qy = ny / n; qz = nz / n; qw = nw / n;
      }
    }
    @Override public void onAccuracyChanged(Sensor s, int a) {}

    /* remove yaw so this controller points straight ahead */
    void recenter() {
      synchronized (this) {
        // full reset is the most predictable for a 3DoF gyro controller held forward
        qx = 0; qy = 0; qz = 0; qw = 1;
      }
    }
    void vibrate(long ms) { try { if (vib != null && vib.hasVibrator()) vib.vibrate(Math.max(10, Math.min(ms, 500))); } catch (Throwable t) {} }
  }

  static final ArrayList<Dev> devs = new ArrayList<Dev>();

  static boolean isPad(InputDevice d) {
    if (d == null || d.isVirtual()) return false;
    int s = d.getSources();
    return (s & InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD || (s & InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK;
  }

  static int kindOf(String n) {
    String l = n == null ? "" : n.toLowerCase();
    if (l.contains("joy-con (l)") || l.contains("joycon (l)") || l.contains("joy-con l") || (l.contains("joy-con") && l.contains("left"))) return KIND_LEFT;
    if (l.contains("joy-con (r)") || l.contains("joycon (r)") || l.contains("joy-con r") || (l.contains("joy-con") && l.contains("right"))) return KIND_RIGHT;
    return KIND_FULL;
  }

  static synchronized Dev get(InputDevice d) {
    for (Dev v : devs) if (v.id == d.getId()) return v;
    Dev v = new Dev();
    v.id = d.getId(); v.name = d.getName(); v.kind = kindOf(v.name);
    try { v.vib = d.getVibrator(); } catch (Throwable t) {}
    try {
      Object sm = InputDevice.class.getMethod("getSensorManager").invoke(d);
      if (sm instanceof SensorManager) {
        Sensor g = ((SensorManager) sm).getDefaultSensor(Sensor.TYPE_GYROSCOPE);
        if (g != null) { ((SensorManager) sm).registerListener(v, g, SensorManager.SENSOR_DELAY_GAME); v.sensorMgr = sm; v.gyro = true; }
      }
    } catch (Throwable t) {}
    Settings.applyGyro(v);
    devs.add(v);
    return v;
  }

  static synchronized void removed(int id) {
    for (int i = 0; i < devs.size(); i++) if (devs.get(i).id == id) {
      Dev v = devs.remove(i);
      try { if (v.sensorMgr != null) ((SensorManager) v.sensorMgr).unregisterListener(v); } catch (Throwable t) {}
      return;
    }
  }

  static synchronized void releaseAll() {
    for (Dev v : devs) try { if (v.sensorMgr != null) ((SensorManager) v.sensorMgr).unregisterListener(v); } catch (Throwable t) {}
    devs.clear();
  }

  /* the device playing a role: left hand, right hand, or a full pad */
  static synchronized Dev find(int kind) { for (Dev v : devs) if (v.kind == kind) return v; return null; }

  static boolean key(KeyEvent e) {
    InputDevice d = e.getDevice();
    if (!isPad(d)) return false;
    int k = e.getKeyCode();
    if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_POWER) return false;
    Dev v = get(d);
    synchronized (v) { if (e.getAction() == KeyEvent.ACTION_DOWN) v.keys.add(k); else if (e.getAction() == KeyEvent.ACTION_UP) v.keys.remove(k); }
    return true;
  }

  static float ax(MotionEvent e, InputDevice d, int a) { return d.getMotionRange(a, e.getSource()) == null ? 0f : e.getAxisValue(a); }

  static boolean motion(MotionEvent e) {
    InputDevice d = e.getDevice();
    if (!isPad(d) || (e.getSource() & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) return false;
    Dev v = get(d);
    synchronized (v) {
      v.x = ax(e, d, MotionEvent.AXIS_X); v.y = ax(e, d, MotionEvent.AXIS_Y);
      v.hasZ = d.getMotionRange(MotionEvent.AXIS_Z, e.getSource()) != null && d.getMotionRange(MotionEvent.AXIS_RZ, e.getSource()) != null;
      v.hasRx = d.getMotionRange(MotionEvent.AXIS_RX, e.getSource()) != null && d.getMotionRange(MotionEvent.AXIS_RY, e.getSource()) != null;
      v.z = ax(e, d, MotionEvent.AXIS_Z); v.rz = ax(e, d, MotionEvent.AXIS_RZ);
      v.rx = ax(e, d, MotionEvent.AXIS_RX); v.ry = ax(e, d, MotionEvent.AXIS_RY);
      v.hatX = ax(e, d, MotionEvent.AXIS_HAT_X); v.hatY = ax(e, d, MotionEvent.AXIS_HAT_Y);
      v.hasLt = d.getMotionRange(MotionEvent.AXIS_LTRIGGER, e.getSource()) != null || d.getMotionRange(MotionEvent.AXIS_BRAKE, e.getSource()) != null;
      v.hasRt = d.getMotionRange(MotionEvent.AXIS_RTRIGGER, e.getSource()) != null || d.getMotionRange(MotionEvent.AXIS_GAS, e.getSource()) != null;
      v.lt = Math.max(ax(e, d, MotionEvent.AXIS_LTRIGGER), ax(e, d, MotionEvent.AXIS_BRAKE));
      v.rt = Math.max(ax(e, d, MotionEvent.AXIS_RTRIGGER), ax(e, d, MotionEvent.AXIS_GAS));
    }
    return true;
  }

  /* stick helpers: a Joy-Con only has one stick, reported on X/Y (left) or on X/Y, Z/RZ or RX/RY (right) */
  static float[] mainStick(Dev v) { synchronized (v) { return new float[]{ v.x, v.y }; } }
  static float[] secondStick(Dev v) {
    synchronized (v) {
      if (v.hasZ && (Math.abs(v.z) > 0.01f || Math.abs(v.rz) > 0.01f || !v.hasRx)) return new float[]{ v.z, v.rz };
      if (v.hasRx) return new float[]{ v.rx, v.ry };
      return new float[]{ 0, 0 };
    }
  }
  static float[] rightJoyConStick(Dev v) {
    float[] s = secondStick(v);
    if (Math.abs(s[0]) > 0.01f || Math.abs(s[1]) > 0.01f) return s;
    return mainStick(v);
  }
}

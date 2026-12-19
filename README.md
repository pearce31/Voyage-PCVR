# Voyage PCVR

SteamVR on the **Voyage 3D** Your PC runs SteamVR + the ALVR server; the phone acts as the
headset.
A wireless **DualSense** becomes the motion controllers.

## What you need
- **PC:** Steam + SteamVR, and the **ALVR server v20.8.0** (exactly this version — the app's ALVR library speaks v20.8.0)
- **Voyage 3D:** 
- **Controller:** DualSense paired over Bluetooth (its gyro aims a hand). 

## Setup
1. Install and start ALVR v20.8.0 on the PC (controllers stay enabled, default emulation).
2. Open Voyage PCVR. In the ALVR dashboard, **Trust** the new "Voyage PCVR" device.
3. Start a SteamVR game. Allow camera access on first launch.

## Controls (DualSense)
| Control | Action |
|---|---|
| R2 / L2 | right / left trigger |
| R1 / L1 | right / left grip |
| Cross / Circle | A / B (right) |
| Square / Triangle | X / Y (left) |
| Options | menu |
| Left stick (+ L3) | thumbstick (+ click) |
| **Right stick** | look around (your "head") |
| **Hold R3 + tilt controller** | lean anywhere in front of you, down to the floor; let go to return. Left stick while holding slides your spot |
| **D-pad Down** | swap which hand the gyro aims (right ↔ left) |
| PS / Create | re-center (hold the controller pointing forward) |



Phone screen: **tap** = settings (brightness, gamma, eye separation, converge, field of view, sweet spot, swap eyes, look speed, lean reach,
eye height, hand aim angle, gyro gain/inverts). 



Build: `./build.sh` (see the comments inside; no Android NDK needed).

## Credits & licenses
- **This app:** MIT (see `LICENSE`).
- **ALVR** (`jni/prebuilt/.../libalvr_client_core.so`) — https://github.com/alvr-org/ALVR — MIT, see `THIRD_PARTY_LICENSES/ALVR-LICENSE.txt`.
- **Google Cardboard SDK** (`jni/prebuilt/.../libGfxPluginCardboard.so`, used here only as the C++ runtime ALVR's library links against) — Apache-2.0, see `THIRD_PARTY_LICENSES/Cardboard-SDK-Apache-2.0.txt`.
- Both prebuilt libraries were taken from **PhoneVR** v2.0.0-beta (https://github.com/alvr-org/PhoneVR), whose source was a
  reference for driving ALVR on a phone. Thanks to the PhoneVR and ALVR developers.
- 

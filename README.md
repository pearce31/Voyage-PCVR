# Voyage PCVR

SteamVR on the **ZTE Voyage 3D**, glasses-free. Your PC runs SteamVR + the ALVR server; the phone
acts as the headset, with its eye tracking keeping the 3D lined up as you move.
A **DualSense / DualShock 4**, **Joy-Cons** (single or paired), or a **Daydream / Gear VR**
controller becomes the motion controllers.

## What you need
- **PC:** Steam + SteamVR, and the **ALVR server v20.8.0** (exactly this version — the app's ALVR library speaks v20.8.0)
- **Voyage 3D:** camera access for the eye tracking (asked on first launch)
- **Controller:** any of the controllers above. Gamepads and Joy-Cons pair in Android's Bluetooth
  settings; Daydream / Gear VR pair from inside the app (see below).

## Setup
1. Install and start ALVR v20.8.0 on the PC (controllers stay enabled, default emulation).
2. Open Voyage PCVR. In the ALVR dashboard, **Trust** the new "Voyage PCVR" device.
3. Start a SteamVR game. Allow camera access on first launch.

ALVR video settings: **HEVC** recommended. Keep **foveated encoding on** for the Voyage
(with it off, the stream keeps restarting and never starts).

## Movement modes
Two modes: **game walk** (the game's own locomotion, with its collisions) and **runtime walk**
(the app moves you itself, through walls). Runtime walk is on at start.

## Controls

### DualSense / DualShock 4
| Control | Action |
|---|---|
| R2 / L2 | right / left trigger |
| R1 / L1 | right / left grip |
| Cross / Circle | A / B (right) |
| Square / Triangle | X / Y (left) |
| Options | menu |
| Left stick (+ L3) | walk (+ click) |
| **Right stick** | look around (your "head") |
| **Hold R3 or D-pad Down + tilt controller** | lean anywhere in front of you, down to the floor; left stick while holding slides your spot |
| D-pad Right | swap which hand the gyro aims (right ↔ left) |
| D-pad Left | one / two-hand gyro |
| PS, tap | switch game walk / runtime walk |
| PS, hold / Create | re-center (hold the controller pointing forward) |

### Joy-Cons, paired
| Control | Action |
|---|---|
| Left stick / right stick | walk / look |
| ZL / ZR | left / right trigger |
| L / R | left / right grip |
| Right Joy-Con: A or Y | A |
| Right Joy-Con: B or X | B |
| Left Joy-Con: arrow down or left | X |
| Left Joy-Con: arrow up or right | Y |
| - / + | menu |
| Hold right stick click | lean (tilt) |
| Home / Capture, tap | switch game walk / runtime walk |
| Home / Capture, hold (or both stick clicks) | re-center |

### One Joy-Con
| Control | Action |
|---|---|
| Stick | walk + turn |
| ZR / ZL | trigger |
| R / L | grip |
| Face buttons / arrows | A B X Y |
| + / -, tap | switch hands (trigger and grip to the other hand) |
| + / -, hold | lean (tilt the Joy-Con, or move the stick without gyro) |
| + / -, double-tap | menu / dashboard |
| Right Joy-Con: hold stick click + up / down | look up / down (a quick tap = stick click) |
| Left Joy-Con: stick click | stick click (running) |
| Home / Capture, tap | switch game walk / runtime walk |
| Home / Capture, hold | re-center |

### One Daydream / Gear VR
| Control | Action |
|---|---|
| Edge click, top / bottom | walk forward / back |
| Edge click, left / right | turn (diagonals walk and turn; the turn eases in toward the sides) |
| Swipe up / down (no click) | look up / down |
| Centre click (Daydream) / trigger (Gear VR) | trigger |
| Home, tap | A (X in left-hand mode) |
| Home, double-tap | switch game walk / runtime walk |
| Home, hold | re-center |
| Vol+ | B (Y in left-hand mode) |
| Vol- | grip |
| Hold Vol+ + tilt | lean |
| App (Daydream) / Back (Gear VR), tap | switch hands (gyro follows) |
| App / Back, hold | dashboard |

Settings → *Single Daydream / Gear VR: old scheme* gives the older layout instead: edge click looks
around in the right hand, and walks + turns in the left hand.

### Two controllers
- **Two Daydream / Gear VR:** right = Home A, Vol+ B, touchpad looks; left = Home X, Vol+ Y,
  Vol- menu, touchpad walks + turns. Home double-tap on either switches the walk mode.
- **Daydream / Gear VR + a Joy-Con:** the motion controller is the right hand, the Joy-Con the left
  (stick walks and turns, arrows = X / Y, Home / Capture tap = walk mode, hold = re-center).
- **Swap hands** (settings): with one controller in each hand, they trade left / right.

### Daydream / Gear VR pairing
Allow *Nearby devices* when the app asks. Don't pair them in Android's Bluetooth settings: press
Home on the controller with the app open and it pairs from inside the app. While a Joy-Con is
connected the search pauses (it makes Joy-Con presses lag). If a controller is never found, charge
it and reset it (hold App + Home).

### Joy-Con notes
- Joy-Con gyro aims the hands where the phone supports it. On some devices it can make button
  presses lag for the first ~20 seconds; if they stay laggy, untick *Joy-Con gyro* in the settings.
- *Joy-Con drift fix* uses the accelerometer. It's off by default: on most Joy-Cons it adds drift and
  Bluetooth traffic.

## Screen gestures
| Gesture | Action |
|---|---|
| Tap | settings |
| Two-finger hold | re-center the eye tracking |
| Three-finger hold | cycle the eye-tracking mode (A / B / C / D / off) |

Settings: brightness, gamma, eye separation, converge, field of view, sweet spot, swap eyes, look
speed, lean reach, eye height, slide speed, toggle grab, lean stays, invert look, hand aim angle,
hand height, gyro gain / inverts, Joy-Con gyro / drift fix / rumble, and all the Daydream / Gear VR
options (search, two controllers, fast link, touchpad, old scheme, swap hands).

Build: `./build.sh` (see the comments inside; no Android NDK needed).

## Credits & licenses
- **This app:** MIT (see `LICENSE`).
- **ALVR** (`jni/prebuilt/.../libalvr_client_core.so`) — https://github.com/alvr-org/ALVR — MIT, see `THIRD_PARTY_LICENSES/ALVR-LICENSE.txt`.
- **Google Cardboard SDK** (`jni/prebuilt/.../libGfxPluginCardboard.so`, used here only as the C++ runtime ALVR's library links against) — Apache-2.0, see `THIRD_PARTY_LICENSES/Cardboard-SDK-Apache-2.0.txt`.
- Both prebuilt libraries were taken from **PhoneVR** v2.0.0-beta (https://github.com/alvr-org/PhoneVR), whose source was a
  reference for driving ALVR on a phone. Thanks to the PhoneVR and ALVR developers.

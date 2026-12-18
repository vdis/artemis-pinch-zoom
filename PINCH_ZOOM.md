# Natural trackpad document zoom

This branch is based on Artemis Android v20.2.6. In **Trackpad (natural / double-tap drag)** mode, spreading two fingers sends Ctrl+wheel up; bringing them together sends Ctrl+wheel down. This changes the document's zoom in applications supporting that shortcut, at the current mouse position. It does not enlarge the streamed video.

The original trackpad code continues to handle mouse movement, taps, double-tap dragging and horizontal/vertical scrolling. Native multi-touch, gaming trackpad mode and physical touchpad input are outside this change.

## Touchscreen sensitivity (test build 3)

Natural touchscreen trackpad mode reads **触摸板 X 轴灵敏度 / 触摸板 Y 轴灵敏度** in Input Settings, the signed sliders ranging from -200% to 200%. The defaults of 100% preserve original speed; 0% disables an axis, and negative values reverse it. Reconnect the stream after changing settings. These sliders also apply to physical touchpads, while axis swapping remains specific to physical input. The separate legacy **触控板灵敏度X轴 / Y轴** sliders apply to gaming mode and virtual TP controls. Test build 2 connected natural mode to those legacy controls; build 3 corrects that mapping. The settings descriptions now distinguish these groups. Pinch recognition and zoom speed do not depend on sensitivity.

## Gesture handling

- Two-finger movement is briefly withheld until spacing change can be distinguished from a scroll. If it is a scroll or tap, the original events are replayed in order, including their timestamps and history.
- A pinch requires both a distance threshold and spacing change greater than centroid movement. Small contact jitter does not zoom.
- Once scrolling starts, it stays a scroll until contact ends. After a pinch, the remaining finger is ignored until all contacts are lifted, preventing an accidental click or mouse jump.
- Each 10% multiplicative change in finger spacing produces one wheel notch. Zoom steps depend on the host application.
- Ctrl is synthesized only for the wheel batch, released in a finally block, and is not synthesized or released when the client's modifier state reports Ctrl already held.

## Build

Use a full JDK 17 or 21, Android SDK platform 36, build-tools 35.0.0 and NDK 27.0.12077973. Initialize native dependencies with `git submodule update --init --recursive`.

```sh
./gradlew testNonRoot_gameDebugUnitTest --tests com.limelight.binding.input.touch.TrackpadPinchHandlerTest --tests com.limelight.GameTrackpadZoomTest
./gradlew assembleNonRoot_gameDebug
```

The debug APK uses application ID `com.limelight.noirdebug` and the application label **Diana**. It installs alongside Artemis and requires its own host pairing. This is a test build, not a signed update from the Artemis maintainer.

## Build validation

All 22 targeted tests passed (13 gesture tests, 3 Ctrl/wheel tests and 6 sensitivity integration tests), and `assembleNonRoot_gameDebug` completed. The sensitivity tests read real saved preference keys through PreferenceConfiguration before selecting natural mode and checking mouse/scroll output, including negative and zero values. The APK's v1/v2 signatures were verified and its four native ABIs are arm64-v8a, armeabi-v7a, x86 and x86_64. Real-device streaming behavior remains unverified.

## Device validation checklist

Automated gesture tests do not replace a real streaming test. On the Android device and Sunshine host, verify:

1. One-finger movement, click, double click and double-tap drag still work.
2. Two-finger tap still right-clicks; horizontal and vertical scrolling retain direction and inertia.
3. Pinching over a browser/PDF document changes its zoom without scrolling it or moving the cursor.
4. Lifting either finger first after pinching does not click or move the cursor. The next one-finger gesture works.
5. Reversing a pinch zooms in the opposite direction; holding a physical Ctrl key remains respected.
6. Cancelling input, changing mouse mode and switching apps leave no mouse button or Ctrl held down.

Relevant upstream discussions: [#28](https://github.com/ClassicOldSong/moonlight-android/issues/28), [#244](https://github.com/ClassicOldSong/moonlight-android/issues/244). PR [#608](https://github.com/ClassicOldSong/moonlight-android/pull/608) independently demonstrates the Ctrl+wheel approach but also includes many unrelated desktop changes; this branch does not incorporate that PR.

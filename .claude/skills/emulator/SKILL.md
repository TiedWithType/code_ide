---
name: emulator
description: Test Code IDE on an Android emulator inside the cloud container (install APK, tap, type, screenshots, UI tree). Use when asked to click through the app, check a screen or reproduce a phone report before sending an APK.
---

# Android emulator (tools/emu.sh)

No KVM here: the emulator runs in software CPU emulation (TCG). Boot takes several minutes and the UI is slow,
so wait for each step and check with a screenshot. This is a pre-check only: it does **not** replace the phone
test (RULES.md 5) — `DEVICE_TESTS.psv` points stay `n` until the user confirms them on a real device.

```sh
export EMU_HOME="$SCRATCH/emu"                 # scratchpad, never the repo (~2.5 GB)
sh tools/emu.sh setup                           # once per container: SDK emulator, platform-tools, Android 14 x86_64, AVD 720x1600
sh tools/emu.sh start                           # run in background (run_in_background); returns when boot completed
sh tools/emu.sh install OUT.apk && sh tools/emu.sh launch
sh tools/emu.sh shot "$SCRATCH/s1.png"           # then Read the PNG to see the screen
sh tools/emu.sh ui                               # "x,y|text|content-desc|id" for each element
sh tools/emu.sh tap-text "Więcej opcji"          # tap by text or content-desc; or: tap X Y
sh tools/emu.sh type 'abc' ; sh tools/emu.sh key KEYCODE_ENTER ; sh tools/emu.sh back
sh tools/emu.sh push file.html /sdcard/Download/ ; sh tools/emu.sh logcat 300 | grep -i 'code.ide\|AndroidRuntime'
sh tools/emu.sh stop
```

Workflow: build the APK (`android/<version>/build.sh`), install, walk the relevant `DEVICE_TESTS.psv` points with
`ui`/`tap-text`/`shot`, look at each screenshot, check `logcat` for `FATAL EXCEPTION`. Report what was seen on the
emulator separately from what still needs the phone. Screenshots stay in the scratchpad unless the user asks for them.

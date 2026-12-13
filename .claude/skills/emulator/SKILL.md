---
name: emulator
description: Take a screenshot of Code IDE on an Android emulator inside the cloud container (install APK, launch, tap, screenshot). Very slow without KVM – use only when a screenshot is worth ~30 minutes; otherwise ask the user to test on the phone.
---

# Android emulator (tools/emu.sh)

This container has no KVM: the emulator runs in software emulation on one CPU core. Measured: boot ~7 min,
installing the APK ~1.5 min, the app's first screen after several more minutes, and Android keeps showing
"system isn't responding". UI test frameworks (Maestro) were tried and dropped: too slow and heavy here.
It never replaces the phone test (RULES.md 5) – `DEVICE_TESTS.psv` points stay `n` until the user confirms them.

```sh
export EMU_HOME="$SCRATCH/emu"            # scratchpad, never the repo (~2.5 GB)
sh tools/emu.sh setup                      # once per container: emulator, platform-tools, Android 14 x86_64, AVD 720x1600
sh tools/emu.sh start                      # run_in_background; returns after boot, hides ANR/error dialogs
sh tools/emu.sh install OUT.apk && sh tools/emu.sh launch   # install grants all-files access and notifications
sh tools/emu.sh shot "$SCRATCH/s.png"       # then Read the PNG
sh tools/emu.sh ui | tap-text "More options" | tap X Y | type T | key K | back | logcat 300
sh tools/emu.sh stop                        # free the CPU when done
```

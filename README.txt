==============================================================
  GearVoice v0.5.1 (NEMESIS Standalone) - Gen5W Head Unit
  Author: Digilog-ELM | https://blog.naver.com/wing0315
==============================================================

[Requirements]
- Hyundai / Kia / Genesis Gen5W head unit (Android 4.4.2, NEMESIS installed)
- Runs standalone on NEMESIS (HMG-API is NOT required)

[Before Installing]
- The package list icon needs NEMESIS 1.17 or newer. If NEMESIS refuses the
  package, use the installer with "noicon" in its name.
- Using 0.5.0? Just install over it. Your settings stay.

  ************************************************************
  *  USING 0.4.1 (HMG-API) OR 0.6.x? UNINSTALL IT FIRST!     *
  *  This version cannot be installed over them.             *
  ************************************************************
  NEMESIS Manager -> the old GearVoice -> Uninstall
  Settings start fresh, so choose them again after installing.

[USB Installation]
1. Copy NEMESIS.data and the packages/ folder to the root of a FAT32/exFAT USB stick.
   (Only one NEMESIS package per stick.)
2. Start the car, wait for the head unit to boot, insert the USB and confirm in NEMESIS.
3. Reboot the head unit once.

[New in v0.5.1]
- The sound type starts out matched to the car: B on cars with an external
  amplifier, A on the others. Your own choice always wins.
- Drive (D) is spoken as fast with B as with A. The D wait setting is gone.
- The shift lever stops "Drive" from being spoken first when you shift to R.
- The Ambient tab now shows on cars whose ambient light it missed (Sonata DN8 and others).
- The launch warning can use "or less" or "or more" for the speed.

[Features]
- Gear voice: 8 voices for each of P/R/N/D, or a different one each time (Random)
- Sound type: picked for the car; change it if you hear nothing
    * A. Standard: most cars
    * B. Special: cars with an external amplifier (Sonata DN8 and others);
      plays like the built-in navigation
    * Tap one to hear a test voice.
- Ambient (trial): one of 64 colors per gear (off at first)
    * Defaults: D green / N yellow / R red / P blue
    * Turning it off brings your own color back.
    * Factory-fitted ambient lights only.
- Launch warning: once when you press the pedal hard at the chosen speed (off at first)
    * Next to Speed, choose "or less" (pulling away) or "or more" (while driving).
    * Defaults: 20 km/h or less, 90% pedal or more. 3 voices.
    * Speaks again after you ease off the pedal.
- Volume: gear voice and launch warning can each be turned down.
- Korean / English UI follows the head unit language

[Good to Know]
- If neither A nor B can be heard, the car is not supported yet.
- If you tapped A or B yourself in 0.5.0, that choice stays. If you hear
  nothing, tap the other one in the Sound Type tab.
- Car volume and ambient brightness are never changed.
- Ambient is a trial feature that has not been checked on enough cars yet.
  * If the color does not change, select Custom color in the car's mood lamp settings.
  * "Can't read this car's ambient signal yet" means colors are left alone.
    Please tell the author your car model.
  * Cars without a factory ambient light, or with an aftermarket one, do not show the tab.
- The launch warning is an extra reminder, not a safety device. Always follow the cluster warning.

[Uninstall]
- Turn Ambient off first to get your own color back.
- NEMESIS Manager -> My Packages -> GearVoice -> Uninstall

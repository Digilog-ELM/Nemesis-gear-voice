==============================================================
  GearVoice v0.6.9 (NEMESIS Standalone) - Gen5W Head Unit
  Author: Digilog-ELM | https://blog.naver.com/wing0315
==============================================================

[Requirements]
- Hyundai / Kia / Genesis Gen5W head unit (Android 4.4.2, NEMESIS installed)
- Runs standalone on NEMESIS (HMG-API is NOT required)

[Before Installing]
- The package list icon needs NEMESIS 1.17 or newer. If NEMESIS refuses the
  package, use the installer with "noicon" in its name.
- Using 0.5.0 or 0.5.1? Just install over it. Your settings stay.

  ************************************************************
  *  USING 0.4.1 (HMG-API) OR 0.6.0-0.6.3? UNINSTALL FIRST!  *
  *  This version cannot be installed over them.             *
  ************************************************************
  NEMESIS Manager -> the old GearVoice -> Uninstall
  Settings start fresh, so choose them again after installing.

[USB Installation]
1. Copy NEMESIS.data and the packages/ folder to the root of a FAT32/exFAT USB stick.
   (Only one NEMESIS package per stick.)
2. Start the car, wait for the head unit to boot, insert the USB and confirm in NEMESIS.
3. Reboot the head unit once.

[New in v0.6.9]
- Reverse chime: starts one second after the R voice and repeats at an even beat until you leave R.
- Seat belt reminder and start sound (5 sounds or Random).
- Lighter: voices and car signals that are not in use are no longer read.

[Features]
- Gear voice: 8 voices for each of P/R/N/D, or a different one each time (Random)
- Reverse chime: stops as soon as you leave R (off at first)
    * Turn it on at the bottom right of the Gear Voice tab.
- Seat belt reminder: once when unbuckled for 3 seconds in D (on at first)
    * 6 voices; driver and passenger can be switched separately.
- Start sound: 5 sounds or Random, extra delay none/1s/2s (off at first)
    * Once each time the car turns on; stops when you shift.
    * If the head unit has to boot, it plays once booting is done.
    * For a remote start, choose "1s after door" or "Screen on".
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
- Volume: each kind of sound can be turned down on its own.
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
- The seat belt reminder, launch warning and reverse chime are extra reminders, not safety devices.
  The reverse chime does not detect obstacles. Always follow the cluster warning.

[Uninstall]
- Turn Ambient off first to get your own color back.
- NEMESIS Manager -> My Packages -> GearVoice -> Uninstall

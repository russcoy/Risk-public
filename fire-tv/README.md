# Fire TV debloat kit

Scripts to strip Amazon ads, sponsored rows, telemetry and preinstalled apps off a
Fire TV over ADB, and to put everything back. Built for a **Hisense 65QD6SFM**
(Fire OS 8 / Android 14), run from a Mac, and tested on that TV on 2026-12-20. Nothing here roots the TV or touches the system
partition: packages are only disabled (or, with `--hard`, hidden) for the TV's
user, so a factory reset or `restore.sh` always undoes it.

| File | What it does |
| --- | --- |
| `packages.txt` | The list of packages to disable, one per line, each with a comment. Edit this, not the scripts. |
| `debloat.sh` | Connects to the TV and disables everything in `packages.txt`. |
| `restore.sh` | Re-enables everything in `packages.txt`, or only the packages you name. |

## 1. Set up the TV (once per factory reset)

On Hisense Fire TVs the menu is called **Device & Software** (other Fire TVs
call it *My Fire TV*).

1. **Turn on Developer Options.** Settings → Device & Software → About. Highlight
   the top entry (the TV's name) and press Select on the remote **7 times** until
   it says you're a developer. If that does nothing, try the same on "Build".
2. **Turn on ADB debugging.** Settings → Device & Software → Developer Options →
   **ADB debugging: ON**.
3. **Find the TV's IP address.** Settings → Device & Software → About → Network
   (or Settings → Network). It looks like `192.168.4.34`. Giving the TV a
   reserved IP in your router saves you looking it up next time.
4. **Same network.** The Mac and the TV must be on the same Wi-Fi network, and
   the router must not have AP/client isolation on, or adb can't see the TV.

## 2. Set up the Mac (once)

The scripts look for Google's platform-tools at
`~/Claude/fire-tv/android-tools/platform-tools/adb`, then
`~/android-tools/platform-tools/adb`, then any `adb` on your PATH. If you have
none, download *SDK Platform-Tools for Mac* from
<https://developer.android.com/tools/releases/platform-tools> and unzip it into
`~/Claude/fire-tv/android-tools/`. Any other `adb` works too: `ADB=/path/to/adb ./debloat.sh ...`
(or just have `adb` on your PATH, e.g. `brew install android-platform-tools`).

## 3. Run it

```bash
cd fire-tv
./debloat.sh 192.168.4.34 --list      # see which Amazon packages this TV has
./debloat.sh 192.168.4.34 --dry-run   # see what would change
./debloat.sh 192.168.4.34             # do it
```

The first time, the TV shows **"Allow USB debugging?"**. Tick *Always allow from
this computer* and choose OK. The script waits about 20 seconds for you.

Each package is reported as `disabled`, `already`, `not found` (this TV doesn't
have it, which is fine) or `FAILED`. Fire OS refuses `pm disable-user` for some
Amazon packages; for those, run again with `--hard`, which falls back to
`pm uninstall -k --user 0` (the app stays on the TV's system partition and
`restore.sh` reinstalls it). A log of what changed is written next to the
script as `debloat-<date>.log`.

Restart the TV afterwards (Settings → Device & Software → Restart) so the home
screen drops ads it has already cached.

**What to expect on the 65QD6SFM:** in the 2026-12-20 run all 16 active
packages disabled cleanly and the TV was back on the home screen about 40
seconds after rebooting. Fire OS turned two back on during the reboot, Alexa
alerts (`com.amazon.tv.alexaalerts`) and the UK Freeview app
(`uk.co.freeview.s4c`). Both are harmless; running the script again turns
them off until the next reboot.

## Undo

```bash
./restore.sh 192.168.4.34                     # put back everything in packages.txt
./restore.sh 192.168.4.34 com.amazon.cloud9   # put back one app
```

If something goes badly wrong and the TV is unusable, a factory reset (Settings →
Device & Software → Reset to Factory Defaults) brings back every app.

## Customising the list

* Active lines in `packages.txt` are disabled.
* Lines starting with `#-` are **optional**: the preloaded third-party apps
  on this TV (DAZN, NBC, NASA, YouTube TV), and packages seen on other Fire TV
  models but not checked on this one. Remove the `#-` to include one.
* `debloat.sh` has a built-in protected list (launcher, settings, voice remote,
  keyboard, setup, Appstore, system updates) that it refuses to disable even if
  you add them, because those leave the TV on a black screen or unable to update.

After a Fire OS update Amazon sometimes re-enables packages or adds new ones.
Run `./debloat.sh <ip> --list` to spot newcomers and `./debloat.sh <ip>` again
to re-apply the list.

## Later: a custom home screen

Disabling ads is step one. The longer-term plan is a home screen of our own,
along the lines of
[The Verge's vibe-coded TV OS](https://www.theverge.com/tech/1016116/vibe-coding-tv-os).
Fire OS won't let you replace `com.amazon.tv.launcher` outright, so that will
be a separate app sideloaded with `adb install`; how to make the Home button
open it is still to be worked out.

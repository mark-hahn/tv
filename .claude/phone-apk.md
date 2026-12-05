# Phone APK over wifi, no cable (`apps/android`)

How the remote's APK gets onto phones that are not on the laptop's cable
("deploy apk to all phones"). The phones stay on adb over tcp port 5555, and
hahnca.com finds them on the LAN and installs. hvac2 works the same way for
its app (`/root/dev/apps/hvac2/.claude/android.md`). Steps 2-4 run on
hahnca.com: scp a script file there and run it, because inline text in
`ssh '...'` breaks on quotes.

- The phones are known by serial (CLAUDE.md, Android deployment), never by
  address: DHCP moves them between deploys. The user says which phones each
  time; "all" is the three. The app is `com.hahnca.tvremote`.
- hahnca.com's adb logs in with the laptop's key
  (`/root/.android/wsl-adbkey`), which the phones already trust, so a phone
  asks nothing.

1. Build, from here: `cd apps/android && ./build-apk none`. `build-apk` has no
   build-only mode, and `none` is a serial no phone has: it builds (or finds
   the checksum unchanged), writes `.build-cache`, then ends with
   `Could not read the wifi address of none` and exit 1. That ending is the
   expected one; `BUILD FAILED` is a real failure. It leaves a `build-phase`
   file in the workspace root: delete it. The APK is on hahnca.com at the path
   in `.build-cache`
   (`/tmp/android-build/android/app/build/outputs/apk/release/app-release.apk`).
   If it is gone from there, delete `.build-cache` and build again.
2. The adb server must carry the key. When its environment
   (`/proc/<pid>/environ`) has no `ADB_VENDOR_KEYS` and `adb devices` lists
   nothing, `adb kill-server` and start it again with
   `ADB_VENDOR_KEYS=/root/.android/wsl-adbkey` (other projects start one
   without it).
3. Scan 192.168.1.1-254 for port 5555 (`nc -z -w3`, all at once). For each
   hit: ping it awake, `adb connect <ip>:5555`, read `ro.serialno` and
   `ro.product.model`, and go on only when the serial is one the user asked
   for. Skip anything else (192.168.1.47 answers `unauthorized` every time).
4. `adb -s <ip>:5555 install -r <apk>`, with a ping to the phone every 2 s
   while it runs, then `adb disconnect <ip>:5555`. Never `adb usb`: it takes
   the phone off tcp.
5. Report each phone as `Success` or not installed.

- Gotcha: a phone's wifi dozes. One that just answered the scan can give
  `No route to host` to `adb connect`: ping it a few times and try again.
- A phone missing from the scan has its adb off tcp: it rebooted, or
  `./build-apk <serial>` installed on it over the cable (that ends with
  `adb usb`). Put it on the cable and run `./adb-tcp [serial]` in the
  workspace root: it attaches the phone, switches it to tcp and checks that
  hahnca.com can connect.
- An install that fails on a signature mismatch needs
  `adb -s <ip>:5555 uninstall com.hahnca.tvremote` first, which wipes the
  app's settings on that phone.

# UnlockCam

An Android app that takes a front-camera photo **every time the phone is unlocked**:
- **Correct unlock** (PIN, pattern, password, fingerprint or face): photo labelled "Unlocked (correct)"
- **Wrong PIN / pattern / password**: photo labelled "WRONG password"

Photos stay inside the app. They don't show up in your Gallery and are never uploaded anywhere.

## Install it

Open **https://rajveersanghvi86-afk.github.io/UnlockCam/** on your Android phone and tap **Download APK**,
or download `UnlockCam.apk` from the [latest release](https://github.com/rajveersanghvi86-afk/UnlockCam/releases/latest).

The APK is built automatically by GitHub Actions (`.github/workflows/build-apk.yml`) every time code is pushed to `main`.

## Set it up (on the phone)

Open UnlockCam and tap the buttons in order:
1. **Allow camera + notifications**, then tap Allow.
2. **Turn on wrong-password detection**, then tap Activate.
3. **Start watching**. A small "UnlockCam is on" notification appears.

Test it: lock the phone, enter a wrong PIN once (at least 4 digits/dots), then unlock properly. Open UnlockCam to see both photos.

**Xiaomi / Redmi / POCO / Realme / Oppo / Vivo / OnePlus / Samsung:** go to Settings → Apps → UnlockCam → Battery and choose **Unrestricted / No restrictions**, and turn on **Autostart** if your phone has it. Otherwise the phone may stop the app after a while.

### Good to know
- After restarting the phone, open UnlockCam and tap **Start watching** again. Android doesn't let apps switch on the camera by themselves after a reboot.
- A green camera dot appears for about a second when a photo is taken. Android always shows it.
- Rapid wrong attempts produce about one photo per second.
- **Uninstalling:** tap "Turn off wrong-password detection" first, or Android won't let you uninstall. Uninstalling deletes the photos.

## How it works
- `CaptureService.kt`: a foreground service. It listens for `ACTION_USER_PRESENT` (the phone was just unlocked) and takes the photo with CameraX.
- `AdminReceiver.kt`: uses Android's Device Admin "watch login attempts" policy (the only one requested) to hear about wrong attempts through `onPasswordFailed`.
- `MainActivity.kt`: the setup buttons and the photo list.

## Build it yourself
Open the folder in Android Studio and press Run, or run `./gradlew assembleRelease`.
`app/unlockcam.keystore` is a throwaway signing key. It's included so every build installs as an update over the previous one.

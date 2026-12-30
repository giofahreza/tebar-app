# Content AI (Tebar client)

Android app for the Tebar REST API. Design: `../docs/tebar-mobile-design.md`.

It covers posting, the calendar, comments, direct messages, the media library, ideas, automations, short links, statistics and optional background notifications. Section 13 of the design says what is unverified.

Sign in by pasting a Tebar API key in the app, or through the browser with "Sign in with Tebar" (not yet tried against Tebar). No key is read from the build or the environment.

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk   # the build was verified with JDK 17
./gradlew :androidApp:assembleDebug             # APK in androidApp/build/outputs/apk/debug/
./gradlew :shared:testAndroidHostTest           # tests
```

Application id `us.qif.contentai.tebar`, so it installs next to Content AI. Minimum Android 9 (API 28).

For a release APK signed with your own key, set `TEBAR_KEYSTORE_BASE64` (a PKCS12 keystore with the key alias `tebar`, base64 encoded) and `TEBAR_KEYSTORE_PASSWORD`, then run `./gradlew :androidApp:assembleRelease`. Keep a copy of the key: Android only updates an installed app with an APK signed by the same one.

A debug build can point at a local test server: `-PtebarBaseUrl=http://10.0.2.2:8899`.

# Content AI (Tebar client)

Android app for the Tebar REST API. Design: `../docs/tebar-mobile-design.md`.

Includes version 1 and phases 2–4 of the design; section 14 there lists the limits.

Sign in by pasting a Tebar API key in the app, or with "Sign in with Tebar" (OAuth). No key is read from the build or the environment.

```sh
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk   # the build was verified with JDK 17
./gradlew :androidApp:assembleDebug             # APK in androidApp/build/outputs/apk/debug/
./gradlew :shared:testAndroidHostTest           # tests
```

Application id `us.qif.contentai.tebar`, so it installs next to Content AI. Minimum Android 9 (API 28).

A debug build can point at a local test server: `-PtebarBaseUrl=http://10.0.2.2:8899`.

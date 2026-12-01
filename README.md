# DS3870 RSVP Reader - Android companion

Java Android MVP for the phone side of the RSVP reader demo.

- Import a plain-text story into app-private storage for offline use.
- Set and persist pace (100-700 WPM in 25-WPM steps), focus-letter color, and companion outfit.
- Scan nearby BLE devices, select one, connect over GATT, and discover services.

## Firmware integration still required

This project started without Android source or a BLE protocol. The app reports discovery and connection honestly; it does not claim book/profile upload or completion sync. Agree with the firmware owner on service and characteristic UUIDs, transfer framing/chunk size, acknowledgements, and session/completion payload, then add GATT writes/notifications and persist acknowledged sessions.

## Build

Open this directory in Android Studio and sync Gradle. The project targets Android 8.0+ (API 26) and uses Java 17, Gradle 8.7, and Android SDK 35. BLE permissions are requested at runtime.

A debug APK is produced at `app/build/outputs/apk/debug/app-debug.apk`.
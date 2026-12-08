# Guidance for coding agents

These instructions apply throughout this repository. Read `README.md` before
changing code; it contains the board settings, BLE interface, and manual tests.

## Project and current baseline

This is a beginner's ESP32-S3 and Android course project. The first milestone
is complete: the custom Android app connected over BLE and physically toggled
the onboard RGB LED on a BLU G50 Plus running Android 10. Preserve this working
behavior when adding features. Read any new assignment requirements before
choosing the next feature; if no objective is given, ask what to work on next.

- `firmware/LedCheck/`: standalone diagnostic that alternates dim red and off.
- `firmware/BleLed/`: Arduino firmware advertising as `DS3870 LED`.
- `android/app/`: native Java Android LED demo.
- `firmware/RsvpDemo/` and `android/rsvp/`: matched RSVP reader firmware
  and native Java demo app. The user verified BLE connection, file upload,
  and on-screen playback before the palette and orientation adjustments.
- `README.md`: setup, build, upload, and physical verification instructions.

## Working with the user

- Explain steps in plain language and work in small, reviewable increments.
- State which actions you can perform and which require the user's PC, board,
  or phone. Do useful independent work before asking a blocking question.
- Inspect the current branch, HEAD, working tree, and available tools first.
  Use `Dev` for shared development. Use the assigned member branch for
  individual work. Check the active branch and preserve existing user work.
- Preserve existing changes and stage only the files you changed for the task.
- Commit and push your own work automatically to the GitHub branch used for
  the task, without waiting for a separate request. Commit at each coherent,
  verified checkpoint and push it promptly so other agents can see current
  progress. Before handing off, verify that the remote branch contains your
  latest commit and report any push failure.
- Use a descriptive commit subject that names the change. Add a commit body
  with the reason for the change, the checks you ran, and any known remaining
  work when that context would help the next agent.
- Get explicit user authorization before merging branches or publishing an
  environment.
- Never request secret values in chat or write credentials into the repository.
- Cloud tasks already have an isolated workspace. Use the existing checkout;
  do not create a Git worktree unless requested.

## Hardware and BLE contract

- Board: ESP32-S3 with 16 MB quad flash, 8 MB embedded PSRAM, and native USB
  Serial/JTAG; Arduino profile `ESP32S3 Dev Module`.
- The onboard addressable RGB LED was physically confirmed on GPIO 48.
  Use the Arduino-ESP32 `rgbLedWrite` API; ordinary `digitalWrite` does not
  implement the NeoPixel protocol. Keep the default red brightness dim (16).
- Service UUID: `ac4a9f3c-6c4a-4f33-aaae-b650f17d6390`.
- LED characteristic UUID: `ac4a9f3c-6c4a-4f33-aaae-b650f17d6391`.
- LED state is one raw byte. `0x00` is off, `0x01` red, `0x02` green, and
  `0x03` blue. The characteristic supports reads and writes with response.
- Keep firmware and Android definitions consistent. Update both sides and the
  README together for an intentional protocol change.
- Preserve Android 10 (API 29) support and permission handling for both Android
  10/11 and Android 12+. Do not introduce a framework migration or dependency
  upgrade merely to implement a small feature.

## RSVP demo contract

- The reader advertises as `DS3870 Reader`. Keep its file transfer protocol in
  `README.md`, `RsvpDemo.ino`, and `BookUpload.java` in sync. The demo verifies
  length and checksum before accepting the uploaded file. Keep it paused until
  the user presses Play.
- The demo accepts short ASCII text up to 128 KiB and plays it from PSRAM.
  It saves one book in the existing FFat partition and checkpoints position
  and profile in Preferences. A saved book starts paused after reset.
  If storage cannot mount, the current upload works in memory only.
  The joystick can stay disconnected for this demo.
- `firmware/RsvpDemo/DisplayPins.h` records the confirmed ST7789 wiring and
  panel settings. Keep the white-on-black palette, dim gray context, and
  phone-selected focus letter when changing the renderer.

## Preferred RSVP software stack

These are preferences for the RSVP product. Existing LED demo build and
validation instructions below apply to the verified firmware and Java app.
Confirm course requirements before selecting hosting or accounts.

- **Embedded firmware.** Use Arduino C++ and Arduino CLI with Arduino-ESP32 core 3.3.13. Keep playback and sync separate from input, display, and storage. Prefer LittleFS for books and queued records and Preferences for small settings. Select a compatible partition layout before adopting LittleFS.
- **Mobile companion.** Use Flutter and Dart for the new app, flutter_reactive_ble for BLE, sqflite for local data and pending sync, and flutter_local_notifications for optional reminders. Validate Android 10 first and test iOS separately when Mac and Xcode access is available. Keep the verified Java BLE app as a reference.
- **Web dashboard.** Use React, TypeScript, and Vite, with Recharts for charts. Prefer GitHub Pages for the frontend if course requirements allow.
- **Shared backend.** Use Supabase Postgres and Auth with SQL migrations and Row Level Security, subject to course requirements. Limit private records to their owners and expose only opted-in leaderboard data.
- **Wireless transfer and sync.** Test chunked BLE with a representative plain-text book before committing to the transport. Verify byte count and checksum before saving. The reader assigns stable record IDs, the phone saves records locally before acknowledging them, and Postgres enforces uniqueness on retries.
- **Rewards and repository.** Keep one versioned reward catalog and rule set. Prefer evaluating rewards on the phone for an offline recap and syncing earned reward IDs for the web to display. Keep firmware, mobile, web, and database migrations in the same repository.

## RSVP storage and handoff direction

- Keep the companion, its bookshelf, and its reading corner in the phone app.
  Keep companion artwork, outfits, and dialogue off the ESP32 to save space.
  The Android reading room shows one spine per locally synced finished book
  and uses the existing web artwork. Preserve the readable list of finished
  books, reduced-motion setting, and the Android animation preference.
- Keep device storage focused on reading and handoff. Budget separately for
  book files, resume settings, and queued progress. Measure the available
  filesystem space under the actual partition layout before choosing limits.
  The demo's 128 KiB upload limit is independent of usable filesystem capacity.
  Read the actual capacity over USB serial before planning additional quotas.
- The phone can request measured persistent storage from the reader over BLE
  and shows when it last checked. The protocol is in the README. Keep the
  planned pre-upload free-space check separate from the 128 KiB transfer cap.
- Plan a bounded pending handoff file and an XP bar. The device must enforce
  a maximum serialized file size independently of XP. When the bar is full,
  pause additional XP earning until sync while keeping reading and resume
  available. Clear only the acknowledged batch after the phone saves it
  durably, then start a new batch and reset the meter. Use stable batch IDs
  so retries cannot award rewards or add to stats twice. Decide which totals
  and completions to retain at capacity before implementing the cap.
- Make the ESP32 XP bar feel like a game HUD. Use a segmented meter, a bright
  accent, and a clear full state such as `Sync to level up`. Draw it with
  lightweight display primitives outside the RSVP text area. Avoid large
  assets and constant redraws during reading.
- The current XP implementation caps pending reward XP at 500, earned over
  15 active reading minutes at 1 XP per 1.8 seconds, in a 16-byte
  NVS record. The phone saves each sealed batch in SQLite before
  acknowledging it. Preserve retry safety and the versioned BLE format
  documented in the README. The reader also has a bounded completion queue
  and the Android app stores distinct finished uploads before acknowledging
  them. The phone groups new multipart imports into one finished book once
  every distinct part is finished. Multiple reading sessions and web sync
  remain open.

## Planned mobile experience

- Make imported books easy to pick from a persistent in-app library. Keep
  the last selection across launches and reserve the Android file picker for
  importing new books. The Java demo implements this for plain text.

- Keep account creation simple. Use clear field labels and errors, mask
  passwords by default, and provide a show or hide control. Avoid forcing
  a fixed format on free-form usernames and email addresses.
- The Java app converts DOCX, EPUB, PDF, and TXT on the phone, previews the
  converted text and size, and splits large imports at the reader's transfer
  limit. PDFBox handles embedded PDF text and bundled ML Kit handles
  image-only PDFs. Keep conversion and companion content off the reader.
- Gemini is an option for future opt-in OCR or difficult reading order.
  If implementing a cloud fallback, use an authenticated server endpoint,
  keep credentials server-side, and ask before sending the user's document.
  Preserve the local import and preview workflow.

## Accessibility requirements

- Target [WCAG 2.2 Level AA](https://www.w3.org/TR/WCAG22/) on the web. Use
  [WCAG2ICT](https://www.w3.org/TR/wcag2ict/) to apply relevant criteria to the
  mobile app and reader interfaces. Treat these as design and test targets.
  State what was tested before making any conformance claim.
- Build accessible defaults. Meet applicable text and control contrast
  requirements, label controls and status changes, and convey state with text
  or shape as well as color. Use clear focus and selection indicators, large
  touch targets, and plain-language error messages.
- **ESP32 reader.** Plan adjustable pace, font, size, spacing, and context
  intensity. Offer high-contrast palettes, a focus marker that works without
  color, optional context lines, and a manual or static reading mode. Preserve
  pause and position when changing a profile. Keep the XP meter legible with
  a text label and numeric progress, a static style, and a clear sync prompt.
  Avoid flashing and keep the meter out of the reading area. Make these controls
  available in the accessible phone app.
- **Mobile.** Support TalkBack and system text scaling, and validate VoiceOver
  when iOS is available. Keep playback, library, onboarding, document preview,
  and sync usable without gestures or color alone. Provide a plain-text
  reading view suitable for assistive technology and explore optional
  text-to-speech. Let readers reduce or disable bookworm motion and access its
  dialogue as text. Announce meaningful results without announcing every word
  or progress tick.
- **Web.** Use semantic controls, keyboard navigation, visible and unobscured
  focus, and responsive reflow at high zoom. Provide text or table equivalents
  for charts and rankings. Respect reduced-motion preferences, and make account
  forms usable with password managers and paste.
- For affected features, verify the main task with accessibility settings in
  use. Check the web with keyboard, screen reader, zoom, reduced motion, and
  contrast tests. Check the phone with TalkBack and large system text.
  Verify reader profiles, pause and resume, and XP legibility on the physical
  display. Record untested devices or paths in the handoff.

## Build and validation

The final reading-tools implementation is in `ReaderExtras.java` and
`ReaderStatus.java`. Keep the version-1 28-byte status characteristic `...63a8`,
control opcodes 6–9, and upload cancellation opcode 4 consistent with the README.
Word arrows and bookmark seeks pause playback. A reverse boundary is the start
of the book and must never enable Send next part or count as forward completion.
Bookmarks (200 maximum) and named profiles (30 maximum) are phone-local.
Timing preferences persist on the reader. Recaps are connection-local estimates;
durable XP and completions still use their existing acknowledged ledgers.
`scripts/test-reader-qol.ps1` checks page/word boundaries and status validation
using JDK 17 and a host C++ compiler. Physical observations remain separate.

Check tool availability in the current environment. Prior Windows tools were
installed in temporary folders and are not guaranteed to exist in a new session.
Use the README's configuration-path guidance when needed.

Firmware uses Arduino-ESP32 core `3.3.13`. From the repository root, use the
same board options for compilation and upload:

```sh
arduino-cli compile --fqbn 'esp32:esp32:esp32s3:FlashSize=16M,FlashMode=qio,PartitionScheme=app3M_fat9M_16MB,PSRAM=opi,USBMode=hwcdc,CDCOnBoot=cdc,UploadSpeed=115200' firmware/LedCheck
arduino-cli compile --fqbn 'esp32:esp32:esp32s3:FlashSize=16M,FlashMode=qio,PartitionScheme=app3M_fat9M_16MB,PSRAM=opi,USBMode=hwcdc,CDCOnBoot=cdc,UploadSpeed=115200' firmware/BleLed
```

The Android build uses JDK 17, Gradle 8.9, Android SDK Platform 35, and Android
Gradle Plugin 8.7.3. There is currently no Gradle wrapper. From the repository
root:

```sh
gradle -p android assembleDebug
```

For RSVP firmware, install the Adafruit ST7735 and ST7789 Library as shown in
the README and compile `firmware/RsvpDemo` with the same board options. For
the matching APK, run `gradle -p android :rsvp:assembleDebug`. After a relevant
change, reconnect, upload a short story, and confirm that playback starts and
the focus letter matches the phone swatch. Check the display orientation on
the board after a rotation change.

- Compile affected firmware sketches after firmware edits; build the APK after
  Android edits. For documentation-only changes, review the diff and run
  `git diff --check`; full builds are unnecessary.
- Keep generated APKs, build outputs, local SDK paths, tool installations,
  caches, and signing credentials out of version control.
- Do not assume cloud access to Windows USB devices, the board, or the phone.
  Check actual local device access before attempting an upload or installation.
- Recheck the serial port before every upload. COM3 and COM4 were observed
  previously but are not fixed assignments. Follow the README for BOOT/RESET
  recovery and remember that uploading `LedCheck` replaces the BLE firmware.
- A BLE scanner can isolate communication issues, but does not replace testing
  the custom Android app. Disconnect the scanner before connecting the app.
- For relevant changes, use the README's manual checks: connect, read state,
  toggle on/off, observe the LED, and disconnect/reconnect to confirm state.
- Report compilation, upload, physical LED behavior, BLE communication, and
  custom-app validation separately. Never treat a successful build or upload
  as proof of physical behavior. Mark hardware checks unverified until observed
  in the current test or explicitly confirmed by the user.

## Scope and documentation

Make focused changes. Keep the existing Arduino C++ and native Java structure
when working on the LED demo.
Keep the standalone LED diagnostic useful for isolating hardware issues. Update
the README when setup steps, board settings, protocol, or user-visible behavior
change. At handoff, state what changed, checks actually run, and any remaining
physical-device steps. Do not describe unrun checks as passing.

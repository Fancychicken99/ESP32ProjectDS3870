# ESP32ProjectDS3870
ESP 32 S3 project for DS3870

The first milestone is to connect from a custom Android app and toggle the
board's onboard RGB LED. The project uses Bluetooth Low Energy (BLE).

The first milestone was verified on a BLU G50 Plus running Android 10.
The custom app connected to the ESP32 over BLE and toggled the onboard RGB LED.

## Project layout

Use `Dev` for shared development across the reader, Android demos, and dashboard.

| Path | Contents |
| --- | --- |
| [firmware/](firmware/) | ESP32 RSVP reader, BLE LED demo, and standalone LED check |
| [android/](android/) | Java RSVP uploader and LED app. Use this Gradle project for the hardware demos. |
| [app/](app/) | Earlier standalone Java companion prototype with story import, preferences, and BLE discovery. It uses the root Gradle project and does not upload stories. |
| [web/](web/README.md) | Dashboard and account preview |
| [api/](api/README.md) | Reading sync and reader sign-in API |
| [database/](database/README.md) | MariaDB migrations |
| [docs/examples/](docs/examples/README.md) | Example sync records and API documentation |

The hardware build commands below target the Gradle project in `android/`.
To build the standalone companion, run `gradle -p . :app:assembleDebug` with
JDK 17 and Android SDK Platform 35. Its debug APK is in
`app/build/outputs/apk/debug/`.

## RSVP file upload demo

The demo pairs the `firmware/RsvpDemo` sketch with the **RSVP Reader**
app in `android/rsvp`. The app builds on the RSVP companion UI from GitHub
`main` at `442b404`. Its separate app ID lets it install alongside the
existing companion and LED apps.

Build the Android APK with `gradle -p android :rsvp:assembleDebug`. The
output is `android/rsvp/build/outputs/apk/debug/rsvp-debug.apk`. Compile the
reader with the ESP32-S3 settings below, substituting
`.\firmware\RsvpDemo` for `.\firmware\LedCheck`.

The display renderer uses Adafruit ST7789 and Adafruit GFX. Install them with
`arduino-cli lib install "Adafruit ST7735 and ST7789 Library"`.
`firmware/RsvpDemo/DisplayPins.h` configures the 2.4-inch 240 × 320 ST7789
panel in landscape. The display GND goes to ESP32 GND. VCC and BL both go to
3V3. SCL goes to GPIO 12, SDA goes to GPIO 11, RESET goes to GPIO 14, DC goes
to GPIO 9, and CS goes to GPIO 10. Playback also prints over USB serial at
115200 baud.

1. Upload the sketch and reset the board if it stays in download mode.
2. On the phone, open **RSVP Reader**, turn on Bluetooth, and allow the
   requested permissions. On Android 10 or 11, turn on Location for scanning.
3. Tap **Find nearby readers** and connect to **DS3870 Reader**.
4. In **Library**, use **Import a document** to convert a TXT, DOCX, PDF,
   or EPUB, or use **Choose from library** to select a saved book. Set the
   pace, focus color, font, and text size, then tap **Upload to reader**.
   A verified upload waits on **Book ready**. Tap **Play** to begin reading.
   The upload bar and percentage count bytes acknowledged over BLE. At 100%,
   wait for the verification message before using Play. A failed transfer
   keeps its last percentage visible beside the error.
   The ESP32 shows a small bookworm reading an open book, an upload
   percentage, and a verification state. The page-turn animation uses
   lightweight shapes with updates every 750 ms. Reading stays paused
   during transfer and the new book waits for Play after verification.
   Disconnecting during upload shows **Upload stopped**.
5. Check for white current-word text on a black background, one letter in the
   color shown by the selected phone swatch, and dim gray context on either
   side where space permits. Upload again to replay.

The project owner confirmed the 180-degree screen orientation on the physical
display on December 3, 2026.

The phone reader UI uses the same forest green, cream, sage, and gold retro
palette as the web dashboard. The focus letter color can be chosen with the
full color wheel or a quick swatch. The companion panel shows locally synced
finished-book counts, active reading time, XP, earned achievements, and outfits
that unlock as reading milestones are reached.

The reader plays from PSRAM and keeps one verified book in the existing
FFat partition. A replacement only becomes active after its flash copy
passes the checksum check. The firmware can initialize an entirely erased
filesystem partition. If storage cannot mount, uploads still play from
memory and the startup display and USB serial report the fallback.
The 128 KiB transfer limit and ASCII display still apply. The joystick can
remain disconnected.

After a reset, the saved book opens paused at the last checkpoint. Press
**Play** to continue. The reader checkpoints every 15 seconds during
playback and on Pause, Reverse, profile changes, and story boundaries.
An unexpected unplug can lose up to about 15 seconds of position.
After power-on, an unfinished saved book shows its latest recognized chapter
and approximate page until you press Play. While reading forward, a heading
starting with "Chapter" at the beginning of a line triggers a one-second
chapter reminder. Pause remains available during that reminder.

The bottom-right `~p current/total` indicator uses 250 whitespace-separated
words per approximate page. It describes the current uploaded part, and is
independent of an edition's printed or PDF page numbers. Chapter recognition
depends on headings surviving conversion and indexes up to 128 chapter
headings per part. Books with other heading styles still show approximate
pages. These indexes are rebuilt in RAM and do not enlarge the stored
progress record. Verify chapter reminders, pause during a reminder, reverse
playback across a chapter, and the saved-place reminder after reset.
To verify on the board, upload a story, pause on a word, reset the reader,
and check that the same word and profile return. Reconnect and tap **Play**.
USB serial at 115200 baud reports measured free and total filesystem bytes.
The phone can read the same persistent storage figures using **Check reader
storage** after connecting. It shows free and used space and when it last
checked. A missing readout on older firmware does not prevent book uploads.

Storage characteristic `ac4a9f3c-6c4a-4f33-aaae-b650f17d63a3` is read-only.
Its 10-byte response contains version `01`, a status byte, total bytes as a
little-endian uint32, and free bytes as a little-endian uint32. Status `00`
means storage did not mount, `01` means measured, and `02` means mounted but
measurement failed. The byte counts are zero for either failure state.

The phone library keeps imported copies and remembers the last selection
between launches. To check it, import two stories, close and reopen the app,
and switch between them using **Choose from library**. Reimporting the same
file contents should leave one entry. The app also brings a previously saved
story into the library when it upgrades from the single-book demo.

Select a saved book and tap **Read on phone** for a static, scrollable text
view that works offline. It uses Android's system text size and presents
long text to TalkBack in shorter sections. It leaves the current ESP32
playback session alone. To verify, turn on TalkBack and increase Android's
font size, then select a saved book, open the text, navigate through several
sections, and close it.

### Sync reading XP

The segmented display meter earns one pending XP every 1.8 seconds of active
playback, up to 500. An empty meter fills in 15 minutes of active reading.
Paused time and uploads earn no XP. Reading can continue when it says
**Sync to level up**, while further XP waits for a handoff.
The phone's **Sync reading XP** button saves the batch in its local ledger
before acknowledging it to the reader. Every 120 saved XP advances the
local level. Retrying a check-in will not award the same batch twice.
The level threshold remains 120 lifetime saved XP. The 500 XP meter is the
pending handoff capacity. Existing pending and sealed batches retain their
original point values after updating, so a partly filled meter can reach its
cap sooner than 15 minutes. Android accepts both earlier and new batches.
XP earned after the batch was sealed remains for the next check-in.
Session history and repeat-reading totals are separate from XP.

The reader persists the pending handoff in a fixed 16-byte NVS record.
Reading characteristic `ac4a9f3c-6c4a-4f33-aaae-b650f17d63a4` seals a batch
and returns 16 bytes. The version and status bytes precede the device ID
(uint64), batch sequence (uint32), and XP (uint16), all little-endian.
Version and successful status are `01`. An XP amount of zero needs no
acknowledgment. Write version `01`, the device ID, and the sequence with
response to `ac4a9f3c-6c4a-4f33-aaae-b650f17d63a5`, then read its status.
`01` confirms acknowledgment, including retries. `04` means rejected.

To test with the group, play until the meter rises, pause, then sync from
the phone. Confirm the phone's XP increases and the reader's meter clears.
Sync again and verify the same points are only counted once.

### Sync finished books

When forward playback reaches the end, the reader records the uploaded
text's checksum, byte length, and active playback seconds. The phone lists
saved completions under **View finished books** after you tap **Sync finished
books**. Paused time is excluded. The reader checkpoints active time with the
resume position, so a sudden shutdown can lose time since the last checkpoint.

The ESP32 keeps up to eight records in a fixed 112-byte NVS queue. If it is full,
the reader tells you the latest completion was not saved. Playback remains
available. The phone saves records durably before acknowledging them and
counts each distinct uploaded text once. For a multipart document imported
with this version, **View finished books** shows one entry under the original
title after all its parts are complete. It adds their active reading times.
Reimport an older multipart document to group existing matching completion
records. A reread does not add another finished-book entry.

Read `ac4a9f3c-6c4a-4f33-aaae-b650f17d63a6` for a 14-byte record. It contains
version `01`, status (`00` unavailable, `01` record, `02` empty), then the
checksum, byte length, and active seconds as little-endian uint32 values.
Write version `01`, checksum, and byte length with response to
`ac4a9f3c-6c4a-4f33-aaae-b650f17d63a7`, then read its one-byte status
(`01` acknowledged, `04` rejected). Repeat until the queue is empty.

For the group test, finish one short upload, sync it, and verify its title
and active time in **View finished books**. Sync or finish the same upload
again and confirm the phone still shows one entry.
For a multipart document, finish and sync only its first part and verify the
whole book is absent. Finish and sync the remaining parts and verify it appears
once under the original title.

### Upload finished books to the website

Under **Check in**, use **Sign in and upload finished books** after syncing
the ESP32 records to the phone. Sign in with the same account you use on the
website. Each upload leaves the local bookshelf intact, so a failed upload
can be retried. The website counts each distinct book once.

The Auth0 **RSVP Android** Native app must allow the following callback URL:

```text
edu.tntech.ds3870.rsvpreaders.demo://dev-5c41oxgrvozdox1s.us.auth0.com/android/edu.tntech.ds3870.rsvpreaders.demo/callback
```

The app requests the `https://rsvp-reader-api.ds3870` API audience. The server
needs migration 006 and the finished-book upload endpoint before testing the
whole flow. Upload the same book twice and verify that the account’s website
bookshelf shows one spine for it.

### Bookworm’s reading room

Open **Bookworm’s reading room** from **Companion**. The shelf shows one
spine per finished book saved on this phone. Use the shelf controls when
there are more than 24 books, or open **Browse finished titles** for a text
list with reading times. The room also shows the phone’s synced XP and
current level. **Talk to Bookworm** cycles through spoiler-free dialogue.
The artwork is shared with the web dashboard and lives on the phone.

Use **Reduce room motion** for a still scene. The app also respects
Android’s disabled animation setting. Check that finishing a book and
syncing it adds exactly one spine, and that the shelf, titles, and dialogue
are usable with TalkBack and large system text.

### Document import

Conversion runs on the phone. Preview the extracted text and size before
saving it. The app reads DOCX body text, EPUB chapters in spine order, and PDF
text with PDFBox. If a PDF has no usable embedded text, bundled ML Kit Latin
OCR renders and reads its pages on the phone. Check the preview carefully for
complex page layouts, mixed text-and-scan PDFs, and low-quality scans.
Protected files are unsupported.

The app normalizes the extracted text to the reader's ASCII font repertoire.
Common accented Latin letters and smart punctuation are simplified. Other
unsupported characters display as question marks. Documents that exceed the
128 KiB reader transfer limit are saved as numbered parts, which you select
and upload individually. Imports are limited to 24 MiB source documents,
2 MiB extracted text, and 100 pages for OCR.

For a physical test, import one DOCX, one text PDF, one scanned PDF, and one
EPUB with two chapters. Check the preview and chapter order, save to the
library, and upload a part to the reader. For a scan, try again with internet
access off and Bluetooth on to verify the bundled OCR path.

### Demo BLE upload protocol

Service `ac4a9f3c-6c4a-4f33-aaae-b650f17d63a0` exposes characteristic
`ac4a9f3c-6c4a-4f33-aaae-b650f17d63a1` for reads and writes with response.
Each write begins with an opcode. Send `01` followed by the length as a
little-endian uint32, FNV-1a checksum as a little-endian uint32, pace as a
little-endian uint16, and red, green, blue bytes. Send one or more `02`
packets with 1–19 file bytes each. Finish with `03`, then read the
characteristic. A single byte `03` confirms acceptance. `04` means the
reader rejected the transfer. An incomplete transfer leaves the playing book
available.

### Live playback and display controls

Use characteristic ac4a9f3c-6c4a-4f33-aaae-b650f17d63a2 on the same service.
Send one GATT write with response, then read the control characteristic.
Its single-byte status is 01 for a queued command or 04 for rejection.
Discovery of this characteristic distinguishes this firmware from the upload-only
version. A control command requires a verified book. A full queue rejects a
command so the phone can retry.

| Write bytes (hex opcodes) | Action |
| --- | --- |
| 01 | Play from the paused position in the current direction. At a story boundary, start again from the beginning and play forward. |
| 02 | Pause on the current word. |
| 04, font, size, WPM low, WPM high, red, green, blue | Apply the profile to the loaded book, including while paused. Pace is 100–700 WPM. |
| 05 | Toggle forward or reverse playback. Reverse shows the preceding word at each interval, with each word spelled normally. |

The Java demo keeps **Play**, **Pause**, and **Reverse** together in a large
playback panel near the top of the screen for easier use during a reading
session. Play resumes from the current word, or starts the story from the
beginning after either story boundary.
While playing, Reverse takes effect at the next word. While paused, it changes
the direction for the next Play. Playback stops at either end of the story.
A new upload waits for Play, with forward direction selected. Test with
`one two three four five six` at 100 WPM and switch directions after a few words.

Font IDs are 00 Arimo (Arial equivalent), 01 Gelasio (Georgia equivalent),
02 Tinos (Times New Roman equivalent), 03 Open Sans, and 04 Roboto.
Size IDs are 00 small (14 px), 01 medium (20 px), and 02 large (26 px).
The reader doubles the active-word glyph scale, producing 28, 40, and 52 px
display sizes. Long words can shrink to fit while preserving the focus position.
Surrounding text can be beside the word, off, beside the word only when
paused, above and below, or above and below only when paused. Choose it
in the phone's Reading profile or the website's visual profile preview.
Tap **Apply profile to reader** to change a loaded book. Pausing and
resuming redraw the same word immediately with the selected context rule.
The reader saves the setting with the book and keeps its position.

The Java app saves these selections on the phone and sends font and size in
the 16-byte upload header when it discovers the control characteristic. With
upload-only firmware, it sends the original 14-byte header, which carries
pace and focus color. **Apply profile to reader** uses the control
characteristic to update a book already on the ESP32.
Nondefault context modes append one byte to the upload header (17 bytes)
and profile command (9 bytes). Values 0 through 4 follow the choices listed
above. The firmware still accepts 14/16-byte uploads and 8-byte profile
commands, which default to beside-word context. Nondefault modes require
the updated firmware. Context is stored in flag bits 2 through 4 of the
existing 32-byte resume record, preserving old saved books.

To verify on the display, upload a short story, pause on a word, choose a
different font, size, pace, and focus color, then tap **Apply profile to
reader**. Check that the paused word stays in place and uses the new styling.
Tap Play and check that reading continues at the new pace.

### Presentation reading tools

The Library keeps Choose, Import, and Upload visible. Expand **More reading
tools** for phone reading, next-part transfer, progress refresh, bookmarks, and
recaps. Upload messages, progress, connection guidance, and reader estimates
appear together at the bottom of the section. Cancel upload appears during
an active transfer. The playback dock remains available while scrolling.
Reader-dependent buttons appear after connection and capability discovery.
Playback and profile application require a loaded book on updated firmware;
bookmarks require a matching selected book, and next-part transfer requires
forward completion. Empty bookmark/library actions are hidden. Brief BLE
requests disable visible actions in place to avoid layout changes during polling.
The final compact layout keeps reader details, the profile editor, companion
outfits/achievements, and history/website sync in labeled expandable sections.
Current pace and the reading-room entry remain visible. **Saved profiles**
combines saving and choosing presets; **Apply profile to reader** applies
typography, color, context, countdown, and chapter timing together.

The Android playback dock includes **←** and **→**. Each arrow pauses and
moves exactly one word, keeping each word spelled normally. The arrows clamp
at the beginning and end. **Reverse** still changes continuous playback direction.
Playback uses compact symbols, ▶ for Play, Ⅱ for Pause, and ◀◀ for Reverse,
with full TalkBack labels so the five controls fit the phone's playback dock.
**Play countdown** and **Chapter reminder** independently offer Off or 1–3
seconds. Countdown defaults to three seconds and chapter reminders to one.
Apply them with **Apply profile to reader** inside **Edit reading profile**.
The phone also applies timing after a verified upload. The reader saves timing
in Preferences. Countdown and chapter banners earn no XP and Pause cancels them.

- **Connect to my reader** remembers the last connected Bluetooth address.
  Use nearby discovery again if that reader is unavailable.
- **Saved profiles → Choose a profile** offers Comfortable, Fast, and Context while
  paused. Save up to 30 named profiles locally on the phone, then apply the
  selected profile to the reader. Saving the same name replaces that preset.
- The library groups multipart imports and sorts parts numerically. Selecting
  a book moves its group to the top of the list on the next opening.
  **Send next part** becomes available after the selected part finishes on the
  reader. Finished-book records remain queued for the normal sync process.
- Upload progress includes elapsed time and an approximate remaining time,
  calculated from acknowledged bytes. **Cancel upload** stops before final
  verification and keeps the previous verified book, paused. A transfer already
  being verified must finish. Interrupted transfers can be retried from the start.
- Remaining reading time appears on the phone and reader using remaining words
  and selected WPM. These are estimates for the loaded part, excluding countdowns
  and chapter pauses. Page numbers approximate 250 words rather than print pages.
- **Save a bookmark** stores the current word with an optional note of up to
  200 characters. Select the same library part first. **Bookmarks → Go to word**
  verifies the reader's book checksum and length, then jumps and pauses. Up to
  200 bookmarks stay on this phone and can be deleted in the bookmark dialog.
- **Session recap** shows active reading time, net words advanced, approximate
  pages, and XP since connecting to this book. A recap also appears when the
  app observes completion. Reconnecting, replacing the book, or restarting its
  active-time counter starts a new recap baseline. Skipping words affects net
  progress, and this recap is separate from the durable XP and completion ledgers.

Reader status is polled every five seconds while the app is visible and idle.
Polling yields to uploads and other BLE requests. Local presets and bookmarks
do not require an account and are not currently synced to the website.

### Extended reader BLE controls

The existing control characteristic adds these commands. All multibyte values
are little-endian, and the existing queued/rejected response remains unchanged.

| Write bytes | Action |
| --- | --- |
| `06` | Previous word and pause |
| `07` | Next word and pause |
| `08`, uint32 checksum, uint32 book length, uint32 byte offset | Seek within the matching verified book and pause; offset must be less than length |
| `09`, countdown seconds, chapter seconds | Set both timings, each in the range 0–3 |

On the upload characteristic, a single byte `04` cancels an incomplete transfer.
Reading it afterward returns `05`. This upload opcode is separate from the
control characteristic's profile opcode. The phone waits for the outstanding
write response before sending cancellation.

Read characteristic `ac4a9f3c-6c4a-4f33-aaae-b650f17d63a8` for a versioned
28-byte reader status snapshot. This is read-only and does not seal an XP batch.

| Offset | Type | Meaning |
| --- | --- | --- |
| 0 | uint8 | Version, currently 1 |
| 1 | uint8 | Flags: loaded 1, playing 2, at boundary 4, reverse 8 |
| 2 | uint32 | Verified book checksum |
| 6 | uint32 | Book length in bytes |
| 10 | uint32 | Displayed word start byte offset |
| 14 | uint32 | Active reading seconds for this book |
| 18 | uint32 | Estimated remaining words, zero at a boundary |
| 22 | uint16 | Pending reward XP, 0–500 |
| 24 | uint8 | Play countdown seconds |
| 25 | uint8 | Chapter reminder seconds |
| 26 | uint16 | Current WPM |

The app rejects unsupported versions, invalid lengths and positions, out-of-range
WPM/XP, and unknown flag bits. A bookmark seek is checked against the current
book both when queued and when applied, preventing a stale bookmark from
seeking into a replacement upload.

### Final presentation checks

Build the Android RSVP app and reader firmware with the documented commands.
For host checks of word/page boundaries and status packet validation, run
`./scripts/test-reader-qol.ps1 -JdkHome <path-to-JDK-17>` with `g++` available.
These checks do not prove hardware behavior or accessibility conformance.

1. Connect the phone, refresh progress, and confirm storage reporting works.
2. Upload a short story. Confirm it stays paused, cancel a second transfer,
   and confirm the previous book remains available.
3. Press Play and confirm the countdown. Pause, use both arrows, resume,
   and toggle Reverse. Check word order on the physical screen.
4. Save a bookmark, move a few words, and return to it. Try a different book
   and confirm that the stale bookmark cannot move that book.
5. Save and recall a named profile. Verify focus color, font, context mode,
   countdown Off, and chapter reminder Off/1/3 seconds.
6. Finish a short multipart import, check the recap and Send next part,
   then sync XP and finished books twice to confirm retry safety.
7. Check TalkBack labels, large system text, and reduced motion on the phone;
   check website keyboard focus, zoom, and account sync with a real sign-in.
   Physical display observations and authenticated sync require those actual
   paths to be exercised before claiming they passed.

New uploads wait for **Play** before reading begins. The phone is the
playback controller and the reader uses no physical buttons or joystick.
Playback continues after a Bluetooth disconnect and can be controlled again
after reconnecting.

## Check the onboard LED

`firmware/LedCheck` is a standalone Arduino sketch. It uses the Arduino-ESP32
3.x core's `rgbLedWrite` function to alternate between dim red and off each
second. The red blink after upload and reset confirmed GPIO 48 on the project board.

From the repository root in PowerShell, with Arduino CLI available:

```powershell
arduino-cli core update-index --additional-urls https://espressif.github.io/arduino-esp32/package_esp32_index.json
arduino-cli core install esp32:esp32@3.3.13 --additional-urls https://espressif.github.io/arduino-esp32/package_esp32_index.json
arduino-cli board details --fqbn esp32:esp32:esp32s3
arduino-cli compile --fqbn esp32:esp32:esp32s3 .\firmware\LedCheck
arduino-cli board list
```

If using the CLI prepared in the Windows temporary folder, these commands use
its existing installation without changing the system PATH:

```powershell
$tools = Join-Path $env:TEMP 'esp32project-tools'
$cli = Join-Path $tools 'arduino-cli.exe'
$config = Join-Path $tools 'arduino-cli.yaml'
& $cli --config-file $config compile --fqbn esp32:esp32:esp32s3 .\firmware\LedCheck
& $cli --config-file $config board list
```

`esp32:esp32:esp32s3` selects **ESP32S3 Dev Module**. The compile command
above checks the sketch using the profile defaults and needs no connected board.
Espressif's `esptool flash-id` identified this board as an ESP32-S3 with 16 MB
quad flash, 8 MB embedded PSRAM, and native USB Serial/JTAG.

Connect the board with a USB data cable. In `arduino-cli board list`, compare
the ports before and after plugging it in to identify its COM port. In Arduino
IDE, the equivalent setup uses **Boards Manager** to install **esp32 by
Espressif Systems**, then the **Tools** menu to select **ESP32S3 Dev Module**,
its board options, and its port.

If the uploader cannot connect, hold **BOOT**, press and release **RESET**
(or **EN**), then release **BOOT**. Check the ports again. This board appeared
as COM3 while running and COM4 in download mode. Windows may assign different
port numbers after a reconnect.

Use the same settings for compilation and upload. For this board, select 16 MB
flash, QIO at 80 MHz, the 16 MB partition scheme with a 3 MB app slot, OPI PSRAM,
Hardware CDC and JTAG, USB CDC on boot, and upload speed 115200. Replace
`COM4` below with the current download-mode port. If using the temporary CLI
installation, substitute `& $cli --config-file $config` for `arduino-cli`.

```powershell
$board = 'esp32:esp32:esp32s3:FlashSize=16M,FlashMode=qio,PartitionScheme=app3M_fat9M_16MB,PSRAM=opi,USBMode=hwcdc,CDCOnBoot=cdc,UploadSpeed=115200'
$port = 'COM4'
arduino-cli compile --fqbn $board .\firmware\LedCheck
arduino-cli upload --port $port --fqbn $board .\firmware\LedCheck
```

After upload, press and release **RESET** with **BOOT** untouched if the sketch
doesn't start. The onboard RGB LED should alternate between dim red and off
once a second.

## Control the LED over BLE

Build and upload `.\firmware\BleLed` using the same commands and settings.
The LED starts off. The board advertises as **DS3870 LED**.

| BLE item | Value |
| --- | --- |
| Service UUID | `ac4a9f3c-6c4a-4f33-aaae-b650f17d6390` |
| LED state characteristic UUID | `ac4a9f3c-6c4a-4f33-aaae-b650f17d6391` |
| Read | One byte: `00` off, `01` red, `02` green, or `03` blue |
| Write with response | One raw hex byte: `00` off, `01` red, `02` green, or `03` blue |

To test from Android, turn on Bluetooth and use a BLE scanner such as Nordic
Semiconductor's nRF Connect for Mobile. Grant the requested Bluetooth
permissions, scan for **DS3870 LED**, and connect. Open the service and LED state
characteristic listed above. Write `01` in byte array or hex format using
**Write Request**. Watch for the LED to turn dim red, then read the characteristic
and check for `01`. Write `00` and check that the LED goes dark and the
characteristic reads `00`. Disconnect from the scanner before using the custom app.

## Build and test the custom Android app

The native Java app in `android` requires Android 10 or later and a phone that
supports BLE. Open that folder as a project in Android Studio, using JDK 17
and Android SDK Platform 35. Alternatively, with JDK 17, the SDK, and Gradle
8.9 available in PowerShell, run this from the repository root:

```powershell
gradle -p android assembleDebug
```

The APK is written to `android/app/build/outputs/apk/debug/app-debug.apk`.
Install it using Android Studio's **Run** button or use the following commands
with Android SDK Platform-Tools. For a USB install, enable USB debugging on
your phone, connect it with a data cable, and accept the prompt on the phone.

```powershell
adb devices
adb install -r .\android\app\build\outputs\apk\debug\app-debug.apk
```

You can also select **File transfer** on the phone, copy the APK to the
phone's **Download** folder in Windows File Explorer, then open the APK
from the phone's Files app. Android may ask you to allow that Files app
to install apps from this source. On the BLU G50 Plus, Files showed the APK
under **Applications**. Opening it there worked after Android scanned it.

1. Power the ESP32 with the BLE sketch running. Turn Bluetooth on and open
   **DS3870 LED** on the phone.
2. Tap **Connect**. On Android 12 or later, allow **Nearby Devices**. On
   Android 10 or 11, turn on **Location** and grant location access while
   using the app so Android allows BLE scanning. The app searches for the
   project service and reads the current LED state.
3. Tap **Red**, **Green**, and **Blue** in turn. Check that the onboard LED
   matches the app's reported color each time. Tap **Off** and check that it
   goes dark. Green and blue require the updated BLE sketch on the ESP32.
4. Disconnect and connect again to check that the app finds the board and
   shows the current state.

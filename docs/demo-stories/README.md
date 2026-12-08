# One-minute EyeQueue demo stories

Four original stories, one per supported format. Set the reading profile to
**200 WPM** for approximately one minute each. Countdown and chapter reminders
add a few seconds. These are original presentation fixtures, not sourced books.

| File | Words including title/headings | Reading time at 200 WPM |
| --- | ---: | ---: |
| 01-The-Lantern-Library.txt | 185 | 56 seconds |
| 02-The-Clockwork-Kite.docx | 192 | 58 seconds |
| 03-The-Last-Train-Home.epub | 198 | 59 seconds |
| 04-The-Garden-on-the-Roof.pdf | 191 | 57 seconds |

Each story has two chapter headings, simple ASCII text, and distinct content
so library deduplication keeps them separate. The PDF has embedded text and
demonstrates PDF extraction, not scanned-page OCR.

Copies are placed on the phone in **Internal storage → Download → EyeQueue-Demo**.
In RSVP Reader, import a document from this folder, review its text, save it,
connect the reader, and upload. The book waits for Play. Once imported, use
Choose from library instead of importing again.

Recreate the files with `python scripts/create-demo-stories.py`, using an
environment with `python-docx` and `reportlab` installed.

All four files were imported through the Android conversion preview and saved
to its library, with the word counts above verified from the saved text. The
phone profile was set to 200 WPM. No story was uploaded to the ESP32 during
this preparation. The one-page PDF was rendered and visually checked. DOCX
package structure and Android extraction were checked; Word pagination was
not rendered in this environment.

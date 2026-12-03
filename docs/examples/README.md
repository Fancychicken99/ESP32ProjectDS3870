# Reading sync example

Use [reading-sync.json](reading-sync.json) to try the same finished story in the reader, phone app, and dashboard. The field names and behavior below are proposed for team review.

## Record meaning

- `wordsReadThrough` is the number of words read through in the book. It starts at 0 and reaches `wordCount` after the final word finishes playing.
- `activeReadingSeconds` counts playback time. The example spans 150 seconds and includes 30 seconds paused, leaving 120 seconds of active reading.
- A completion links to the session in which the final word finishes playing. Timestamps are in UTC.

## Handoff check

1. The reader assigns stable session and completion IDs and keeps its records until the phone confirms it has saved them locally.
2. The phone saves the records, acknowledges receipt to the reader, and sends the records to the web data service when online. A retry reuses the original IDs.
3. The web data service confirms the records after saving them. Submitting the example twice should leave one session, one completion, one distinct book finished, and 120 seconds of active reading time.

The first dashboard can display this fixture locally. The book title is a placeholder for the team's demo story and its eventual 16-bit pixel-art spine.

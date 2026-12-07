# MariaDB reading sync

Apply [001_reading_sync.sql](migrations/001_reading_sync.sql) once to an empty development database. With the MariaDB client, connect to the development database and run `SOURCE database/migrations/001_reading_sync.sql;` from the repository root.

Every book, session, and completion belongs to an internal reader ID. The API will map a verified account to that ID and normalize incoming timestamps to UTC. The migration creates the storage tables. Authentication and the HTTP endpoint are separate work.

Session and completion IDs are unique per reader. The API still needs to handle retries in a transaction, comparing an existing record with the submitted data before acknowledging it. Follow the [sync contract](../docs/examples/reading-sync-api.md) for the first integration check.

## Friends and leaderboard

Apply any pending migrations in numeric order. The social features use the existing internal reader IDs.

- [003_reader_usernames.sql](migrations/003_reader_usernames.sql) reserves one case-insensitively unique username per reader.
- [004_reader_friendships.sql](migrations/004_reader_friendships.sql) stores one row per pair of readers, with their IDs in ascending order. A null `accepted_at` means the request is pending. The API should allow only the recipient to accept it. Mutual friends are the intersection of the two readers' accepted friendships.
- [005_leaderboard_opt_ins.sql](migrations/005_leaderboard_opt_ins.sql) records explicit participation. Insert a reader's row when they opt in and remove it when they opt out. Missing rows are private by default.

Calculate books completed from distinct completed book IDs, and longest session from the maximum active reading seconds for a session. Calculate streaks from consecutive reading dates using a consistent time zone rule. The authenticated API must implement those calculations and access checks before the public site uses these tables.

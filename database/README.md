# MariaDB reading sync

Apply [001_reading_sync.sql](migrations/001_reading_sync.sql) once to an empty development database. With the MariaDB client, connect to the development database and run `SOURCE database/migrations/001_reading_sync.sql;` from the repository root.

Every book, session, and completion belongs to an internal reader ID. The API will map a verified account to that ID and normalize incoming timestamps to UTC. The migration creates the storage tables. Authentication and the HTTP endpoint are separate work.

Session and completion IDs are unique per reader. The API still needs to handle retries in a transaction, comparing an existing record with the submitted data before acknowledging it. Follow the [sync contract](../docs/examples/reading-sync-api.md) for the first integration check.

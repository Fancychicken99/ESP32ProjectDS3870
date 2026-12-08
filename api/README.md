# Local reading sync API

Use this endpoint with the local MariaDB development database. The server binds to loopback. The local demo uses a development token mapped to one reader.

## Set up MariaDB

In the existing MariaDB admin terminal, run the following once. Replace the example password with a unique development password.

```sql
USE rsvp_reader_dev;
CREATE USER 'rsvp_api'@'127.0.0.1' IDENTIFIED BY 'replace-with-your-local-password';
GRANT SELECT ON rsvp_reader_dev.* TO 'rsvp_api'@'127.0.0.1';
GRANT INSERT ON rsvp_reader_dev.reading_books TO 'rsvp_api'@'127.0.0.1';
GRANT INSERT ON rsvp_reader_dev.reading_sessions TO 'rsvp_api'@'127.0.0.1';
GRANT INSERT ON rsvp_reader_dev.reading_completions TO 'rsvp_api'@'127.0.0.1';
INSERT INTO readers () VALUES ();
SELECT LAST_INSERT_ID() AS dev_reader_id;
```

In a second VS Code terminal at the repo root, run `Copy-Item api/.env.example api/.env`. Open `api/.env` and enter the database password and reader ID. For `DEV_TOKEN`, generate a random value locally with `[guid]::NewGuid().ToString("N")`. Keep `api/.env` local.

Run the API with Node.js and pnpm from the repo root:

```powershell
pnpm.cmd --dir api install --frozen-lockfile
pnpm.cmd --dir api dev
```

## Try the same sync twice

From the repo root in another PowerShell terminal, load the local token and send the same sample twice.

```powershell
$token = ((Get-Content api/.env | Where-Object { $_ -like 'DEV_TOKEN=*' }) -split '=', 2)[1]
$request = @{
    Uri = 'http://127.0.0.1:8787/api/v1/reading-sync'
    Method = 'Post'
    Headers = @{ Authorization = "Bearer $token" }
    ContentType = 'application/json'
    Body = Get-Content docs/examples/reading-sync.json -Raw
}
Invoke-RestMethod @request
Invoke-RestMethod @request
```

Both responses should say `saved` and return the same IDs. In MariaDB, substitute your development reader ID for `1` and compare the results with the expected totals of one session, one book, and 120 seconds.

```sql
SET @reader = 1;
SELECT COUNT(*) AS sessions, SUM(active_reading_seconds) AS active_seconds
FROM reading_sessions WHERE reader_id = @reader;
SELECT COUNT(DISTINCT book_id) AS finished_books
FROM reading_completions WHERE reader_id = @reader;
```

## Connect shared sign-in

The website and Android app need to obtain tokens from the same identity provider for the same API audience. The API verifies RS256 JWTs against the provider's public signing keys and maps the verified issuer and subject to a MariaDB reader ID. Both reading submissions and totals use that ID.

1. Apply `database/migrations/002_reader_identities.sql` after the first migration.
2. Set `AUTH_MODE=oidc`, `OIDC_ISSUER`, `OIDC_AUDIENCE`, and `OIDC_JWKS_URL` in the API environment using the selected provider's values. Set `NODE_ENV=production` on the deployed API so it rejects development auth.
3. To onboard a test account, create a row in `readers` if needed and have a database administrator insert its verified issuer, subject, and internal reader ID into `reader_identities`. Reuse the same mapping on both clients. The API returns 403 for a valid account that has no mapping.
4. Send the token as `Authorization: Bearer <token>`. Use `GET /api/v1/reading-totals` to check each account's totals.

The current browser preview uses the local development token through Vite. The website sign-in screen and Android sign-in still need to be wired to the chosen provider.

## Accept finished books from Android

Apply migration `006_phone_finished_books.sql` before starting this API
version. Give the API database user `SELECT`, `INSERT`, and column-level
`UPDATE (book_id)` on `phone_finished_books` for the idempotent write.
Android sends the API access token to `POST /api/v1/finished-books`. See the
[finished-book payload and acknowledgement](../docs/examples/reading-sync-api.md#finished-books-from-the-android-companion).

## Production deployment

The team site is `https://eyequeue.duckdns.org`, on Compute Engine VM
`rsvp32` in `us-central1-c`, project number `149904001635`.
Nginx serves `/var/www/html` and forwards API requests to the
`rsvp-api.service` systemd service in `/srv/rsvp/api`.
The root-only `/etc/rsvp-api.env` contains the runtime configuration.
MariaDB uses the `rsvp_reader_prod` schema, selected with `DB_NAME`.
Both Node and MariaDB listen on loopback.

The service verifies Auth0 tokens with `AUTH_MODE=oidc`,
`OIDC_ISSUER`, `OIDC_AUDIENCE`, and `OIDC_JWKS_URL`.
`OIDC_AUTO_PROVISION=true` creates a reader for a newly authenticated account.
Grant the service INSERT on `readers` and `reader_identities` for this mode.
Community features also require INSERT on `reader_usernames`, INSERT and
UPDATE on `reader_friendships`, and INSERT and DELETE on
`leaderboard_opt_ins`.

The release migration preserved the earlier `reader_handoffs` table and
copied its records into `phone_finished_books`. Legacy `esp-` document
prefixes were removed and standalone IDs changed to `part-` to match the
current phone IDs. Existing records take precedence on duplicate imports.
Future updates must preserve these records and apply pending migrations only.

Backups of the preceding API, dashboard index, runtime environment, and SQL
data are in the root-only `/var/backups/rsvp-*` directories. Verify
`GET /healthz` returns `{"status":"ok"}` and protected API routes return
401 without a token after updates. Complete the signed-in phone-to-dashboard
retry check before treating the whole workflow as verified.

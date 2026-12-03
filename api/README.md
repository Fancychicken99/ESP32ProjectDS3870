# Local reading sync API

Use this endpoint with the local MariaDB development database. The server binds to loopback and uses a development token mapped to one reader. Website and Android sign-in are future work.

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

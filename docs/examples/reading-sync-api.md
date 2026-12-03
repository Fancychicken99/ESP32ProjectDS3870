# Reading sync API proposal

Android submits a reading batch to `POST /api/v1/reading-sync` over HTTPS. Use the [shared JSON example](reading-sync.json) as the request body for the first integration test. The phone signs in to the same RSVP account as the website and sends its access token in the `Authorization: Bearer <token>` header. The API determines the reader from the verified token.

## Successful submission

The API returns `200 OK` after MariaDB commits the batch. An identical retry returns the same acknowledgement:

```json
{
  "sessionId": "session-demo-001",
  "completionId": "completion-demo-001",
  "status": "saved"
}
```

The phone clears its web sync queue entry after it receives the acknowledgement and confirms the IDs match. On a network failure or server error, it retries with the original IDs. An expired token gets `401 Unauthorized`. The phone keeps the submission queued until it can sign in again.

## Validation and duplicate handling

- Validate that the session and completion refer to the submitted book and that the completion refers to the submitted session. Reject malformed records with `400 Bad Request`.
- Use MariaDB uniqueness constraints on `(reader_id, session_id)` and `(reader_id, completion_id)`. If a retry uses an existing ID with different session or completion data, return `409 Conflict` and roll back the batch.
- Save the book, session, and completion in one transaction. The dashboard counts distinct completed book IDs and sums active time across stored sessions for the signed-in reader.

## First integration check

Submit the same JSON twice with the same account. Both responses should acknowledge the same IDs. The dashboard should show one session, one completed book, and 120 seconds of active reading time. Sign in as a second account and verify that its dashboard does not show the first account's records.

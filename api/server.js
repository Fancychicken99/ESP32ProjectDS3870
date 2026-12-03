import { timingSafeEqual } from "node:crypto";
import { createServer } from "node:http";
import mariadb from "mariadb";

const { DB_USER, DB_PASSWORD, DEV_TOKEN, DEV_READER_ID } = process.env;
if (!DB_USER || !DB_PASSWORD || !DEV_TOKEN || DEV_TOKEN.length < 32 ||
    !/^[1-9][0-9]*$/.test(DEV_READER_ID ?? "")) {
  throw new Error("Set DB_USER, DB_PASSWORD, DEV_TOKEN (at least 32 characters), and DEV_READER_ID in api/.env.");
}

const pool = mariadb.createPool({
  host: "127.0.0.1",
  port: Number(process.env.DB_PORT ?? 3306),
  database: "rsvp_reader_dev",
  user: DB_USER,
  password: DB_PASSWORD,
  connectionLimit: 3,
});
const authorization = Buffer.from(`Bearer ${DEV_TOKEN}`);
const recordId = /^[A-Za-z0-9_-]{1,128}$/;
const uint = (value) => Number.isInteger(value) && value >= 0 && value <= 0xffffffff;

class RequestError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

function timestamp(value) {
  if (typeof value !== "string" ||
      !/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}(?:\.\d{1,3})?Z$/.test(value)) return null;
  const date = new Date(value);
  if (!Number.isFinite(date.getTime())) return null;
  const normalized = date.toISOString();
  if (normalized.slice(0, 19) !== value.slice(0, 19) || normalized.slice(0, 4) < "1000") return null;
  return normalized;
}

function validate(batch) {
  const { book, session, completion } = batch ?? {};
  const start = timestamp(session?.startedAt);
  const end = timestamp(session?.endedAt);
  const completed = timestamp(completion?.completedAt);
  if (!book || !session || !completion ||
      ![book.bookId, session.sessionId, completion.completionId]
        .every((id) => typeof id === "string" && recordId.test(id)) ||
      session.bookId !== book.bookId || completion.bookId !== book.bookId ||
      completion.sessionId !== session.sessionId ||
      typeof book.title !== "string" || !book.title.trim() || [...book.title].length > 255 ||
      !uint(book.wordCount) || book.wordCount === 0 ||
      !uint(session.wordsReadThrough) || session.wordsReadThrough !== book.wordCount ||
      !uint(session.activeReadingSeconds) || !start || !end || !completed ||
      end < start || completed < start || completed > end ||
      session.activeReadingSeconds * 1000 > Date.parse(end) - Date.parse(start)) {
    throw new RequestError(400, "Invalid book, session, or completion.");
  }

  const sqlDate = (value) => value.slice(0, -1).replace("T", " ");
  return {
    book: [DEV_READER_ID, book.bookId, book.title, book.wordCount],
    session: [DEV_READER_ID, session.sessionId, book.bookId, sqlDate(start), sqlDate(end),
      session.activeReadingSeconds, session.wordsReadThrough],
    completion: [DEV_READER_ID, completion.completionId, session.sessionId, book.bookId, sqlDate(completed)],
  };
}

async function readJson(request) {
  const chunks = [];
  let size = 0;
  for await (const chunk of request.iterator({ destroyOnReturn: false })) {
    size += chunk.length;
    if (size > 16 * 1024) throw new RequestError(413, "Reading batch exceeds 16 KiB.");
    chunks.push(chunk);
  }
  try {
    return JSON.parse(Buffer.concat(chunks).toString("utf8"));
  } catch {
    throw new RequestError(400, "Request body must be JSON.");
  }
}

async function saveRecord(connection, table, columns, values) {
  // Table and column names come only from the fixed definitions below.
  const [row] = await connection.query(
    `SELECT (${columns.slice(2).map((column) =>
      column === "title" ? "BINARY title = BINARY ?" : `${column} = ?`).join(" AND ")}) AS same_data
     FROM ${table} WHERE ${columns[0]} = ? AND ${columns[1]} = ?`,
    [...values.slice(2), ...values.slice(0, 2)],
  );
  if (row) {
    if (!row.same_data) throw new RequestError(409, "Record ID already has different data.");
    return;
  }
  await connection.query(
    `INSERT INTO ${table} (${columns.join(", ")}) VALUES (${values.map(() => "?").join(", ")})`,
    values,
  );
}

async function save(batch) {
  const rows = validate(batch);
  const connection = await pool.getConnection();
  try {
    await connection.beginTransaction();
    const [reader] = await connection.query(
      "SELECT reader_id FROM readers WHERE reader_id = ? FOR UPDATE", [DEV_READER_ID],
    );
    if (!reader) throw new Error("DEV_READER_ID does not exist in readers.");
    await saveRecord(connection, "reading_books",
      ["reader_id", "book_id", "title", "word_count"], rows.book);
    await saveRecord(connection, "reading_sessions",
      ["reader_id", "session_id", "book_id", "started_at", "ended_at",
        "active_reading_seconds", "words_read_through"], rows.session);
    await saveRecord(connection, "reading_completions",
      ["reader_id", "completion_id", "session_id", "book_id", "completed_at"], rows.completion);
    await connection.commit();
    return { sessionId: batch.session.sessionId, completionId: batch.completion.completionId, status: "saved" };
  } catch (error) {
    await connection.rollback();
    throw error;
  } finally {
    await connection.release();
  }
}

await pool.query("SELECT 1");
createServer(async (request, response) => {
  const send = (status, body) => {
    response.writeHead(status, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    response.end(JSON.stringify(body));
  };

  try {
    const isSync = request.method === "POST" && request.url === "/api/v1/reading-sync";
    const isTotals = request.method === "GET" && request.url === "/api/v1/reading-totals";
    if (!isSync && !isTotals) {
      throw new RequestError(404, "Endpoint not found.");
    }
    const supplied = Buffer.from(request.headers.authorization ?? "");
    if (supplied.length !== authorization.length || !timingSafeEqual(supplied, authorization)) {
      throw new RequestError(401, "A valid development token is required.");
    }
    if (isTotals) {
      const [totals] = await pool.query(
        `SELECT COUNT(*) AS sessions, COALESCE(SUM(active_reading_seconds), 0) AS active_seconds,
          (SELECT COUNT(DISTINCT book_id) FROM reading_completions WHERE reader_id = ?) AS finished_books
         FROM reading_sessions WHERE reader_id = ?`,
        [DEV_READER_ID, DEV_READER_ID],
      );
      send(200, {
        sessions: Number(totals.sessions),
        finishedBooks: Number(totals.finished_books),
        activeReadingSeconds: Number(totals.active_seconds),
      });
      return;
    }
    send(200, await save(await readJson(request)));
  } catch (error) {
    if (error instanceof RequestError) {
      if (error.status === 413) response.setHeader("Connection", "close");
      send(error.status, { error: error.message });
    } else {
      console.error(error.code ?? error.message);
      send(500, { error: "Reading records could not be saved." });
    }
  }
}).listen(8787, "127.0.0.1", () => {
  console.log("Reading sync API listening at http://127.0.0.1:8787");
});

import { createServer } from "node:http";
import mariadb from "mariadb";
import { createReaderResolver } from "./identity.js";
import { community } from "./community.js";

const { DB_USER, DB_PASSWORD } = process.env;
if (!DB_USER || !DB_PASSWORD) {
  throw new Error("Set DB_USER and DB_PASSWORD in api/.env.");
}

const pool = mariadb.createPool({
  host: process.env.DB_HOST ?? "127.0.0.1",
  port: Number(process.env.DB_PORT ?? 3306),
  database: process.env.DB_NAME ?? "rsvp_reader_dev",
  user: DB_USER,
  password: DB_PASSWORD,
  connectionLimit: 3,
  timezone: "+00:00",
});
const resolveReader = createReaderResolver(pool);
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

function validate(batch, readerId) {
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
    book: [readerId, book.bookId, book.title, book.wordCount],
    session: [readerId, session.sessionId, book.bookId, sqlDate(start), sqlDate(end),
      session.activeReadingSeconds, session.wordsReadThrough],
    completion: [readerId, completion.completionId, session.sessionId, book.bookId, sqlDate(completed)],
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

async function save(batch, readerId) {
  const rows = validate(batch, readerId);
  const connection = await pool.getConnection();
  try {
    await connection.beginTransaction();
    const [reader] = await connection.query(
      "SELECT reader_id FROM readers WHERE reader_id = ? FOR UPDATE", [readerId],
    );
    if (!reader) throw new Error("Authenticated reader does not exist in readers.");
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

async function saveFinishedBook(body, readerId) {
  const { bookId, title, activeReadingSeconds, receivedAt } = body ?? {};
  const received = timestamp(receivedAt);
  if (typeof bookId !== "string" || !recordId.test(bookId) ||
      typeof title !== "string" || !title.trim() || [...title].length > 255 ||
      !uint(activeReadingSeconds) || !received) {
    throw new RequestError(400, "Invalid finished book.");
  }

  // Preserve the first completion when the phone retries or rereads the book.
  await pool.query(
    `INSERT INTO phone_finished_books (reader_id, book_id, title, active_reading_seconds, received_at)
     VALUES (?, ?, ?, ?, ?) ON DUPLICATE KEY UPDATE book_id = VALUES(book_id)`,
    [readerId, bookId, title, activeReadingSeconds, received.slice(0, -1).replace("T", " ")],
  );
  return { bookId, status: "saved" };
}

await pool.query("SELECT 1");
createServer(async (request, response) => {
  const send = (status, body) => {
    response.writeHead(status, { "Content-Type": "application/json", "Cache-Control": "no-store" });
    response.end(JSON.stringify(body));
  };

  try {
    const url = new URL(request.url, "http://localhost");
    if (request.method === "GET" && url.pathname === "/healthz") {
      await pool.query("SELECT 1 FROM phone_finished_books LIMIT 1");
      send(200, { status: "ok" });
      return;
    }
    const isCommunity = (request.method === "GET" && ["/api/v1/friends", "/api/v1/leaderboard"].includes(url.pathname))
      || (request.method === "POST" && ["/api/v1/friends", "/api/v1/friends/username", "/api/v1/leaderboard"].includes(url.pathname));
    const isSync = request.method === "POST" && request.url === "/api/v1/reading-sync";
    const isFinishedBook = request.method === "POST" && request.url === "/api/v1/finished-books";
    const isTotals = request.method === "GET" && request.url === "/api/v1/reading-totals";
    if (!isSync && !isFinishedBook && !isTotals && !isCommunity) {
      throw new RequestError(404, "Endpoint not found.");
    }
    const { readerId, status } = await resolveReader(request.headers.authorization);
    if (status === 401) throw new RequestError(401, "A valid sign-in token is required.");
    if (status === 403) throw new RequestError(403, "This account is not linked to a reader.");
    if (isCommunity) {
      const body = request.method === "POST" ? await readJson(request) : null;
      send(200, await community(pool, readerId, url.pathname, request.method, url.searchParams, body, RequestError));
      return;
    }
    if (isTotals) {
      const [totals] = await pool.query(
        `SELECT COUNT(*) AS sessions, COALESCE(SUM(active_reading_seconds), 0) AS active_seconds,
          (SELECT COUNT(*) FROM (
            SELECT book_id FROM reading_completions WHERE reader_id = ?
            UNION
            SELECT book_id FROM phone_finished_books WHERE reader_id = ?
          ) AS completed) AS finished_books,
          (SELECT COALESCE(SUM(active_reading_seconds), 0) FROM phone_finished_books WHERE reader_id = ?) AS completed_seconds
         FROM reading_sessions WHERE reader_id = ?`,
        [readerId, readerId, readerId, readerId],
      );
      const recentHandoffs = await pool.query(
        `SELECT book_id AS id, title, active_reading_seconds AS activeReadingSeconds
         FROM phone_finished_books WHERE reader_id = ?
         ORDER BY received_at DESC, book_id DESC LIMIT 20`,
        [readerId],
      );
      send(200, {
        sessions: Number(totals.sessions),
        finishedBooks: Number(totals.finished_books),
        activeReadingSeconds: Number(totals.active_seconds),
        completedReadingSeconds: Number(totals.completed_seconds),
        recentHandoffs,
      });
      return;
    }
    if (isFinishedBook) {
      send(200, await saveFinishedBook(await readJson(request), readerId));
      return;
    }
    send(200, await save(await readJson(request), readerId));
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

const validUsername = /^[A-Za-z0-9][A-Za-z0-9_]{2,23}$/;
const acceptedFriends = `
  SELECT IF(reader_low_id = ?, reader_high_id, reader_low_id) AS friend_id
  FROM reader_friendships
  WHERE (reader_low_id = ? OR reader_high_id = ?) AND accepted_at IS NOT NULL`;

export async function community(pool, readerId, route, method, query, body, RequestError,
                                finishedSource = "phone_finished_books") {
  if (route === "/api/v1/leaderboard") {
    if (method === "POST") {
      if (typeof body?.optedIn !== "boolean") throw new RequestError(400, "Choose whether to join.");
      if (body.optedIn) {
        await pool.query("INSERT IGNORE INTO leaderboard_opt_ins (reader_id) VALUES (?)", [readerId]);
      } else {
        await pool.query("DELETE FROM leaderboard_opt_ins WHERE reader_id = ?", [readerId]);
      }
    }
    const finishedTable = finishedSource === "reader_handoffs" ? "reader_handoffs" : "phone_finished_books";
    const rows = await pool.query(`
      WITH ranked_readers AS (
        SELECT r.reader_id, n.username FROM leaderboard_opt_ins r JOIN reader_usernames n USING(reader_id)
      ), reading_dates AS (
        SELECT DISTINCT s.reader_id, DATE(s.started_at) AS reading_day
        FROM reading_sessions s JOIN ranked_readers r USING(reader_id)
        WHERE s.active_reading_seconds > 0 AND s.started_at < UTC_DATE() + INTERVAL 1 DAY
      ), runs AS (
        SELECT reader_id, reading_day,
          TO_DAYS(reading_day) - ROW_NUMBER() OVER (PARTITION BY reader_id ORDER BY reading_day) AS run_id
        FROM reading_dates
      ), streaks AS (
        SELECT reader_id, COUNT(*) AS streak FROM runs GROUP BY reader_id, run_id
        HAVING MAX(reading_day) >= UTC_DATE() - INTERVAL 1 DAY
      ), completed AS (
        SELECT reader_id, book_id FROM reading_completions
        UNION SELECT reader_id, book_id FROM ${finishedTable}
      )
      SELECT r.username, COALESCE(k.streak, 0) AS streak,
        (SELECT COUNT(*) FROM completed c WHERE c.reader_id = r.reader_id) AS books,
        (SELECT MAX(s.active_reading_seconds) FROM reading_sessions s WHERE s.reader_id = r.reader_id) AS longest
      FROM ranked_readers r LEFT JOIN streaks k USING(reader_id)`);
    const [profile] = await pool.query(
      `SELECT n.username, o.reader_id IS NOT NULL AS opted_in
       FROM reader_usernames n LEFT JOIN leaderboard_opt_ins o USING(reader_id) WHERE n.reader_id = ?`, [readerId]);
    return {
      profile: profile?.username ?? null,
      optedIn: Boolean(profile?.opted_in),
      entries: rows.map((row) => ({
        username: row.username, streak: Number(row.streak), books: Number(row.books),
        longestSeconds: row.longest === null ? null : Number(row.longest),
      })),
    };
  }

  if (method === "POST") {
    if (typeof body?.username !== "string" || !validUsername.test(body.username)) {
      throw new RequestError(400, "Enter a valid username.");
    }
    if (route === "/api/v1/friends/username") {
      try {
        await pool.query("INSERT INTO reader_usernames (username, reader_id) VALUES (?, ?)", [body.username, readerId]);
      } catch (error) {
        if (error.code === "ER_DUP_ENTRY") throw new RequestError(409, "That username is taken or you already have one.");
        throw error;
      }
    } else {
      const [target] = await pool.query("SELECT reader_id FROM reader_usernames WHERE username = ?", [body.username]);
      if (!target || String(target.reader_id) === String(readerId)) throw new RequestError(404, "Reader not found.");
      const targetId = String(target.reader_id);
      const pair = BigInt(readerId) < BigInt(targetId) ? [readerId, targetId] : [targetId, readerId];
      if (body.action === "request") {
        await pool.query(
          "INSERT IGNORE INTO reader_friendships (reader_low_id, reader_high_id, requested_by_reader_id) VALUES (?, ?, ?)",
          [...pair, readerId]);
      } else if (body.action === "accept") {
        const result = await pool.query(
          `UPDATE reader_friendships SET accepted_at = CURRENT_TIMESTAMP(6)
           WHERE reader_low_id = ? AND reader_high_id = ? AND requested_by_reader_id = ? AND accepted_at IS NULL`,
          [...pair, targetId]);
        if (!result.affectedRows) throw new RequestError(409, "There is no pending request from this reader.");
      } else {
        throw new RequestError(400, "Unknown friend action.");
      }
    }
  }

  const [profile] = await pool.query("SELECT username FROM reader_usernames WHERE reader_id = ?", [readerId]);
  const connections = await pool.query(
    `SELECT n.username, CASE WHEN f.accepted_at IS NOT NULL THEN 'friends'
      WHEN f.requested_by_reader_id = ? THEN 'pending' ELSE 'incoming' END AS status
     FROM reader_friendships f JOIN reader_usernames n
       ON n.reader_id = IF(f.reader_low_id = ?, f.reader_high_id, f.reader_low_id)
     WHERE f.reader_low_id = ? OR f.reader_high_id = ? ORDER BY n.username`,
    [readerId, readerId, readerId, readerId]);
  const search = query.get("username")?.trim().replace(/^@/, "") ?? "";
  let match = null;
  if (profile && validUsername.test(search)) {
    const [target] = await pool.query(
      "SELECT reader_id, username FROM reader_usernames WHERE username = ? AND reader_id <> ?", [search, readerId]);
    if (target) {
      const id = String(target.reader_id);
      const mutual = await pool.query(
        `SELECT n.username FROM (${acceptedFriends}) a JOIN (${acceptedFriends}) b USING(friend_id)
         JOIN reader_usernames n ON n.reader_id = a.friend_id ORDER BY n.username`,
        [readerId, readerId, readerId, id, id, id]);
      match = {
        username: target.username,
        mutual: mutual.map((friend) => friend.username),
        status: connections.find((connection) => connection.username === target.username)?.status ?? null,
      };
    }
  }
  return { profile: profile?.username ?? null, connections, match };
}

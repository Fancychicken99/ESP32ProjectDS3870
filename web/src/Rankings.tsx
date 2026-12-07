import { useEffect, useState } from "react";
import { readingApi } from "./account";

const metrics = { streak: "Reading streak", books: "Books completed", longestSeconds: "Longest session" };
type Metric = keyof typeof metrics;
type Entry = { username: string; streak: number; books: number; longestSeconds: number | null };
type Leaderboard = { profile: string | null; optedIn: boolean; entries: Entry[] };
const hours = new Intl.NumberFormat("en", { style: "unit", unit: "hour", maximumSignificantDigits: 3 });

export function Rankings({ signedIn }: { signedIn: boolean }) {
  const [metric, setMetric] = useState<Metric>("streak");
  const [data, setData] = useState<Leaderboard>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  useEffect(() => {
    if (!signedIn) return;
    const controller = new AbortController();
    readingApi<Leaderboard>("leaderboard", { signal: controller.signal }).then(setData).catch(() => {
      if (!controller.signal.aborted) setError("Could not load the leaderboard.");
    });
    return () => controller.abort();
  }, [signedIn]);

  async function optIn(value: boolean) {
    setBusy(true);
    setError("");
    try {
      setData(await readingApi<Leaderboard>("leaderboard", { method: "POST", body: JSON.stringify({ optedIn: value }) }));
    } catch {
      setError("Could not update leaderboard participation.");
    } finally {
      setBusy(false);
    }
  }

  const entries = (data?.entries ?? []).filter((entry) => entry[metric] !== null)
    .sort((a, b) => (b[metric] ?? 0) - (a[metric] ?? 0) || a.username.localeCompare(b.username));
  return (
    <section className="panel" aria-labelledby="rankings-title">
      <h2 id="rankings-title">Leaderboard</h2>
      <div className="rankings">
        {!signedIn && <p><a href="#account">Sign in</a> to view the leaderboard.</p>}
        {signedIn && !data && !error && <p>Loading rankings…</p>}
        {data && <>
          <div className="metrics" aria-label="Ranking metric" role="group">
            {(Object.keys(metrics) as Metric[]).map((key) => <button key={key}
              aria-pressed={metric === key} onClick={() => setMetric(key)}>{metrics[key]}</button>)}
          </div>
          {entries.length === 0 && <p>No ranked readers for this metric yet.</p>}
          <ol className="scores">{entries.map((reader, index) => (
            <li key={reader.username}>
              <span>{index + 1}</span><span>@{reader.username}</span>
              <strong>{metric === "longestSeconds" ? hours.format((reader.longestSeconds ?? 0) / 3600)
                : metric === "streak" ? `${reader.streak} ${reader.streak === 1 ? "day" : "days"}` : reader.books}</strong>
            </li>
          ))}</ol>
          {data.profile ? <label className="opt-in">Show me on the leaderboard
            <input type="checkbox" disabled={busy} checked={data.optedIn} onChange={(event) => void optIn(event.target.checked)} />
          </label> : <p><a href="#friends">Choose a username</a> to join the rankings.</p>}
        </>}
        {error && <p role="alert">{error}</p>}
      </div>
    </section>
  );
}

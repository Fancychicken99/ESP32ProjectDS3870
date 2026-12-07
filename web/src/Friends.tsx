import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { readingApi } from "./account";

type Status = "friends" | "incoming" | "pending";
type Connection = { username: string; status: Status };
type FriendView = {
  profile: string | null;
  connections: Connection[];
  match: { username: string; status: Status | null; mutual: string[] } | null;
};

export function Friends({ signedIn }: { signedIn: boolean }) {
  const [view, setView] = useState<FriendView>();
  const [username, setUsername] = useState("");
  const [searched, setSearched] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  useEffect(() => {
    if (!signedIn) return;
    const controller = new AbortController();
    readingApi<FriendView>("friends", { signal: controller.signal }).then(setView).catch(() => {
      if (!controller.signal.aborted) setError("Could not load your friends.");
    });
    return () => controller.abort();
  }, [signedIn]);

  async function update(path: string, payload?: object, search = false) {
    setBusy(true);
    setError("");
    try {
      setView(await readingApi<FriendView>(path, payload
        ? { method: "POST", body: JSON.stringify(payload) }
        : {}));
      setSearched(search);
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : "Friends are unavailable.");
    } finally {
      setBusy(false);
    }
  }

  function submit(event: FormEvent) {
    event.preventDefault();
    const handle = username.trim().replace(/^@/, "");
    if (!/^[A-Za-z0-9][A-Za-z0-9_]{2,23}$/.test(handle)) {
      setError("Enter a username with 3–24 letters, digits, or underscores, starting with a letter or digit.");
      return;
    }
    if (view?.profile) void update(`friends?username=${encodeURIComponent(handle)}`, undefined, true);
    else void update("friends/username", { username: handle }).then(() => setUsername(""));
  }

  const match = view?.match;
  return (
    <section className="panel" aria-labelledby="friends-title">
      <h2 id="friends-title">Friends</h2>
      <div className="friends">
        {!signedIn && <p><a href="#account">Sign in</a> to find friends by username.</p>}
        {signedIn && !view && !error && <p>Loading your friends…</p>}
        {signedIn && view && <>
          {view.profile && <p>Your username is @{view.profile}.</p>}
          <form className="friends-search" onSubmit={submit}>
            <label htmlFor="friend-username">{view.profile ? "Find a friend by username" : "Choose your username"}</label>
            <input id="friend-username" value={username} onChange={(event) => setUsername(event.target.value)}
              autoComplete="off" required maxLength={25} />
            <button disabled={busy}>{view.profile ? "Search" : "Save username"}</button>
          </form>
          {searched && !match && <p role="status">No account found for that username.</p>}
          {match && <div className="item">
            <strong>@{match.username}</strong>
            <p>{match.mutual.length ? `Mutual friends · ${match.mutual.map((name) => "@" + name).join(", ")}` : "No mutual friends"}</p>
            {match.status === "friends" && <span>Friends</span>}
            {match.status === "pending" && <span>Request sent</span>}
            {!match.status && <button disabled={busy} onClick={() => void update("friends", { username: match.username, action: "request" })}>Add friend</button>}
            {match.status === "incoming" && <button disabled={busy} onClick={() => void update("friends", { username: match.username, action: "accept" })}>Accept request</button>}
          </div>}
          {view.profile && <section aria-labelledby="connections-title">
            <h3 id="connections-title">Your friends and requests</h3>
            {view.connections.length === 0 && <p>No friends or requests yet.</p>}
            <ul className="friend-list">
              {view.connections.map((friend) => <li key={friend.username}>
                <strong>@{friend.username}</strong>
                {friend.status === "incoming"
                  ? <button disabled={busy} onClick={() => void update("friends", { username: friend.username, action: "accept" })}>Accept @{friend.username}</button>
                  : <span>{friend.status === "friends" ? "Friends" : "Request sent"}</span>}
              </li>)}
            </ul>
          </section>}
        </>}
        {error && <p role="alert">{error}</p>}
      </div>
    </section>
  );
}

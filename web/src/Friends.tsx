import { useEffect, useState } from "react";

const profiles = [
  { username: "maple", name: "Maple", friends: ["rowan", "juniper"] },
  { username: "juniper", name: "Juniper", friends: ["maple", "rowan"] },
  { username: "rowan", name: "Rowan", friends: ["maple", "juniper"] },
];

type Friendship = "friends" | "incoming" | "pending";
type Friendships = Partial<Record<string, Friendship>>;
const storageKey = "rsvp-demo-friendships";
const initialFriendships: Friendships = { rowan: "friends", juniper: "incoming" };

function loadFriendships(): Friendships {
  try {
    const saved = JSON.parse(localStorage.getItem(storageKey) ?? "null");
    if (!saved || typeof saved !== "object") return initialFriendships;

    const friendships: Friendships = {};
    for (const { username } of profiles) {
      const status = saved[username];
      if (status === "friends" || status === "incoming" || status === "pending") {
        friendships[username] = status;
      }
    }
    return friendships;
  } catch {
    return initialFriendships;
  }
}

export function Friends({ hidden }: { hidden: boolean }) {
  const [friendships, setFriendships] = useState(loadFriendships);
  const [username, setUsername] = useState("");
  const query = username.trim().replace(/^@/, "").toLowerCase();
  const matches = query ? profiles.filter((profile) => profile.username.includes(query)) : [];
  const friends = profiles.filter((profile) => friendships[profile.username] === "friends");
  const requests = profiles.filter((profile) => friendships[profile.username] === "incoming");

  useEffect(() => {
    localStorage.setItem(storageKey, JSON.stringify(friendships));
  }, [friendships]);

  function setFriendship(handle: string, status: Friendship) {
    setFriendships((current) => ({ ...current, [handle]: status }));
  }

  return (
    <section className="panel" aria-labelledby="friends-title" hidden={hidden}>
      <h2 id="friends-title">Friends</h2>
      <div className="friends">
        <p className="sample">Demo profiles · Requests are saved in this browser.</p>
        <div className="friends-search" role="search">
          <label htmlFor="friend-username">Find a friend by username</label>
          <input id="friend-username" type="search" placeholder="@maple" value={username}
            onChange={(event) => setUsername(event.target.value)} />
        </div>
        <div aria-live="polite">
          {query && matches.length === 0 && <p>No matching demo accounts.</p>}
          {matches.length > 0 && (
            <ul className="friend-list" aria-label="Matching accounts">
              {matches.map((profile) => {
                const status = friendships[profile.username];
                const mutual = friends.filter((friend) => profile.friends.includes(friend.username));
                return (
                  <li key={profile.username}>
                    <div>
                      <strong>{profile.name}</strong> <span>@{profile.username}</span>
                      <p>{mutual.length ? `Mutual friends · ${mutual.map((friend) => friend.name).join(", ")}` : "No mutual friends"}</p>
                    </div>
                    {status === "friends" && <span>Friends</span>}
                    {status === "pending" && <span>Request sent</span>}
                    {status === "incoming" && (
                      <button type="button" onClick={() => setFriendship(profile.username, "friends")}>Accept</button>
                    )}
                    {!status && (
                      <button type="button" onClick={() => setFriendship(profile.username, "pending")}>Add friend</button>
                    )}
                  </li>
                );
              })}
            </ul>
          )}
        </div>
        {requests.length > 0 && (
          <section aria-labelledby="friend-requests-title">
            <h3 id="friend-requests-title">Friend requests</h3>
            <ul className="friend-list">
              {requests.map(({ name, username: handle }) => (
                <li key={handle}>
                  <div><strong>{name}</strong> <span>@{handle}</span></div>
                  <button type="button" onClick={() => setFriendship(handle, "friends")}>Accept {name}</button>
                </li>
              ))}
            </ul>
          </section>
        )}
        <section aria-labelledby="your-friends-title">
          <h3 id="your-friends-title">Your friends</h3>
          <ul className="friend-list">
            {friends.map(({ name, username: handle }) => (
              <li key={handle}><div><strong>{name}</strong> <span>@{handle}</span></div></li>
            ))}
          </ul>
        </section>
      </div>
    </section>
  );
}

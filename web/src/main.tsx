import { useEffect, useState } from "react";
import { createRoot } from "react-dom/client";
import sample from "../../docs/examples/reading-sync.json";
import { Friends } from "./Friends";
import "./styles.css";

const palette: Record<string, string> = {
  x: "#101329", h: "#8e5037", H: "#c58351", s: "#f0bb83",
  w: "#f5e4bb", d: "#304268", g: "#e9ae53", t: "#2c7777",
  T: "#62b8a5", b: "#52332d",
};

const wormColors = {
  Moss: { swatch: "#91bf5e", position: "0%" },
  Peach: { swatch: "#ec927a", position: "50%" },
  Lavender: { swatch: "#b49ae6", position: "100%" },
};
type WormColor = keyof typeof wormColors;

function loadWormColor(): WormColor {
  const saved = localStorage.getItem("rsvp-worm-color");
  return saved === "Peach" || saved === "Lavender" ? saved : "Moss";
}

const lantern = [
  "...gg...",
  "..g..g..",
  "..xxxx..",
  ".xgwwgx.",
  ".xgwwgx.",
  ".xgssgx.",
  "..xxxx..",
  "........",
];

function Sprite({ rows, label, colors = palette }: {
  rows: string[]; label: string; colors?: Record<string, string>;
}) {
  return (
    <span className="sprite" role="img" aria-label={label}
      style={{ gridTemplateColumns: `repeat(${rows[0].length}, 1fr)` }}>
      {rows.flatMap((row) => [...row]).map((pixel, index) => (
        <span key={index} style={{ backgroundColor: colors[pixel] }} />
      ))}
    </span>
  );
}

const minuteFormat = new Intl.NumberFormat("en", {
  style: "unit",
  unit: "minute",
  maximumFractionDigits: 1,
});

const leaderboardMetrics = {
  streak: "Reading streak",
  books: "Books completed",
  longest: "Longest session",
};
type LeaderboardMetric = keyof typeof leaderboardMetrics;
const daysFormat = new Intl.NumberFormat("en", {
  style: "unit",
  unit: "day",
  unitDisplay: "long",
  maximumSignificantDigits: 3,
});

type ReadingTotals = {
  sessions: number;
  finishedBooks: number;
  activeReadingSeconds: number;
};

function Dashboard({ route }: { route: string }) {
  const { book, session, completion } = sample;
  const progress = Math.round((session.wordsReadThrough / book.wordCount) * 100);
  const activeMinutes = session.activeReadingSeconds / 60;
  const finished = completion.bookId === book.bookId;
  const finishedBooks = Number(finished);
  const sessionDate = new Intl.DateTimeFormat("en", { dateStyle: "medium" })
    .format(new Date(session.startedAt));
  const [wormColor, setWormColor] = useState(loadWormColor);
  // Keep the original storage key so existing gear selections carry over.
  const [equipped, setEquipped] = useState(() => localStorage.getItem("rsvp-worm-cloak") === "true");
  const [metric, setMetric] = useState<LeaderboardMetric>("streak");
  const [optedIn, setOptedIn] = useState(false);
  const [savedTotals, setSavedTotals] = useState<ReadingTotals | null>();
  const overview = route === "#dashboard";
  const wearingVest = equipped && finished;
  const roomBooks = savedTotals?.finishedBooks ?? finishedBooks;

  useEffect(() => {
    localStorage.setItem("rsvp-worm-color", wormColor);
    localStorage.setItem("rsvp-worm-cloak", String(equipped));
  }, [wormColor, equipped]);

  useEffect(() => {
    if (!import.meta.env.DEV || !["#dashboard", "#library", "#wardrobe"].includes(route)) return;
    const controller = new AbortController();
    fetch("./api/v1/reading-totals", { signal: controller.signal })
      .then((response) => {
        if (!response.ok) throw new Error("Reading totals unavailable");
        return response.json();
      })
      .then(setSavedTotals)
      .catch(() => {
        if (!controller.signal.aborted) setSavedTotals(null);
      });
    return () => controller.abort();
  }, [route]);

  const readers = [
    { name: "Maple", streak: 6, books: 6, longest: 2700 / 86400 },
    { name: "Juniper", streak: 3, books: 3, longest: 4080 / 86400 },
    ...(optedIn ? [{ name: "You", streak: 1, books: finishedBooks,
      longest: session.activeReadingSeconds / 86400 }] : []),
  ].sort((left, right) => right[metric] - left[metric]);

  return (
    <main>
      <header className="masthead">
        <h1>RSVP Reader</h1>
        <nav aria-label="Dashboard sections">
          <a href="#">Home</a>
          <a href="#dashboard" aria-current={overview ? "page" : undefined}>Overview</a>
          <a href="#library" aria-current={route === "#library" ? "page" : undefined}>Library</a>
          <a href="#wardrobe" aria-current={route === "#wardrobe" ? "page" : undefined}>Wardrobe</a>
          <a href="#rankings" aria-current={route === "#rankings" ? "page" : undefined}>Rankings</a>
          <a href="#friends" aria-current={route === "#friends" ? "page" : undefined}>Friends</a>
          <a href="#account">Account &amp; sync</a>
        </nav>
      </header>
      <div className={overview ? "dashboard" : "dashboard dashboard-section"}>
        <section className="panel library" id="library" aria-labelledby="library-title"
          hidden={!overview && route !== "#library"}>
          <h2 id="library-title">Library</h2>
          <article className="book">
            <div className="cover"><Sprite rows={lantern} label="Pixel lantern book cover" /></div>
            <div className="book-details">
              <h3>{book.title}</h3>
              <div className="progress-row">
                <div className="progress" role="progressbar" aria-label="Reading progress"
                  aria-valuenow={progress}>
                  <span style={{ width: `${progress}%` }} />
                </div>
                <span>{progress}%</span>
              </div>
              <p><strong>{finished ? "Finished" : "In progress"}</strong>{" "}
                <span>{minuteFormat.format(activeMinutes)} active reading</span></p>
            </div>
          </article>
          <div className="reading-log">
            <h3>Reading totals</h3>
            <p className="sample" role="status">
              {savedTotals ? "Synced reading data" : !import.meta.env.DEV ? "Sample data"
                : savedTotals === undefined ? "Checking local database…" : "Sample data · Local API unavailable"}
            </p>
            <dl className="stat-grid" aria-label="Reading totals">
              <div><dt>Books finished</dt><dd>{savedTotals?.finishedBooks ?? finishedBooks}</dd></div>
              <div><dt>Sessions</dt><dd>{savedTotals?.sessions ?? 1}</dd></div>
              <div><dt>Active time</dt><dd>{minuteFormat.format(savedTotals ? savedTotals.activeReadingSeconds / 60 : activeMinutes)}</dd></div>
            </dl>
            <section className="session-card" aria-labelledby="session-title">
              <h3 id="session-title">Sample session</h3>
              <p><strong>{book.title}</strong> · <time dateTime={session.startedAt}>{sessionDate}</time></p>
              <p>{minuteFormat.format(activeMinutes)} reading · {finished ? "Story completed" : "Progress saved"}</p>
            </section>
          </div>
        </section>
        <section className="panel" id="wardrobe" aria-labelledby="wardrobe-title"
          hidden={!overview && route !== "#wardrobe"}>
          <h2 id="wardrobe-title">Wardrobe</h2>
          <div className="wardrobe">
            <div className="portrait">
              <div className="reading-room">
                <div className="room-books" aria-hidden="true">
                  {Array.from({ length: Math.min(roomBooks, 28) }, (_, index) => (
                    <span key={index} />
                  ))}
                </div>
                <span className="bookworm" role="img"
                  aria-label={`${wormColor} bookworm${wearingVest ? " wearing the Traveler Vest" : ""}`}
                  style={{ backgroundPosition: `${wormColors[wormColor].position} ${wearingVest ? "100%" : "0%"}` }} />
              </div>
              <p className="room-caption">{roomBooks} {roomBooks === 1 ? "book" : "books"} finished</p>
            </div>
            <div className="items">
              <fieldset className="item worm-colors">
                <legend>Worm color</legend>
                {(["Moss", "Peach", "Lavender"] as const).map((color) => (
                  <label key={color}>
                    <input type="radio" name="worm-color" value={color}
                      checked={wormColor === color} onChange={() => setWormColor(color)} />
                    <span className="color-chip" style={{ background: wormColors[color].swatch }} aria-hidden="true" />
                    {color}
                  </label>
                ))}
              </fieldset>
              <div className="item">
                <h3>Traveler Vest</h3>
                {finished ? (
                  <button type="button" aria-pressed={equipped}
                    onClick={() => setEquipped(!equipped)}>
                    {equipped ? "Remove vest" : "Equip vest"}
                  </button>
                ) : <p>Finish your first book</p>}
              </div>
              <div className="item locked">
                <h3>Star Cap</h3>
                <p>Locked · Finish 3 books</p>
              </div>
            </div>
          </div>
        </section>
        <section className="panel" id="rankings" aria-labelledby="rankings-title"
          hidden={!overview && route !== "#rankings"}>
          <h2 id="rankings-title">Leaderboard</h2>
          <div className="rankings">
            <p className="sample">Demo rankings</p>
            <div className="metrics" aria-label="Ranking metric" role="group">
              {(Object.keys(leaderboardMetrics) as LeaderboardMetric[]).map((key) => (
                <button key={key} type="button" aria-pressed={metric === key}
                  onClick={() => setMetric(key)}>{leaderboardMetrics[key]}</button>
              ))}
            </div>
            <ol className="scores">
              {readers.map((reader, index) => (
                <li key={reader.name} className={reader.name === "You" ? "you" : undefined}>
                  <span>{index + 1}</span><span>{reader.name}</span>
                  <strong>{metric === "books" ? reader.books : daysFormat.format(reader[metric])}</strong>
                </li>
              ))}
            </ol>
            <label className="opt-in">
              Show me in demo rankings
              <input type="checkbox" checked={optedIn}
                onChange={(event) => setOptedIn(event.target.checked)} />
            </label>
          </div>
        </section>
        <Friends hidden={route !== "#friends"} />
      </div>
    </main>
  );
}

const demoWords = "At dusk the lantern flickered beside the trail and the forest slowly came to life.".split(" ");
const openingWords = ["RSVP", "E-Reader", "Read", "one", "word", "at", "a", "time."];

function FocusWord({ word }: { word: string }) {
  const focus = Math.floor((word.length - 1) / 2);
  return (
    <div className="demo-word" aria-label={word}>
      <span aria-hidden="true">{word.slice(0, focus)}</span>
      <strong aria-hidden="true">{word[focus]}</strong>
      <span aria-hidden="true">{word.slice(focus + 1)}</span>
    </div>
  );
}

function Opening({ onFinish }: { onFinish: () => void }) {
  const [position, setPosition] = useState(0);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      if (position === openingWords.length - 1) onFinish();
      else setPosition(position + 1);
    }, position < 2 || position === openingWords.length - 1 ? 650 : 350);
    return () => window.clearTimeout(timer);
  }, [position, onFinish]);

  return (
    <main className={position >= 4 ? "opening opening-retro" : "opening"}>
      <section className="opening-panel" aria-labelledby="opening-title">
        <h1 id="opening-title">RSVP E-Reader</h1>
        <div className="reader-screen">
          <FocusWord word={openingWords[position]} />
        </div>
        <button type="button" onClick={onFinish}>Skip intro</button>
      </section>
    </main>
  );
}

function Landing() {
  const [position, setPosition] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [pace, setPace] = useState(200);
  const finished = position === demoWords.length;
  const word = demoWords[position] ?? "Finished";

  useEffect(() => {
    if (!playing || finished) return;
    const timer = window.setTimeout(() => setPosition(position + 1), 60_000 / pace);
    return () => window.clearTimeout(timer);
  }, [playing, position, finished, pace]);

  return (
    <main className="landing-page">
      <header className="masthead">
        <h1>RSVP Reader</h1>
        <nav aria-label="Main navigation">
          <a href="#dashboard">Dashboard</a>
          <a href="#account">Account &amp; sync</a>
        </nav>
      </header>
      <div className="landing">
        <section className="intro" aria-labelledby="intro-title">
          <h2 id="intro-title">Read one word<br />at a time.</h2>
          <p><strong>Rapid Serial Visual Presentation (RSVP)</strong> displays words one at a time instead of laying them out across a page. The red focus letter stays in the same spot, so your eyes can stay there as the sentence moves forward.</p>
          <a className="start-link" href="#dashboard">Open dashboard</a>
        </section>
        <section className="panel demo" aria-labelledby="demo-title">
          <h2 id="demo-title">Try RSVP</h2>
          <div className="demo-body">
            <div className="reader-screen">
              <Sprite rows={lantern} label="Pixel lantern" />
              <FocusWord word={word} />
            </div>
            <div className="pace-control">
              <label htmlFor="demo-pace">Reading speed</label>
              <input id="demo-pace" type="range" min={100} max={700} step={25}
                value={pace} aria-valuetext={`${pace} words per minute`}
                onChange={(event) => setPace(event.target.valueAsNumber)} />
            </div>
            <div className="demo-controls">
              <output htmlFor="demo-pace">{pace} WPM</output>
              <button type="button" onClick={() => {
                if (finished) setPosition(0);
                setPlaying(finished || !playing);
              }}>{finished ? "Replay" : playing ? "Pause" : position ? "Resume" : "Start demo"}</button>
            </div>
            <p className="demo-hint">Start at a comfortable pace. Move the slider while the passage plays to feel how the timing changes.</p>
          </div>
        </section>
      </div>
      <section className="panel landing-details" aria-labelledby="device-title">
        <h2 id="device-title">How the RSVP E-Reader works</h2>
        <ol className="reading-steps">
          <li><h3>Send a story</h3><p>Choose a text file in the Android companion app and send it to the handheld ESP32 reader over Bluetooth.</p></li>
          <li><h3>Read offline</h3><p>Follow the word stream on the reader’s screen. Pause when you need a break or adjust the pace as you go.</p></li>
          <li><h3>Sync and track progress</h3><p>Sync through the phone to see reading time and finished books on the dashboard, unlock avatar gear, and join the leaderboard if you choose.</p></li>
        </ol>
        <p className="preview-note">This web preview uses sample reading records while device sync is in development.</p>
      </section>
    </main>
  );
}

function Account() {
  return (
    <main>
      <header className="masthead">
        <h1>RSVP Reader</h1>
        <nav aria-label="Main navigation">
          <a href="#">Home</a>
          <a href="#dashboard">Dashboard</a>
          <a href="#account" aria-current="page">Account &amp; sync</a>
        </nav>
      </header>
      <section className="panel account-panel" aria-labelledby="account-title">
        <h2 id="account-title">Account &amp; sync</h2>
        <div className="account-content">
          <h3>Sign-in is coming soon</h3>
          <p>Personal accounts and Android sync are in development. You can explore the sample dashboard in the meantime.</p>
          <ol>
            <li>Sign in to the website and Android app with the same account.</li>
            <li>Sync your reading sessions from the Android app.</li>
            <li>Open your dashboard to see your reading progress.</li>
          </ol>
          <a className="start-link" href="#dashboard">Explore the demo dashboard</a>
        </div>
      </section>
    </main>
  );
}

function App() {
  const [route, setRoute] = useState(window.location.hash);
  const [showOpening, setShowOpening] = useState(() =>
    !window.location.hash && !window.matchMedia("(prefers-reduced-motion: reduce)").matches
  );
  useEffect(() => {
    const onHashChange = () => setRoute(window.location.hash);
    window.addEventListener("hashchange", onHashChange);
    return () => window.removeEventListener("hashchange", onHashChange);
  }, []);

  const dashboardOpen = ["#dashboard", "#library", "#wardrobe", "#rankings", "#friends"].includes(route);
  useEffect(() => {
    window.scrollTo(0, 0);
  }, [route]);

  if (showOpening && !dashboardOpen && route !== "#account") {
    return <Opening onFinish={() => setShowOpening(false)} />;
  }

  return (
    <>
      {route === "#account" && <Account />}
      {!dashboardOpen && route !== "#account" && <Landing />}
      <div hidden={!dashboardOpen}><Dashboard route={route} /></div>
    </>
  );
}

createRoot(document.getElementById("root")!).render(<App />);

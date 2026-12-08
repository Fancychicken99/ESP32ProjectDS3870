import { useEffect, useState } from "react";
import type { CSSProperties } from "react";
import { createRoot } from "react-dom/client";
import { loadAccount, readingApi, signIn, signInAvailable, signOut } from "./account";
import { ReadingRoom } from "./ReadingRoom";
import type { FinishedTitle } from "./ReadingRoom";
import { Rankings } from "./Rankings";
import { Friends } from "./Friends";
import "./styles.css";

const palette: Record<string, string> = {
  x: "#101329", h: "#8e5037", H: "#c58351", s: "#f0bb83",
  w: "#f5e4bb", d: "#304268", g: "#e9ae53", t: "#2c7777",
  T: "#62b8a5", b: "#52332d",
};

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

function Brand() {
  return (
    <h1><a className="site-brand" href="#" aria-label="EyeQueue home">
      <img src="/eyequeue-logo.png" alt="" width="64" height="64" />
      <span>EyeQueue<small>RSVP Reader</small></span>
    </a></h1>
  );
}

type ReadingTotals = {
  sessions: number;
  finishedBooks: number;
  activeReadingSeconds: number;
  completedReadingSeconds?: number;
  recentHandoffs?: FinishedTitle[];
};

function Dashboard({ route, signedIn }: { route: string; signedIn: boolean }) {
  const [totals, setTotals] = useState<ReadingTotals>();
  const [unavailable, setUnavailable] = useState(false);
  const overview = route === "#dashboard";

  useEffect(() => {
    if (!signedIn) return;
    const controller = new AbortController();
    readingApi<ReadingTotals>("reading-totals", { signal: controller.signal })
      .then(setTotals).catch(() => {
        if (!controller.signal.aborted) setUnavailable(true);
      });
    return () => controller.abort();
  }, [route, signedIn]);

  return (
    <main>
      <header className="masthead">
        <Brand />
        <nav aria-label="Dashboard sections">
          <a href="#">Home</a>
          <a href="#dashboard" aria-current={overview ? "page" : undefined}>Overview</a>
          <a href="#library" aria-current={route === "#library" ? "page" : undefined}>Library</a>
          <a href="#wardrobe" aria-current={route === "#wardrobe" ? "page" : undefined}>Companion</a>
          <a href="#rankings" aria-current={route === "#rankings" ? "page" : undefined}>Rankings</a>
          <a href="#friends" aria-current={route === "#friends" ? "page" : undefined}>Friends</a>
          <a href="#account">Account &amp; sync</a>
        </nav>
      </header>
      <div className={overview ? "dashboard" : "dashboard dashboard-section"}>
        {(overview || route === "#library") && <section className="panel library" aria-labelledby="library-title">
          <h2 id="library-title">Library</h2>
          <div className="reading-log">
            {!signedIn && <p><a href="#account">Sign in</a> to view your reading.</p>}
            {signedIn && unavailable && !totals && <p role="alert">Could not load your reading totals.</p>}
            {signedIn && !unavailable && !totals && <p role="status">Loading your reading totals…</p>}
            {totals && <dl className="stat-grid" aria-label="Reading totals">
              <div><dt>Books finished</dt><dd>{totals.finishedBooks}</dd></div>
              <div><dt>Sessions</dt><dd>{totals.sessions}</dd></div>
              <div><dt>Active time</dt><dd>{minuteFormat.format(totals.activeReadingSeconds / 60)}</dd></div>
            </dl>}
          </div>
        </section>}
        {(overview || route === "#wardrobe") && <section className="panel" aria-labelledby="wardrobe-title">
          <h2 id="wardrobe-title">Bookworm’s reading room</h2>
          <ReadingRoom count={totals?.finishedBooks} completedSeconds={totals?.completedReadingSeconds}
            titles={totals?.recentHandoffs ?? []} />
        </section>}
        {(overview || route === "#rankings") && <Rankings signedIn={signedIn} />}
        {route === "#friends" && <Friends signedIn={signedIn} />}
      </div>
    </main>
  );
}
const demoWords = "At dusk the lantern flickered beside the trail and the forest slowly came to life.".split(" ");
const openingWords = ["RSVP", "E-Reader", "Read", "one", "word", "at", "a", "time."];

function FocusWord({ word, focusColor, style }: { word: string; focusColor?: string; style?: CSSProperties }) {
  const focus = Math.floor((word.length - 1) / 2);
  return (
    <div className="demo-word" aria-label={word} style={style}>
      <span aria-hidden="true">{word.slice(0, focus)}</span>
      <strong aria-hidden="true" style={{ color: focusColor }}>{word[focus]}</strong>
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
        <img className="opening-logo" src="/eyequeue-logo.png" alt="" width="96" height="96" />
        <h1 id="opening-title">EyeQueue · RSVP Reader</h1>
        <div className="reader-screen">
          <FocusWord word={openingWords[position]} />
        </div>
        <button type="button" onClick={onFinish}>Skip intro</button>
      </section>
    </main>
  );
}

const readerColors = { Red: "#e34b5f", Blue: "#2878e3", Green: "#16865b", Purple: "#713dc4" };
const readerFonts = ["Arimo", "Gelasio", "Tinos", "Open Sans", "Roboto"];
const readerSizes = { Small: "1.5rem", Medium: "2.25rem", Large: "3rem" };

function Landing() {
  const [contextMode, setContextMode] = useState(() => {
    const saved = Number(localStorage.getItem("rsvp-reader-context") ?? 0);
    return Number.isInteger(saved) && saved >= 0 && saved <= 4 ? saved : 0;
  });
  const [position, setPosition] = useState(0);
  const [playing, setPlaying] = useState(false);
  const [pace, setPace] = useState(() => Number(localStorage.getItem("rsvp-reader-pace") ?? 300));
  const [font, setFont] = useState(() => localStorage.getItem("rsvp-reader-font") ?? "Open Sans");
  const [size, setSize] = useState(() => (localStorage.getItem("rsvp-reader-size") ?? "Medium") as keyof typeof readerSizes);
  const [color, setColor] = useState(() => {
    const saved = localStorage.getItem("rsvp-reader-focus") ?? "";
    return /^#[0-9a-f]{6}$/i.test(saved) ? saved : readerColors.Red;
  });
  const finished = position === demoWords.length;
  const word = demoWords[position] ?? "Finished";
  const showContext = !finished && contextMode !== 1 &&
    ((contextMode !== 2 && contextMode !== 4) || !playing);

  useEffect(() => {
    localStorage.setItem("rsvp-reader-pace", String(pace));
    localStorage.setItem("rsvp-reader-font", font);
    localStorage.setItem("rsvp-reader-size", size);
    localStorage.setItem("rsvp-reader-focus", color);
    localStorage.setItem("rsvp-reader-context", String(contextMode));
  }, [pace, font, size, color, contextMode]);

  useEffect(() => {
    if (!playing || finished) return;
    const timer = window.setTimeout(() => setPosition(position + 1), 60_000 / pace);
    return () => window.clearTimeout(timer);
  }, [playing, position, finished, pace]);

  return (
    <main className="landing-page">
      <header className="masthead">
        <Brand />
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
              <div className={contextMode >= 3 ? "context-preview context-lines" : "context-preview"}>
              <span className="preview-context" aria-hidden="true" style={{ visibility: showContext ? "visible" : "hidden" }}>
                {demoWords.slice(Math.max(0, position - 4), position).join(" ")}
              </span>
              <FocusWord word={word} focusColor={color} style={{
                fontFamily: `"${font}", ${font === "Gelasio" || font === "Tinos" ? "serif" : "sans-serif"}`,
                fontSize: `min(${readerSizes[size] ?? readerSizes.Medium}, 9vw)`,
              }} />
              <span className="preview-context" aria-hidden="true" style={{ visibility: showContext ? "visible" : "hidden" }}>
                {demoWords.slice(position + 1, position + 5).join(" ")}
              </span>
              </div>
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
            <fieldset className="item">
              <legend>Reading profile</legend>
              <div className="metrics">
                <label>Surrounding text <select value={contextMode}
                  onChange={(event) => setContextMode(Number(event.target.value))}>
                  {["Beside word", "Off", "Beside word when paused", "Top and bottom lines",
                    "Top and bottom lines when paused"].map((label, index) =>
                      <option value={index} key={label}>{label}</option>)}
                </select></label>
                <label>Font <select value={font} onChange={(event) => setFont(event.target.value)}>
                  {readerFonts.map((name) => <option key={name}>{name}</option>)}
                </select></label>
                <label>Text size <select value={size} onChange={(event) => setSize(event.target.value as typeof size)}>
                  {Object.keys(readerSizes).map((name) => <option key={name}>{name}</option>)}
                </select></label>
                <label>Focus letter color <input type="color" value={color} onChange={(event) => setColor(event.target.value)} /></label>
                {Object.entries(readerColors).map(([name, value]) => (
                  <button key={name} type="button" aria-pressed={value === color}
                    onClick={() => setColor(value)}>{name}</button>
                ))}
              </div>
            </fieldset>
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

      </section>
    </main>
  );
}

function Account({ signedIn, authError }: { signedIn: boolean; authError: string }) {
  const [error, setError] = useState("");
  function authenticate(signup = false) {
    signIn(signup)?.catch(() => setError("Could not open sign-in."));
  }
  return (
    <main>
      <header className="masthead">
        <Brand />
        <nav aria-label="Main navigation">
          <a href="#">Home</a>
          <a href="#dashboard">Dashboard</a>
          <a href="#account" aria-current="page">Account &amp; sync</a>
        </nav>
      </header>
      <section className="panel account-panel" aria-labelledby="account-title">
        <h2 id="account-title">Account &amp; sync</h2>
        <div className="account-content">
          <p>Use your RSVP Reader account to view reading synced from Android.</p>
          {signInAvailable && (signedIn
            ? <button onClick={() => void signOut()?.catch(() => setError("Could not sign out."))}>Sign out</button>
            : <div className="metrics">
                <button onClick={() => authenticate()}>Sign in</button>
                <button onClick={() => authenticate(true)}>Create account</button>
              </div>)}
          {!signInAvailable && <p>Sign-in is unavailable.</p>}
          {(error || authError) && <p role="alert">{error || authError}</p>}
        </div>
      </section>
    </main>
  );
}

function App() {
  const [route, setRoute] = useState(window.location.hash);
  const [signedIn, setSignedIn] = useState(false);
  const [authError, setAuthError] = useState("");
  useEffect(() => {
    loadAccount().then((user) => setSignedIn(Boolean(user)))
      .catch(() => setAuthError("Could not complete sign-in. Please try again."))
      .finally(() => setRoute(window.location.hash));
  }, []);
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
      {route === "#account" && <Account signedIn={signedIn} authError={authError} />}
      {!dashboardOpen && route !== "#account" && <Landing />}
      {dashboardOpen && <Dashboard route={route} signedIn={signedIn} />}
    </>
  );
}

createRoot(document.getElementById("root")!).render(<App />);

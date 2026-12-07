import { useEffect, useState } from "react";

const outfits = [
  { label: "Classic reader", frame: "0% 0%", books: 0 },
  { label: "Explorer", frame: "0% 100%", books: 1 },
  { label: "Cozy night", frame: "100% 100%", books: 5 },
  { label: "Golden star", frame: "50% 100%", books: 10 },
];
const spineColors = ["#bb6b54", "#57968c", "#916eab", "#c6a252", "#9b4f5b"];
const booksPerShelf = 24;

export type FinishedTitle = { id: string; title: string; activeReadingSeconds: number };

export function ReadingRoom({ count, completedSeconds, titles }: {
  count?: number; completedSeconds?: number; titles: FinishedTitle[];
}) {
  const [outfit, setOutfit] = useState(() => Number(localStorage.getItem("rsvp-companion-outfit")));
  const [still, setStill] = useState(() => localStorage.getItem("rsvp-room-still") === "true");
  const [page, setPage] = useState(0);
  const [dialogue, setDialogue] = useState(0);
  const [showTitles, setShowTitles] = useState(false);
  const [draftOutfit, setDraftOutfit] = useState(outfit);
  const shelfCount = Math.max(1, Math.ceil((count ?? 0) / booksPerShelf));
  const shelf = Math.min(page, shelfCount - 1);
  const spines = Math.min(booksPerShelf, (count ?? 0) - shelf * booksPerShelf);
  const look = outfits[outfit] && outfits[outfit].books <= (count ?? 0) ? outfits[outfit] : outfits[0];
  const achievements = [
    { name: "First chapter", earned: count !== undefined && count >= 1, goal: "Finish your first book" },
    { name: "Bookworm", earned: count !== undefined && count >= 5, goal: "Finish 5 books" },
    { name: "One hour in", earned: completedSeconds !== undefined && completedSeconds >= 3600, goal: "Read for 1 active hour" },
    { name: "Shelf builder", earned: count !== undefined && count >= 10, goal: "Finish 10 books" },
  ];
  const lines = [
    count ? "Look at those spines! Each one is a story you finished." : "I’ve cleared a spot on the shelf for our first finished book.",
    "Bring me your reading XP the next time you check in.",
    "A few words today still count. I’ll be here when you come back.",
  ];

  useEffect(() => localStorage.setItem("rsvp-room-still", String(still)), [still]);

  return (
    <div className="wardrobe companion-room">
      <p>{count === undefined ? "Sign in to load your finished books." : `${count} finished ${count === 1 ? "book" : "books"}`}</p>
      {completedSeconds !== undefined && <p>Reading time · {Math.floor(completedSeconds / 3600)}h {Math.floor(completedSeconds / 60) % 60}m</p>}
      <div className={still ? "reading-room still" : "reading-room"} aria-hidden="true">
        {Array.from({ length: spines }, (_, i) => (
          <span className="companion-spine" key={i} style={{
            left: `${(165 + (i % 12) * 15) / 3.9}%`,
            bottom: `${(164 - (i < 12 ? 55 : 96)) / 1.64}%`,
            height: `${(19 + (i * 3 % 10)) / 1.64}%`,
            backgroundColor: spineColors[i % spineColors.length],
          }} />
        ))}
        <span className="bookworm" style={{ backgroundPosition: look.frame }} />
      </div>
      {shelfCount > 1 && <div className="metrics" aria-label="Bookshelves">
        <button disabled={shelf === 0} onClick={() => setPage(shelf - 1)}>Previous shelf</button>
        <span aria-live="polite">Shelf {shelf + 1} of {shelfCount}</span>
        <button disabled={shelf === shelfCount - 1} onClick={() => setPage(shelf + 1)}>Next shelf</button>
      </div>}
      {titles.length > 0 && <>
        <button aria-expanded={showTitles} onClick={() => setShowTitles(!showTitles)}>Browse finished titles</button>
        {showTitles && <ul>{titles.map((title) => <li key={title.id}>
          {title.title} · {Math.floor(title.activeReadingSeconds / 60)} min {title.activeReadingSeconds % 60} sec active
        </li>)}</ul>}
      </>}
      <div>
        <h3>Bookworm says</h3>
        <p aria-live="polite">{lines[dialogue]}</p>
        <button onClick={() => setDialogue((dialogue + 1) % lines.length)}>Talk to Bookworm</button>
      </div>
      <label className="opt-in">Reduce room motion
        <input type="checkbox" checked={still} onChange={(event) => setStill(event.target.checked)} />
      </label>
      <div className="metrics">
        <label htmlFor="outfit">Choose an outfit</label>
        <select id="outfit" value={outfits[draftOutfit] ? draftOutfit : 0}
          onChange={(event) => setDraftOutfit(Number(event.target.value))}>
          {outfits.map(({ label, books }, index) => <option key={label} value={index}>
            {label}{books > (count ?? 0) ? ` · Unlock at ${books} ${books === 1 ? "book" : "books"}` : ""}
          </option>)}
        </select>
        <button disabled={(outfits[draftOutfit]?.books ?? 0) > (count ?? 0)} onClick={() => {
          setOutfit(draftOutfit);
          localStorage.setItem("rsvp-companion-outfit", String(draftOutfit));
        }}>Equip outfit</button>
      </div>
      <p role="status">Equipped · {look.label}</p>
      <section aria-labelledby="achievement-title">
        <h3 id="achievement-title">Achievements and trophies</h3>
        <ul className="friend-list">
          {achievements.map(({ name, earned, goal }) => <li key={name}>
            <strong><span aria-hidden="true">{earned ? "★ " : "☆ "}</span>{name}</strong>
            <span>{earned ? "Earned" : goal}</span>
          </li>)}
        </ul>
      </section>
    </div>
  );
}

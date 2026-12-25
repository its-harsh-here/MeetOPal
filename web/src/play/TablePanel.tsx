import { Creature } from "../art/creatures";
import ui from "../ui/ui.module.css";
import { GAMES, type Game, SNAPS, standing, type Table } from "./table";
import styles from "./table.module.css";

function Mark({ whose }: { whose: number }) {
  if (whose === 0) return null;
  return (
    <svg viewBox="0 0 40 40" aria-hidden="true">
      {whose > 0 ? (
        <>
          {[0, 72, 144, 216, 288].map((turn) => (
            <path
              key={turn}
              transform={`rotate(${turn} 20 20)`}
              fill="var(--terracotta)"
              stroke="var(--ink)"
              strokeWidth="2"
              d="M20 18c-6-4-6-14 .5-15 6 1 5.500 11-.5 15z"
            />
          ))}
          <circle
            cx="20"
            cy="20"
            r="4.500"
            fill="var(--bone)"
            stroke="var(--ink)"
            strokeWidth="2"
          />
        </>
      ) : (
        <path
          fill="var(--sage)"
          stroke="var(--ink)"
          strokeWidth="2.400"
          strokeLinejoin="round"
          d="M7 33C5 17 15 6 34 6c1 18-9 28-24 24M7 35c4-9 10-15 18-20"
        />
      )}
    </svg>
  );
}

function Choices({
  table,
  partner,
  onPlay,
}: {
  table: Table;
  partner: string;
  onPlay: (choice: number) => void;
}) {
  const { kind, mine, theirs, options } = table;
  const snap = kind === "SNAP";
  const names = snap ? SNAPS.map((s) => s.name) : (options ?? []);
  return (
    <div className={snap ? styles.snaps : styles.pair}>
      {names.map((name, i) => {
        const tags = [mine === i && "You", theirs === i && partner].filter(Boolean).join(" and ");
        return (
          <button
            key={name}
            type="button"
            aria-pressed={mine === i}
            disabled={mine !== null}
            onClick={() => onPlay(i)}
          >
            {snap && <Creature kind={SNAPS[i]?.kind ?? "fox"} cutout />}
            <span>{name}</span>
            {tags && <small>{tags}</small>}
          </button>
        );
      })}
    </div>
  );
}

function Board({
  table: { board, myTurn, result },
  partner,
  onPlay,
}: {
  table: Table;
  partner: string;
  onPlay: (choice: number) => void;
}) {
  return (
    <div className={styles.board}>
      {board?.map((whose, i) => {
        const place = `Row ${Math.floor(i / 3) + 1}, column ${(i % 3) + 1}`;
        const holder = whose > 0 ? "yours" : whose < 0 ? partner : "free";
        return (
          <button
            // biome-ignore lint/suspicious/noArrayIndexKey: a square is its place on the board
            key={i}
            type="button"
            aria-label={`${place}: ${holder}`}
            // Not disabled: that would throw keyboard focus off the board after every turn.
            aria-disabled={whose !== 0 || !myTurn || result !== null}
            onClick={() => whose === 0 && myTurn && result === null && onPlay(i)}
          >
            <Mark whose={whose} />
          </button>
        );
      })}
    </div>
  );
}

/** A question or a game both people can see, above their messages. */
export function TablePanel({
  table,
  partner,
  onPlay,
  onStart,
  onClear,
}: {
  table: Table;
  partner: string;
  onPlay: (round: number, choice: number) => void;
  onStart: (game: Game) => void;
  onClear: () => void;
}) {
  const { kind, round, text, mine, theirs, result, myWins, theirWins } = table;
  const play = (choice: number) => onPlay(round, choice);
  const over = kind === "QUESTION" || result !== null || (mine !== null && theirs !== null);
  const game = GAMES[kind];
  return (
    <section className={styles.table} aria-label="On the table">
      <div className={styles.inner} data-kind={kind}>
        <header>
          <h2>{kind === "QUESTION" ? "A question for you both" : game.label}</h2>
          {myWins + theirWins > 0 && (
            <p>
              You {myWins}, them {theirWins}
            </p>
          )}
          <button type="button" className={ui.link} onClick={onClear}>
            Put away
          </button>
        </header>
        {text && <p className={styles.question}>{text}</p>}
        {(kind === "RATHER" || kind === "SNAP") && (
          <Choices key={round} table={table} partner={partner} onPlay={play} />
        )}
        {kind === "TRIO" && <Board key={round} table={table} partner={partner} onPlay={play} />}
        <footer>
          <p role="status">{standing(table, partner)}</p>
          {over && (
            <button type="button" className={ui.plain} onClick={() => onStart(kind)}>
              {game.again}
            </button>
          )}
        </footer>
      </div>
    </section>
  );
}

import ui from "../ui/ui.module.css";
import { MOVES, type Move } from "./moves";
import styles from "./play.module.css";
import { GAMES, type Game } from "./table";
import { useMenu } from "./useMenu";

export function MoveMenu({
  onMove,
  onGame,
}: {
  onMove: (move: Move) => void;
  onGame: (game: Game) => void;
}) {
  const { open, setOpen, box, toggle } = useMenu<HTMLDivElement>();
  return (
    <div ref={box} className={styles.moves}>
      <button
        ref={toggle}
        type="button"
        className={ui.plain}
        aria-expanded={open}
        aria-label="Moves and games"
        onClick={() => setOpen(!open)}
      >
        <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
          <path
            fill="none"
            stroke="currentColor"
            strokeWidth="2.4"
            strokeLinecap="round"
            strokeLinejoin="round"
            d="M8 13.500V6.200c0-2 2.800-2 2.800 0V11 4.200c0-2 2.800-2 2.800 0V11 5.700c0-2 2.800-2 2.800 0v8.500c0 4.500-2.300 6.800-5.600 6.800-3 0-4.500-1.400-6-4.200l-1.700-3.200c-.9-1.900 1.300-3 2.500-1.500zM19.500 5c.8.7 1.200 1.700 1.300 2.700M4.200 5.200c-.8.8-1.200 1.700-1.200 2.700"
          />
        </svg>
      </button>
      {open && (
        <div className={styles.menu}>
          <fieldset>
            <legend>Your creature</legend>
            {Object.entries(MOVES).map(([move, { label }]) => (
              <button key={move} type="button" onClick={() => onMove(move as Move)}>
                {label}
              </button>
            ))}
          </fieldset>
          <fieldset className={styles.games}>
            <legend>Both of you</legend>
            {Object.entries(GAMES).map(([game, { label }]) => (
              <button
                key={game}
                type="button"
                onClick={() => {
                  setOpen(false);
                  onGame(game as Game);
                }}
              >
                {label}
              </button>
            ))}
          </fieldset>
        </div>
      )}
    </div>
  );
}

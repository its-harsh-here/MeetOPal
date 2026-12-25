import { useSound } from "../play/sound";

export function SoundToggle({ className }: { className?: string | undefined }) {
  const [on, toggle] = useSound();
  return (
    <button type="button" className={className} onClick={toggle}>
      {on ? "Turn sounds off" : "Turn sounds on"}
    </button>
  );
}

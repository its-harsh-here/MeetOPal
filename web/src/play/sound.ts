import { useSyncExternalStore } from "react";

/** Short sounds made on the spot, so there is nothing to download. Off until someone wants them. */
const TUNES = {
  match: [392, 523, 659, 784],
  message: [587, 784],
  win: [523, 659, 784, 1047],
  on: [523, 659],
} as const;

const KEY = "sound";
const listeners = new Set<() => void>();
let on = localStorage.getItem(KEY) === "on";
let audio: AudioContext | undefined;

export function play(tune: keyof typeof TUNES) {
  if (!on) return;
  try {
    audio ??= new AudioContext();
    const context = audio;
    // Browsers keep sound silent until the person has pressed something on the page.
    void context.resume().catch(() => {});
    TUNES[tune].forEach((pitch, i) => {
      const at = context.currentTime + i * 0.09;
      const voice = context.createOscillator();
      const volume = context.createGain();
      voice.type = "triangle";
      voice.frequency.value = pitch;
      volume.gain.setValueAtTime(0, at);
      volume.gain.linearRampToValueAtTime(0.13, at + 0.015);
      volume.gain.exponentialRampToValueAtTime(0.001, at + 0.28);
      voice.connect(volume).connect(context.destination);
      voice.start(at);
      voice.stop(at + 0.3);
    });
  } catch {
    // No sound on this device. Nothing depends on it.
  }
}

export function useSound(): [boolean, () => void] {
  const value = useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => on,
  );
  const toggle = () => {
    on = !on;
    localStorage.setItem(KEY, on ? "on" : "off");
    for (const listener of listeners) listener();
    play("on");
  };
  return [value, toggle];
}

import { useSyncExternalStore } from "react";
import { AVATARS } from "../state/identity";
import { type Discovery, isDiscovery } from "./discoveries";

/**
 * What this browser has collected. It stays on this device and holds only kinds of drawings and
 * plant sizes: nothing about who someone was, when they talked or what was said.
 */
export type Collection = {
  met: string[];
  plants: number[];
  best: number;
  found: Discovery[];
};

const KEY = "grove";
const EMPTY: Collection = { met: [], plants: [], best: 0, found: [] };
const MAX_PLANTS = 24;
const listeners = new Set<() => void>();

function read(): Collection {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) ?? "{}");
    const list = (value: unknown) => (Array.isArray(value) ? value : []);
    return {
      met: AVATARS.filter((kind) => list(saved.met).includes(kind)),
      plants: list(saved.plants)
        .filter((stage) => Number.isInteger(stage) && stage >= 0 && stage <= 5)
        .slice(-MAX_PLANTS),
      best: Number.isInteger(saved.best) && saved.best > 0 ? saved.best : 0,
      found: [...new Set(list(saved.found).filter(isDiscovery))],
    };
  } catch {
    return EMPTY;
  }
}

let collection = read();

function save(next: Collection) {
  collection = next;
  localStorage.setItem(KEY, JSON.stringify(next));
  for (const listener of listeners) listener();
}

export const keepPlant = (kind: string, stage: number) =>
  save({
    ...collection,
    met: AVATARS.filter((k) => k === kind || collection.met.includes(k)),
    plants: [...collection.plants, stage].slice(-MAX_PLANTS),
  });

export const keepFound = (found: Discovery[]) => {
  const fresh = found.filter((one) => !collection.found.includes(one));
  if (fresh.length > 0) save({ ...collection, found: [...collection.found, ...fresh] });
};

export const keepBest = (score: number) => {
  if (score >= 25) keepFound(["fireflies"]);
  if (score > collection.best) save({ ...collection, best: score });
};

export const clearCollection = () => {
  collection = EMPTY;
  localStorage.removeItem(KEY);
  for (const listener of listeners) listener();
};

export const useCollection = () =>
  useSyncExternalStore(
    (listener) => {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
    () => collection,
  );

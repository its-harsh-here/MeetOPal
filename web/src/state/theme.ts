import { useState } from "react";

type Theme = "light" | "dark";
const KEY = "theme";
const root = document.documentElement;

/** Call before the first render, so that nobody sees a flash of the wrong theme. */
export function applySavedTheme() {
  const saved = localStorage.getItem(KEY);
  const prefersDark = matchMedia("(prefers-color-scheme: dark)").matches;
  root.dataset.theme =
    saved === "light" || saved === "dark" ? saved : prefersDark ? "dark" : "light";
}

export function useTheme(): [Theme, () => void] {
  const [theme, setTheme] = useState<Theme>(() =>
    root.dataset.theme === "dark" ? "dark" : "light",
  );
  const toggle = () => {
    const next = theme === "dark" ? "light" : "dark";
    root.dataset.theme = next;
    localStorage.setItem(KEY, next);
    setTheme(next);
  };
  return [theme, toggle];
}

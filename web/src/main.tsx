import "./global.css";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";
import { applySavedTheme } from "./state/theme";

const root = document.getElementById("root");
if (!root) throw new Error("Missing #root");
applySavedTheme();
createRoot(root).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

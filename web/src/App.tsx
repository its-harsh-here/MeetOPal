import { useEffect, useState } from "react";
import { PRODUCT_NAME } from "./product";

type Status = "checking" | "connected" | "unavailable";

const MESSAGE: Record<Status, string> = {
  checking: "Checking the server…",
  connected: "Server connected",
  unavailable: "Server unavailable",
};

export function App() {
  const [status, setStatus] = useState<Status>("checking");
  useEffect(() => {
    fetch("/api/presence")
      .then((response) => setStatus(response.ok ? "connected" : "unavailable"))
      .catch(() => setStatus("unavailable"));
  }, []);
  return (
    <main>
      <h1>{PRODUCT_NAME}</h1>
      <p role="status">{MESSAGE[status]}</p>
    </main>
  );
}

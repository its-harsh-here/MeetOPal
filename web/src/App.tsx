import { BrowserRouter, Route, Routes } from "react-router";
import { Chat } from "./chat/Chat";
import { Connection } from "./connections/Connection";
import { Home } from "./home/Home";
import { NotFound, Privacy, Rules } from "./pages/Pages";
import { LiveProvider } from "./state/LiveProvider";
import { SessionProvider } from "./state/session";

export function App() {
  return (
    <SessionProvider>
      <LiveProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/" element={<Home />} />
            <Route path="/chat" element={<Chat />} />
            <Route path="/connections/:id" element={<Connection />} />
            <Route path="/rules" element={<Rules />} />
            <Route path="/privacy" element={<Privacy />} />
            <Route path="*" element={<NotFound />} />
          </Routes>
        </BrowserRouter>
      </LiveProvider>
    </SessionProvider>
  );
}

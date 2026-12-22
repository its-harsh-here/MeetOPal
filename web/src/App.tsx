import { BrowserRouter, Route, Routes } from "react-router";
import { Chat } from "./chat/Chat";
import { Home } from "./home/Home";
import { NotFound, Privacy, Rules } from "./pages/Pages";
import { SessionProvider } from "./state/session";

export function App() {
  return (
    <SessionProvider>
      <BrowserRouter>
        <Routes>
          <Route path="/" element={<Home />} />
          <Route path="/chat" element={<Chat />} />
          <Route path="/rules" element={<Rules />} />
          <Route path="/privacy" element={<Privacy />} />
          <Route path="*" element={<NotFound />} />
        </Routes>
      </BrowserRouter>
    </SessionProvider>
  );
}

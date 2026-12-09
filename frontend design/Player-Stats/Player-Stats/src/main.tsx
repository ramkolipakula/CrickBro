import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter, Route, Routes } from "react-router-dom";
// prettier-ignore
import PlayerStats from "./Player-Stats.tsx";

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<PlayerStats />} />
        <Route path="/player-stats" element={<PlayerStats />} />
      </Routes>
    </BrowserRouter>
  );
}

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

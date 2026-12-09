import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter, Route, Routes } from "react-router-dom";
// prettier-ignore
import StreamPlayer from "./Stream-Player.tsx";

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<StreamPlayer />} />
        <Route path="/stream-player" element={<StreamPlayer />} />
      </Routes>
    </BrowserRouter>
  );
}

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

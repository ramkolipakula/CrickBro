import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter, Route, Routes } from "react-router-dom";
// prettier-ignore
import FollowingFeed from "./Following-Feed.tsx";

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<FollowingFeed />} />
        <Route path="/following-feed" element={<FollowingFeed />} />
      </Routes>
    </BrowserRouter>
  );
}

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

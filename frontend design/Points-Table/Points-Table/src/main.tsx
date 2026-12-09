import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { BrowserRouter, Route, Routes } from "react-router-dom";
// prettier-ignore
import PointsTable from "./Points-Table.tsx";

function App() {
  return (
    <BrowserRouter>
      <Routes>
        <Route path="/" element={<PointsTable />} />
        <Route path="/points-table" element={<PointsTable />} />
      </Routes>
    </BrowserRouter>
  );
}

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);

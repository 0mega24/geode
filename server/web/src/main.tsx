import { QueryCache, QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { StrictMode, useState } from "react";
import { createRoot } from "react-dom/client";

import { token, WrongToken } from "./api.ts";
import "./style.css";
import { GoalsTab, PatternsTab, ProgressTab, StockTab } from "./tabs.tsx";

const TABS = { Goals: GoalsTab, Stock: StockTab, Progress: ProgressTab, Patterns: PatternsTab };
type Name = keyof typeof TABS;

function App() {
  const [name, setName] = useState<Name>("Goals");
  const Tab = TABS[name];
  return (
    <>
      <nav aria-label="Pages">
        {(Object.keys(TABS) as Name[]).map((one) => (
          <button type="button" key={one} aria-current={one === name ? "page" : undefined} onClick={() => setName(one)}>
            {one}
          </button>
        ))}
      </nav>
      <main><Tab /></main>
    </>
  );
}

function Login({ wrong }: { wrong: boolean }) {
  return (
    <form
      className="card"
      onSubmit={(e) => {
        e.preventDefault();
        token.set(String(new FormData(e.currentTarget).get("token")).trim());
        location.reload();
      }}
    >
      <h2>Geode</h2>
      {wrong ? <p className="red" role="alert">The server does not know this token</p> : null}
      <label>
        Token of the server <input name="token" type="password" autoComplete="current-password" required />
      </label>{" "}
      <button type="submit">Open</button>
    </form>
  );
}

const place = document.getElementById("root");
if (!place) throw new Error("index.html has no #root");
const root = createRoot(place);
const show = (wrong: boolean) => root.render(<StrictMode><Login wrong={wrong} /></StrictMode>);

const client = new QueryClient({
  queryCache: new QueryCache({
    onError: (error) => {
      if (!(error instanceof WrongToken)) return;
      token.clear();
      show(true);
    },
  }),
  defaultOptions: { queries: { refetchInterval: 60_000, retry: (n, error) => n < 2 && !(error instanceof WrongToken) } },
});

if (token.get()) {
  root.render(<StrictMode><QueryClientProvider client={client}><App /></QueryClientProvider></StrictMode>);
} else {
  show(false);
}

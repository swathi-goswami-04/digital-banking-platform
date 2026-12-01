import { useState } from "react";
import { auth } from "./api";
import { Button } from "./ui";
import AuthPage from "./pages/Auth";
import Dashboard from "./pages/Dashboard";
import Admin from "./pages/Admin";

export default function App() {
  const [authed, setAuthed] = useState(!!auth.token);
  const [tab, setTab] = useState<"wallets" | "admin">("wallets");
  if (!authed) return <AuthPage onLogin={() => setAuthed(true)} />;
  return (
    <div className="mx-auto max-w-5xl p-4">
      <header className="mb-6 flex items-center justify-between">
        <h1 className="text-xl font-bold text-indigo-700">NovaBank</h1>
        <nav className="flex gap-2">
          <Button variant={tab === "wallets" ? "primary" : "outline"} onClick={() => setTab("wallets")}>Wallets</Button>
          {auth.role === "ADMIN" && <Button variant={tab === "admin" ? "primary" : "outline"} onClick={() => setTab("admin")}>Admin</Button>}
          <Button variant="outline" onClick={() => { auth.set(null); setAuthed(false); }}>Log out</Button>
        </nav>
      </header>
      {tab === "wallets" ? <Dashboard /> : <Admin />}
    </div>
  );
}

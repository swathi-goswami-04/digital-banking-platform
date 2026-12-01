import { FormEvent, useState } from "react";
import { api, auth } from "../api";
import { Button, Card, Input, Msg } from "../ui";

export default function AuthPage({ onLogin }: { onLogin: () => void }) {
  const [mode, setMode] = useState<"login" | "register">("login");
  const [f, setF] = useState({ email: "", password: "", fullName: "", doc: "" });
  const [err, setErr] = useState(""); const [ok, setOk] = useState("");
  const set = (k: keyof typeof f) => (e: React.ChangeEvent<HTMLInputElement>) => setF({ ...f, [k]: e.target.value });

  async function submit(e: FormEvent) {
    e.preventDefault(); setErr(""); setOk("");
    try {
      if (mode === "register") {
        await api.register(f.email, f.password, f.fullName);
        const { token } = await api.login(f.email, f.password); auth.set(token);
        await api.kyc(f.doc);                       // simulated KYC right after sign-up
      } else {
        auth.set((await api.login(f.email, f.password)).token);
      }
      onLogin();
    } catch (x) { auth.set(null); setErr((x as Error).message); }
  }
  return (
    <div className="mx-auto mt-24 max-w-sm">
      <Card title={mode === "login" ? "Sign in" : "Create account + KYC"}>
        <form onSubmit={submit} className="space-y-3">
          {mode === "register" && <Input placeholder="Full name" value={f.fullName} onChange={set("fullName")} required />}
          <Input type="email" placeholder="Email" value={f.email} onChange={set("email")} required />
          <Input type="password" placeholder="Password (8+ chars)" value={f.password} onChange={set("password")} required />
          {mode === "register" && <Input placeholder="ID document number (10+ chars)" value={f.doc} onChange={set("doc")} required />}
          <Msg err={err} ok={ok} />
          <Button className="w-full">{mode === "login" ? "Sign in" : "Register"}</Button>
        </form>
        <button className="mt-3 text-sm text-indigo-600" onClick={() => setMode(mode === "login" ? "register" : "login")}>
          {mode === "login" ? "New here? Register" : "Have an account? Sign in"}
        </button>
      </Card>
    </div>
  );
}

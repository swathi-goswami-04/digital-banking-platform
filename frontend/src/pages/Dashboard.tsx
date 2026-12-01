import { useCallback, useEffect, useRef, useState } from "react";
import { api, Entry, Wallet } from "../api";
import Recurring from "./Recurring";
import { Badge, Button, Card, Input, Msg, inr } from "../ui";

export default function Dashboard() {
  const [wallets, setWallets] = useState<Wallet[]>([]);
  const [sel, setSel] = useState<string>("");
  const [history, setHistory] = useState<Entry[]>([]);
  const [amount, setAmount] = useState(""); const [to, setTo] = useState("");
  const [email, setEmail] = useState(""); const [recipient, setRecipient] = useState<{ fullName: string } | null>(null);
  const [err, setErr] = useState(""); const [ok, setOk] = useState("");
  const idemKey = useRef(crypto.randomUUID());   // reused on retry, rotated after success
  const wallet = wallets.find(w => w.id === sel);

  const load = useCallback(async () => {
    const w = await api.wallets(); setWallets(w);
    const id = sel || w[0]?.id || ""; setSel(id);
    setHistory(id ? await api.transactions(id) : []);
  }, [sel]);
  useEffect(() => { load().catch(e => setErr(e.message)); }, [load]);

  const run = (fn: () => Promise<unknown>, done: string, rotate = false) => async () => {
    setErr(""); setOk("");
    try { await fn(); setOk(done); setAmount(""); if (rotate) { setTo(""); setRecipient(null); setEmail(""); idemKey.current = crypto.randomUUID(); } await load(); }
    catch (e) { setErr((e as Error).message); }
  };
  async function find() {
    setErr(""); setOk(""); setRecipient(null); setTo("");
    try { const r = await api.recipient(email); setRecipient(r); setTo(r.walletId); }
    catch (e) { setErr((e as Error).message); }
  }
  const amt = Number(amount);

  return (
    <div className="grid gap-4 md:grid-cols-3">
      <Card title="My wallets" className="md:col-span-1">
        <ul className="space-y-2">
          {wallets.map(w => (
            <li key={w.id}>
              <button onClick={() => setSel(w.id)} className={`w-full rounded-lg border p-3 text-left ${w.id === sel ? "border-indigo-500 bg-indigo-50" : "border-slate-200"}`}>
                <div className="text-lg font-semibold">{inr(w.balance)}</div>
                <div className="flex items-center justify-between text-xs text-slate-500"><span>{w.id.slice(0, 8)}…</span>
                  <Badge tone={w.status === "ACTIVE" ? "green" : "red"}>{w.status}</Badge></div>
              </button>
            </li>
          ))}
        </ul>
        <Button className="mt-3 w-full" variant="outline" onClick={run(api.createWallet, "Wallet created")}>+ New wallet</Button>
      </Card>

      <div className="space-y-4 md:col-span-2">
        {wallet && (
          <Card title="Actions">
            <p className="mb-2 break-all text-xs text-slate-500">Wallet ID (share to receive money): <b>{wallet.id}</b></p>
            <div className="flex flex-wrap gap-2">
              <Input type="number" min="0" placeholder="Amount (₹)" value={amount} onChange={e => setAmount(e.target.value)} className="max-w-40" />
              <Button disabled={!amt} onClick={run(() => api.topup(wallet.id, amt), "Money added")}>Add money</Button>
              <Button disabled={!amt} variant="outline" onClick={run(() => api.withdraw(wallet.id, amt), "Withdrawal done")}>Withdraw</Button>
              <Button variant={wallet.status === "ACTIVE" ? "danger" : "outline"}
                onClick={run(() => api.setFrozen(wallet.id, wallet.status === "ACTIVE"), wallet.status === "ACTIVE" ? "Wallet frozen" : "Wallet unfrozen")}>
                {wallet.status === "ACTIVE" ? "Freeze" : "Unfreeze"}</Button>
            </div>
            <div className="mt-3 flex flex-wrap gap-2">
              <Input type="email" placeholder="Recipient email" value={email} onChange={e => { setEmail(e.target.value); setRecipient(null); setTo(""); }} className="flex-1" />
              <Button variant="outline" disabled={!email} onClick={find}>Find</Button>
              <Button disabled={!amt || !to} onClick={run(() => api.transfer(wallet.id, to, amt, idemKey.current), "Transfer complete", true)}>
                {recipient ? `Send to ${recipient.fullName}` : "Send"}</Button>
            </div>
            <div className="mt-2"><Msg err={err} ok={ok} /></div>
          </Card>
        )}
        {wallet && (
          <Card title="Transactions">
            <div className="mb-2 text-right"><Button variant="outline" onClick={() => api.statement(wallet.id)}>Download statement (CSV)</Button></div>
            <table className="w-full text-sm">
              <thead><tr className="text-left text-slate-500"><th>Date</th><th>Kind</th><th>Ref</th><th className="text-right">Amount</th></tr></thead>
              <tbody>{history.map(e => (
                <tr key={e.id} className="border-t border-slate-100">
                  <td>{new Date(e.createdAt).toLocaleString()}</td><td>{e.kind}</td><td className="font-mono text-xs">{e.txRef.slice(0, 12)}</td>
                  <td className={`text-right font-medium ${e.type === "CREDIT" ? "text-emerald-600" : "text-rose-600"}`}>{e.type === "CREDIT" ? "+" : "−"}{inr(e.amount)}</td>
                </tr>))}
                {!history.length && <tr><td colSpan={4} className="py-4 text-center text-slate-400">No transactions yet</td></tr>}
              </tbody>
            </table>
          </Card>
        )}
        {wallet && <Recurring walletId={wallet.id} />}
        {!wallet && <Card><p className="text-slate-500">Create your first wallet to get started.</p></Card>}
      </div>
    </div>
  );
}

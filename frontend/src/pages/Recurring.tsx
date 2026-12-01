import { useCallback, useEffect, useState } from "react";
import { api, RecurringPayment } from "../api";
import { Badge, Button, Card, Input, Msg, inr } from "../ui";

export default function Recurring({ walletId }: { walletId: string }) {
  const [items, setItems] = useState<RecurringPayment[]>([]);
  const [to, setTo] = useState(""); const [amount, setAmount] = useState(""); const [days, setDays] = useState("30");
  const [err, setErr] = useState("");
  const load = useCallback(() => api.recurring().then(r => setItems(r.filter(x => x.fromWalletId === walletId))), [walletId]);
  useEffect(() => { load().catch(e => setErr(e.message)); }, [load]);

  async function add() {
    setErr("");
    try { await api.createRecurring(walletId, to, Number(amount), Number(days)); setTo(""); setAmount(""); await load(); }
    catch (e) { setErr((e as Error).message); }
  }
  return (
    <Card title="Recurring payments">
      <div className="flex flex-wrap gap-2">
        <Input placeholder="Recipient wallet ID" value={to} onChange={e => setTo(e.target.value.trim())} className="flex-1" />
        <Input type="number" min="1" placeholder="₹" value={amount} onChange={e => setAmount(e.target.value)} className="w-24" />
        <Input type="number" min="1" value={days} onChange={e => setDays(e.target.value)} className="w-20" title="Every N days" />
        <Button disabled={!to || !Number(amount)} onClick={add}>Schedule</Button>
      </div>
      <Msg err={err} />
      <ul className="mt-3 space-y-2 text-sm">
        {items.map(p => (
          <li key={p.id} className="flex items-center justify-between rounded-md border border-slate-200 p-2">
            <span>{inr(p.amount)} every {p.intervalDays}d → <span className="font-mono text-xs">{p.toWalletId.slice(0, 8)}…</span> · next {new Date(p.nextRun).toLocaleDateString()}</span>
            <span className="flex items-center gap-2">
              <Badge tone={p.active ? "green" : "gray"}>{p.active ? "ACTIVE" : "PAUSED"}</Badge>
              {p.active && <Button variant="outline" onClick={() => api.cancelRecurring(p.id).then(load)}>Cancel</Button>}
            </span>
          </li>))}
        {!items.length && <li className="text-slate-400">No recurring payments for this wallet</li>}
      </ul>
    </Card>
  );
}

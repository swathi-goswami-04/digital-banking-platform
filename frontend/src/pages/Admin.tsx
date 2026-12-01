import { useEffect, useState } from "react";
import { api, Entry } from "../api";
import { Badge, Card, Msg, inr } from "../ui";

export default function Admin() {
  const [stats, setStats] = useState<Record<string, number>>({});
  const [users, setUsers] = useState<Awaited<ReturnType<typeof api.adminUsers>>>([]);
  const [sus, setSus] = useState<Entry[]>([]); const [err, setErr] = useState("");
  useEffect(() => {
    Promise.all([api.adminStats(), api.adminUsers(), api.adminSuspicious()])
      .then(([s, u, x]) => { setStats(s); setUsers(u); setSus(x); }).catch(e => setErr(e.message));
  }, []);
  return (
    <div className="space-y-4">
      <Msg err={err} />
      <div className="grid grid-cols-2 gap-4 md:grid-cols-4">
        {Object.entries(stats).map(([k, v]) => (
          <Card key={k}><div className="text-2xl font-bold">{v}</div><div className="text-xs uppercase text-slate-500">{k}</div></Card>))}
      </div>
      <Card title="Suspicious activity (large debits)">
        <table className="w-full text-sm"><tbody>
          {sus.map(e => <tr key={e.id} className="border-t border-slate-100"><td>{new Date(e.createdAt).toLocaleString()}</td><td>{e.kind}</td><td className="font-mono text-xs">{e.txRef.slice(0, 12)}</td><td className="text-right text-rose-600">{inr(e.amount)}</td></tr>)}
          {!sus.length && <tr><td className="py-3 text-center text-slate-400">Nothing flagged</td></tr>}
        </tbody></table>
      </Card>
      <Card title="Users">
        <table className="w-full text-sm"><tbody>
          {users.map(u => <tr key={u.id} className="border-t border-slate-100"><td>{u.fullName}</td><td>{u.email}</td>
            <td><Badge tone={u.kycStatus === "VERIFIED" ? "green" : "gray"}>{u.kycStatus}</Badge></td><td>{u.role}</td></tr>)}
        </tbody></table>
      </Card>
    </div>
  );
}

export type Wallet = { id: string; balance: number; status: "ACTIVE" | "FROZEN" };
export type RecurringPayment = { id: string; fromWalletId: string; toWalletId: string; amount: number; intervalDays: number; nextRun: string; active: boolean };
export type Entry = { id: string; txRef: string; type: "DEBIT" | "CREDIT"; kind: string; amount: number; createdAt: string };

export const auth = {
  get token() { return localStorage.getItem("token"); },
  set(t: string | null) { t ? localStorage.setItem("token", t) : localStorage.removeItem("token"); },
  get role(): string | null {
    const t = this.token; if (!t) return null;
    try { return JSON.parse(atob(t.split(".")[1].replace(/-/g, "+").replace(/_/g, "/"))).role; } catch { return null; }
  },
};

async function raw(path: string, init: RequestInit = {}, headers: Record<string, string> = {}) {
  const res = await fetch("/api" + path, {
    ...init,
    headers: { "Content-Type": "application/json", ...(auth.token ? { Authorization: `Bearer ${auth.token}` } : {}), ...headers },
  });
  if (!res.ok) {
    if (res.status === 401 && auth.token) { auth.set(null); location.reload(); }
    let msg = res.statusText;
    try { const b = await res.json(); msg = b.message || b.error || msg; } catch { /* ignore */ }
    throw new Error(msg);
  }
  return res;
}
const json = async <T,>(p: string, init?: RequestInit, h?: Record<string, string>) => {
  const r = await raw(p, init, h); const t = await r.text(); return (t ? JSON.parse(t) : null) as T;
};
const post = <T,>(p: string, body?: unknown, h?: Record<string, string>) =>
  json<T>(p, { method: "POST", body: body === undefined ? undefined : JSON.stringify(body) }, h);

export const api = {
  register: (email: string, password: string, fullName: string) => post("/auth/register", { email, password, fullName }),
  login: (email: string, password: string) => post<{ token: string }>("/auth/login", { email, password }),
  kyc: (documentNumber: string) => post("/auth/kyc", { documentNumber }),
  wallets: () => json<Wallet[]>("/wallets"),
  createWallet: () => post<Wallet>("/wallets"),
  topup: (id: string, amount: number) => post(`/wallets/${id}/topup`, { amount }),
  withdraw: (id: string, amount: number) => post(`/wallets/${id}/withdraw`, { amount }),
  setFrozen: (id: string, frozen: boolean) => post(`/wallets/${id}/${frozen ? "freeze" : "unfreeze"}`),
  transactions: (id: string) => json<Entry[]>(`/wallets/${id}/transactions`),
  transfer: (from: string, to: string, amount: number, key: string) =>
    post<{ txRef: string }>("/transfers", { fromWalletId: from, toWalletId: to, amount }, { "Idempotency-Key": key }),
  statement: async (id: string) => {
    const blob = await (await raw(`/wallets/${id}/statement`)).blob();
    const a = document.createElement("a"); a.href = URL.createObjectURL(blob); a.download = "statement.csv"; a.click();
  },
  recipient: (email: string) => json<{ fullName: string; walletId: string }>(`/recipients?email=${encodeURIComponent(email)}`),
  recurring: () => json<RecurringPayment[]>("/recurring"),
  createRecurring: (from: string, to: string, amount: number, intervalDays: number) =>
    post("/recurring", { fromWalletId: from, toWalletId: to, amount, intervalDays }),
  cancelRecurring: (id: string) => json(`/recurring/${id}`, { method: "DELETE" }),
  adminStats: () => json<Record<string, number>>("/admin/stats"),
  adminUsers: () => json<{ id: string; email: string; fullName: string; kycStatus: string; role: string }[]>("/admin/users"),
  adminSuspicious: () => json<Entry[]>("/admin/suspicious"),
};

import { ButtonHTMLAttributes, InputHTMLAttributes, ReactNode } from "react";

export const Card = ({ title, children, className = "" }: { title?: string; children: ReactNode; className?: string }) => (
  <section className={`rounded-xl border border-slate-200 bg-white p-5 shadow-sm ${className}`}>
    {title && <h2 className="mb-3 text-sm font-semibold uppercase tracking-wide text-slate-500">{title}</h2>}
    {children}
  </section>
);
export const Button = ({ variant = "primary", className = "", ...p }: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: "primary" | "outline" | "danger" }) => {
  const v = { primary: "bg-indigo-600 text-white hover:bg-indigo-700", outline: "border border-slate-300 hover:bg-slate-100", danger: "bg-rose-600 text-white hover:bg-rose-700" }[variant];
  return <button {...p} className={`rounded-md px-3 py-2 text-sm font-medium disabled:opacity-50 ${v} ${className}`} />;
};
export const Input = (p: InputHTMLAttributes<HTMLInputElement>) => (
  <input {...p} className={`w-full rounded-md border border-slate-300 px-3 py-2 text-sm outline-none focus:ring-2 focus:ring-indigo-500 ${p.className ?? ""}`} />
);
export const Badge = ({ tone, children }: { tone: "green" | "red" | "gray"; children: ReactNode }) => (
  <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${{ green: "bg-emerald-100 text-emerald-700", red: "bg-rose-100 text-rose-700", gray: "bg-slate-100 text-slate-600" }[tone]}`}>{children}</span>
);
export const inr = (n: number) => new Intl.NumberFormat("en-IN", { style: "currency", currency: "INR" }).format(n);
export const Msg = ({ err, ok }: { err?: string; ok?: string }) =>
  err ? <p className="text-sm text-rose-600">{err}</p> : ok ? <p className="text-sm text-emerald-600">{ok}</p> : null;

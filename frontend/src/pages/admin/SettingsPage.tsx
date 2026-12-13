import React, { useEffect, useState } from "react";
import { apiClient, unwrap, ApiProblemError } from "../../api";
import type { components } from "../../api/schema";

type AppSettings = components["schemas"]["AppSettings"];
type TermsVersion = components["schemas"]["TermsVersion"];

export const SettingsPage: React.FC = () => {
  const [settings, setSettings] = useState<AppSettings | null>(null);
  const [terms, setTerms] = useState<TermsVersion[]>([]);

  const [cancellationHours, setCancellationHours] = useState("12");
  const [arrivalMinutes, setArrivalMinutes] = useState("10");
  const [bookingHorizonDays, setBookingHorizonDays] = useState("7");
  const [currency, setCurrency] = useState("RON");
  const [newTermsBody, setNewTermsBody] = useState("");

  const [error, setError] = useState<string | null>(null);
  const [info, setInfo] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    let cancelled = false;
    Promise.all([
      unwrap(apiClient.GET("/app/settings")),
      unwrap(apiClient.GET("/admin/terms")),
    ])
      .then(([settingsData, termsData]) => {
        if (cancelled) return;
        setSettings(settingsData);
        setCancellationHours(String(settingsData.cancellationHours));
        setArrivalMinutes(String(settingsData.arrivalMinutes));
        setBookingHorizonDays(String(settingsData.bookingHorizonDays));
        setCurrency(settingsData.currency);
        setTerms(termsData);
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setError(
            err instanceof Error ? err.message : "Nu s-au putut încărca setările.",
          );
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const handleSaveSettings = async (e: React.FormEvent) => {
    e.preventDefault();
    setError(null);
    setInfo(null);
    setBusy(true);
    try {
      const updated = await unwrap(
        apiClient.PATCH("/admin/settings", {
          body: {
            cancellationHours: Number(cancellationHours),
            arrivalMinutes: Number(arrivalMinutes),
            bookingHorizonDays: Number(bookingHorizonDays),
            currency: currency.trim().toUpperCase(),
          },
        }),
      );
      setSettings(updated);
      setInfo("Setările au fost salvate.");
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la salvarea setărilor.",
      );
    } finally {
      setBusy(false);
    }
  };

  const handlePublishTerms = async () => {
    setError(null);
    setInfo(null);
    setBusy(true);
    try {
      await unwrap(
        apiClient.POST("/admin/terms", { body: { body: newTermsBody } }),
      );
      const updated = await unwrap(apiClient.GET("/admin/terms"));
      setTerms(updated);
      setNewTermsBody("");
      setInfo("Versiune nouă de termeni publicată.");
    } catch (err) {
      setError(
        err instanceof ApiProblemError
          ? err.detail ?? err.message
          : "Eroare la publicarea termenilor.",
      );
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-6">
      {error && (
        <div className="rounded-xl border border-rose-700/60 bg-rose-950/50 px-4 py-3 text-sm text-rose-300">
          {error}
        </div>
      )}
      {info && (
        <div className="rounded-xl border border-emerald-700/60 bg-emerald-950/50 px-4 py-3 text-sm text-emerald-300">
          {info}
        </div>
      )}

      {/* Setări globale */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-4 text-base font-bold text-white">Setări globale</h2>
        <form
          onSubmit={handleSaveSettings}
          className="grid grid-cols-1 gap-4 sm:grid-cols-2"
        >
          <label className="block text-xs font-semibold text-slate-400">
            Ore pentru anulare gratuită (cancellation_hours)
            <input
              type="number"
              min={0}
              value={cancellationHours}
              onChange={(e) => setCancellationHours(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Minute înainte pentru acces (arrival_minutes)
            <input
              type="number"
              min={0}
              value={arrivalMinutes}
              onChange={(e) => setArrivalMinutes(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Zile în avans pentru rezervare (booking_horizon_days)
            <input
              type="number"
              min={1}
              value={bookingHorizonDays}
              onChange={(e) => setBookingHorizonDays(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <label className="block text-xs font-semibold text-slate-400">
            Monedă (currency, ISO 4217)
            <input
              type="text"
              maxLength={3}
              value={currency}
              onChange={(e) => setCurrency(e.target.value)}
              className="mt-1 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
            />
          </label>
          <div className="sm:col-span-2">
            <button
              type="submit"
              disabled={busy || !settings}
              className="rounded-xl border border-[#4a80bd] px-5 py-2 text-sm font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624] disabled:opacity-50"
            >
              Salvează setările
            </button>
          </div>
        </form>
      </section>

      {/* Termeni și condiții */}
      <section className="rounded-2xl border border-slate-700/60 bg-[#162235] p-5 shadow-sm">
        <h2 className="mb-4 text-base font-bold text-white">
          Termeni și condiții
        </h2>

        <label className="mb-2 block text-xs font-semibold text-slate-400">
          Versiune nouă
        </label>
        <textarea
          value={newTermsBody}
          onChange={(e) => setNewTermsBody(e.target.value)}
          rows={6}
          placeholder="Textul noii versiuni a termenilor și condițiilor..."
          className="mb-3 w-full rounded-xl border border-slate-700/60 bg-[#0f1826] px-3 py-2 text-sm text-slate-100"
        />
        <button
          type="button"
          disabled={busy || !newTermsBody.trim()}
          onClick={() => void handlePublishTerms()}
          className="mb-5 rounded-xl border border-[#4a80bd] px-5 py-2 text-sm font-semibold text-[#79b4f5] transition hover:bg-[#64a3e8] hover:text-[#0c1624] disabled:opacity-50"
        >
          Publică versiune nouă
        </button>

        <h3 className="mb-2 text-xs font-semibold text-slate-400">
          Istoric versiuni
        </h3>
        <ul className="divide-y divide-slate-800/80 text-sm">
          {terms.map((t) => (
            <li key={t.id} className="py-2.5">
              <div className="flex items-center justify-between gap-2">
                <span className="text-slate-200">
                  Versiunea #{t.id}
                  {t.isCurrent && (
                    <span className="ml-2 inline-flex items-center rounded-full bg-emerald-950/90 px-2 py-0.5 text-[11px] font-semibold text-emerald-400 border border-emerald-700/40">
                      curentă
                    </span>
                  )}
                </span>
                <span className="text-xs text-slate-500">
                  {new Date(t.publishedAt).toLocaleString("ro-RO", {
                    dateStyle: "short",
                    timeStyle: "short",
                  })}
                </span>
              </div>
              <p className="mt-1 line-clamp-2 text-xs text-slate-500">{t.body}</p>
            </li>
          ))}
        </ul>
      </section>
    </div>
  );
};

export default SettingsPage;

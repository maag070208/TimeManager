import { useEffect, useState } from "react";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { ITAlert, ITBadget, ITButton, ITCard, ITInput, ITText, ITTextarea, ITToast } from "@axzydev/axzy_ui_system";
import { ITPage } from "@shared/ui/page";
import { ITSearchSelect } from "@shared/ui/it-search-select";
import { LuCalculator, LuClock, LuPercent, LuReceipt, LuSave, LuShieldCheck, LuWallet } from "react-icons/lu";
import { payrollApi } from "@entities/payroll";
import { HelpTip } from "@shared/ui/help-tip";
import type { PayrollIsrBracket, PayrollImssRate, PayrollSettings } from "@entities/payroll";
import PayrollPositionsPanel from "@features/payroll/payroll-positions/ui/PayrollPositionsPanel";
import { TabBar } from "@shared/ui/tab-bar";
import { PayrollGuide } from "@features/payroll/payroll-guide";
import { errorMessage, UserMessageError } from "@shared/api/errors";
import { useTranslation } from "react-i18next";

const todayKey = () => new Date().toISOString().slice(0, 10);

type FormState = Omit<PayrollSettings, "isrBrackets" | "imssRates"> & {
  isrBracketsText: string;
  imssRatesText: string;
};

const fromSettings = (settings: PayrollSettings): FormState => ({
  ...settings,
  isrBracketsText: JSON.stringify(settings.isrBrackets ?? [], null, 2),
  imssRatesText: JSON.stringify(settings.imssRates ?? [], null, 2),
});

/** Configuración fiscal y de prestaciones por cliente; todo es editable. */
export default function PayrollSettingsPage() {
  const { t } = useTranslation("payroll", { keyPrefix: "settings" });
  const [tab, setTab] = useState<"positions" | "settings">("positions");
  const [form, setForm] = useState<FormState | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [toast, setToast] = useState<string | null>(null);
  const [saving, setSaving] = useState(false);
  const [calc, setCalc] = useState({ daysWorked: 6, overtimeDoubleHours: 9, includeAguinaldo: true });
  const [result, setResult] = useState<Awaited<ReturnType<typeof payrollApi.calculate>> | null>(null);

  useEffect(() => {
    payrollApi
      .settings()
      .then((settings) => setForm(fromSettings(settings)))
      .catch((cause) => setError(errorMessage(cause, t("errors.load"))));
  }, [t]);

  const set = <K extends keyof FormState>(key: K, value: FormState[K]) =>
    setForm((prev) => (prev ? { ...prev, [key]: value } : prev));

  /** Lo que hay en pantalla, listo para el API (las tablas ISR/IMSS van como JSON). */
  const settingsOf = (current: FormState) => {
    let isrBrackets: PayrollIsrBracket[] | null = null;
    let imssRates: PayrollImssRate[] | null = null;
    try {
      isrBrackets = JSON.parse(current.isrBracketsText) as PayrollIsrBracket[];
      imssRates = JSON.parse(current.imssRatesText) as PayrollImssRate[];
    } catch {
      throw new UserMessageError(t("errors.tables"));
    }
    const { isrBracketsText: _a, imssRatesText: _b, ...settings } = current;
    return { ...settings, isrBrackets, imssRates };
  };

  const save = async () => {
    if (!form) return;
    setSaving(true);
    setError(null);
    try {
      const saved = await payrollApi.updateSettings(settingsOf(form));
      setForm(fromSettings(saved));
      setToast(t("saved"));
    } catch (cause) {
      setError(errorMessage(cause, t("errors.save")));
    } finally {
      setSaving(false);
    }
  };

  const calculate = async () => {
    if (!form) return;
    setResult(null);
    try {
      setResult(
        await payrollApi.calculate({
          periodStart: todayKey(),
          periodEnd: todayKey(),
          daysWorked: calc.daysWorked,
          overtimeDoubleHours: calc.overtimeDoubleHours,
          includeAguinaldo: calc.includeAguinaldo,
          daysWorkedYear: 365,
          draft: settingsOf(form),
        })
      );
    } catch (cause) {
      setError(errorMessage(cause, t("errors.calculate")));
    }
  };

  if (!form) {
    return (
      <ITPage title={t("title")} icon={<LuWallet size={20} />} maxWidth="7xl">
        {error ? <ITAlert variant="error">{error}</ITAlert> : <ContentSkeleton />}
      </ITPage>
    );
  }

  const configured = Boolean(form.defaultDailySalary && form.defaultDailySalary > 0);
  const hour = configured ? (form.defaultDailySalary ?? 0) / Math.max(1, form.overtimeHourlyDivisor) : 0;
  const weekly = (form.defaultDailySalary ?? 0) * 6;
  const doubleCapAmount = hour * 2 * form.overtimeDoubleHoursPerWeek;
  const money = (value: number) => value.toLocaleString("es-MX", { style: "currency", currency: "MXN" });

  const field = (key: keyof FormState) => (
    <ITInput
      name={String(key)}
      label={t(`fields.${String(key)}` as never)}
      type="number"
      value={form[key] === null || form[key] === undefined ? "" : String(form[key])}
      onChange={(event) => set(key, (event.target.value === "" ? null : Number(event.target.value)) as FormState[typeof key])}
    />
  );
  const fieldInt = (key: keyof FormState) => (
    <ITInput
      name={String(key)}
      label={t(`fields.${String(key)}` as never)}
      type="number"
      value={String(form[key] ?? 0)}
      onChange={(event) => set(key, Number(event.target.value) as FormState[typeof key])}
    />
  );
  const grid = (cols = 240) => ({ gridTemplateColumns: `repeat(auto-fit, minmax(${cols}px, 1fr))` });

  return (
    <ITPage
      className="min-w-full! max-w-none!"
      title={t("title")}
      description={t("description")}
      icon={<LuWallet size={20} />}
      actions={
        <div className="lg:hidden">
          <ITButton variant="filled" color="primary" onClick={() => void save()} disabled={saving} className="tm-save-button text-[12.5px] font-semibold shadow-none">
            <LuSave size={14} className="mr-1.5" />
            {saving ? t("saving") : t("save")}
          </ITButton>
        </div>
      }
    >
      <div className="mb-4">
        <TabBar
          items={[
            { id: "positions", label: t("tabs.positions") },
            { id: "settings", label: t("tabs.settings") },
          ]}
          value={tab}
          onChange={(value) => setTab(value as typeof tab)}
        />
      </div>
      <div className="mb-4">
        <PayrollGuide section={tab} />
      </div>
      {tab === "positions" ? <PayrollPositionsPanel /> : (
      <div className="grid items-start gap-4 pb-12 lg:grid-cols-12">
        {error && (
          <div className="lg:col-span-12">
            <ITAlert variant="error" dismissible onDismiss={() => setError(null)}>
              {error}
            </ITAlert>
          </div>
        )}

        {/* Columna principal */}
        <div className="flex flex-col gap-4 lg:col-span-8">
          <ITCard className="lg:col-span-8" contentClassName="!p-0">
            <div className="tm-hero-card rounded-2xl px-5 py-4 text-slate-900">
              <div className="flex flex-wrap items-center justify-between gap-3">
                <div>
                  <ITText className="!text-[11px] font-semibold uppercase tracking-[0.08em] !text-slate-500">
                    {t("hero.label")}
                  </ITText>
                  <ITText className="!text-2xl font-extrabold !text-slate-900">
                    {configured ? money(form.defaultDailySalary ?? 0) : t("hero.configure")}
                  </ITText>
                  <ITText className="!text-[12px] !text-slate-600">
                    {configured
                      ? t("hero.perHour", { hour: money(hour), week: money(weekly) })
                      : t("hero.noSalary")}
                  </ITText>
                </div>
                <ITBadget color={configured ? "success" : "warning"} size="sm">
                  {configured ? t("hero.ready") : t("hero.missing")}
                </ITBadget>
              </div>
              <div className="mt-3 grid gap-2" style={grid(150)}>
                {[
                  { label: t("hero.hour"), value: money(hour), icon: <LuClock size={13} /> },
                  { label: t("hero.doubleCap"), value: `${form.overtimeDoubleHoursPerWeek} h · ${money(doubleCapAmount)}`, icon: <LuCalculator size={13} /> },
                  { label: t("hero.aguinaldo"), value: t("hero.aguinaldoDays", { count: form.aguinaldoDays }), icon: <LuReceipt size={13} /> },
                  { label: t("hero.ptu"), value: `${form.ptuRatePct}%`, icon: <LuPercent size={13} /> },
                ].map((item) => (
                  <div key={item.label} className="rounded-xl bg-white/60 px-3 py-2">
                    <span className="flex items-center gap-1 text-[10.5px] font-semibold uppercase tracking-wide text-white/60">
                      {item.icon} {item.label}
                    </span>
                    <span className="block text-[14px] font-bold tabular-nums text-slate-900">{item.value}</span>
                  </div>
                ))}
              </div>
            </div>
            <div className="grid gap-3 p-4" style={grid(200)}>
              {field("defaultDailySalary")}
              {field("sbcDaily")}
              {field("umaDaily")}
              {fieldInt("overtimeHourlyDivisor")}
            </div>
          </ITCard>

          <ITCard contentClassName="!p-5">
            <div className="flex items-center gap-2">
              <LuClock size={16} className="text-slate-500" />
              <ITText className="font-bold">{t("overtime.title")}</ITText>
              <HelpTip text={t("overtime.help")} />
            </div>
            <div className="mt-3 grid gap-3" style={grid(200)}>
              {fieldInt("overtimeDoubleHoursPerWeek")}
              {field("overtimeDoubleMultiplier")}
              {field("overtimeTripleMultiplier")}
            </div>
            <ITText muted className="mt-2 block !text-[11px]">
              {t("overtime.note")}
            </ITText>
          </ITCard>

          <ITCard contentClassName="!p-5">
            <div className="flex items-center gap-2">
              <LuReceipt size={16} className="text-slate-500" />
              <ITText className="font-bold">{t("benefits.title")}</ITText>
              <HelpTip text={t("benefits.help")} />
            </div>
            <div className="mt-3 grid gap-3" style={grid(200)}>
              {fieldInt("aguinaldoDays")}
              {field("aguinaldoExemptUmas")}
              {field("vacationPremiumPct")}
              {field("primaVacacionalExemptUmas")}
              {field("valesMonthly")}
              {field("valesExemptMonthly")}
              {field("fondoAhorroPct")}
              {field("fondoAhorroCapMonthly")}
              {field("fondoAhorroExemptMonthly")}
              {field("ptuRatePct")}
            </div>
          </ITCard>

          <ITCard contentClassName="!p-5">
            <div className="flex items-center gap-2">
              <LuShieldCheck size={16} className="text-slate-500" />
              <ITText className="font-bold">{t("severance.title")}</ITText>
              <HelpTip text={t("severance.help")} />
            </div>
            <div className="mt-3 grid gap-3" style={grid(200)}>
              {fieldInt("primaAntiguedadDaysPerYear")}
              {field("primaAntiguedadCapDaily")}
              {field("severanceMonths")}
              {fieldInt("severanceDaysPerYear")}
            </div>
          </ITCard>

          <ITCard contentClassName="!p-5">
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <LuPercent size={16} className="text-slate-500" />
                <ITText className="font-bold">{t("taxes.title")}</ITText>
                <HelpTip text={t("taxes.help")} />
              </div>
              <div className="flex gap-2">
                <ITBadget color={form.isrEnabled ? "success" : "gray"} size="sm">{form.isrEnabled ? t("taxes.isrOn") : t("taxes.isrOff")}</ITBadget>
                <ITBadget color={form.imssEnabled ? "success" : "gray"} size="sm">{form.imssEnabled ? t("taxes.imssOn") : t("taxes.imssOff")}</ITBadget>
              </div>
            </div>
            <div className="mt-3 grid gap-3" style={grid(200)}>
              <ITSearchSelect
                name="isrEnabled"
                label={t("fields.isrEnabled")}
                value={form.isrEnabled ? "true" : "false"}
                onChange={(event) => set("isrEnabled", event.target.value === "true")}
                options={[{ value: "false", label: t("taxes.no") }, { value: "true", label: t("taxes.yes") }]}
              />
              {field("isrSubsidyMonthly")}
              <ITSearchSelect
                name="imssEnabled"
                label={t("fields.imssEnabled")}
                value={form.imssEnabled ? "true" : "false"}
                onChange={(event) => set("imssEnabled", event.target.value === "true")}
                options={[{ value: "false", label: t("taxes.no") }, { value: "true", label: t("taxes.yes") }]}
              />
            </div>
            <div className="mt-3 grid gap-3" style={grid(280)}>
              <ITTextarea
                name="isrBrackets"
                label={t("fields.isrBrackets")}
                rows={6}
                value={form.isrBracketsText}
                onChange={(value) => set("isrBracketsText", value)}
              />
              <ITTextarea
                name="imssRates"
                label={t("fields.imssRates")}
                rows={6}
                value={form.imssRatesText}
                onChange={(value) => set("imssRatesText", value)}
              />
            </div>
          </ITCard>
        </div>

        {/* Panel bento derecho */}
        <aside className="flex flex-col gap-4 lg:col-span-4 lg:sticky lg:top-4">
          <ITCard contentClassName="!p-5">
            <ITText className="font-bold">{t("summary.title")}</ITText>
            <div className="mt-3 grid gap-2" style={grid(140)}>
              <div className="rounded-xl bg-slate-50 p-3">
                <ITText muted className="!text-[10.5px] font-semibold uppercase">{t("summary.salary")}</ITText>
                <ITText className="!text-lg font-extrabold tabular-nums">{configured ? money(form.defaultDailySalary ?? 0) : "—"}</ITText>
              </div>
              <div className="rounded-xl bg-slate-50 p-3">
                <ITText muted className="!text-[10.5px] font-semibold uppercase">{t("summary.hour")}</ITText>
                <ITText className="!text-lg font-extrabold tabular-nums">{configured ? money(hour) : "—"}</ITText>
              </div>
              <div className="rounded-xl bg-slate-50 p-3">
                <ITText muted className="!text-[10.5px] font-semibold uppercase">{t("summary.week")}</ITText>
                <ITText className="!text-lg font-extrabold tabular-nums">{configured ? money(weekly) : "—"}</ITText>
              </div>
              <div className="rounded-xl bg-slate-50 p-3">
                <ITText muted className="!text-[10.5px] font-semibold uppercase">{t("summary.doubles")}</ITText>
                <ITText className="!text-lg font-extrabold tabular-nums">{form.overtimeDoubleHoursPerWeek} h</ITText>
              </div>
            </div>
          </ITCard>

          <ITCard contentClassName="!p-5">
            <div className="flex items-center gap-2">
              <LuCalculator size={16} className="text-slate-500" />
              <ITText className="font-bold">{t("calc.title")}</ITText>
            </div>
            <div className="mt-3 grid gap-2" style={grid(120)}>
              <ITInput
                name="calcDays"
                label={t("calc.days")}
                type="number"
                value={String(calc.daysWorked)}
                onChange={(event) => setCalc((prev) => ({ ...prev, daysWorked: Number(event.target.value) }))}
              />
              <ITInput
                name="calcDoubleHours"
                label={t("calc.doubleHours")}
                type="number"
                value={String(calc.overtimeDoubleHours)}
                onChange={(event) => setCalc((prev) => ({ ...prev, overtimeDoubleHours: Number(event.target.value) }))}
              />
            </div>
            <label className="mt-2 flex items-center gap-2 text-[12px] text-slate-600">
              <input
                type="checkbox"
                checked={calc.includeAguinaldo}
                onChange={(event) => setCalc((prev) => ({ ...prev, includeAguinaldo: event.target.checked }))}
              />
              {t("calc.aguinaldo")}
            </label>
            <ITButton variant="outlined" color="primary" className="mt-2 w-full" onClick={() => void calculate()}>
              {t("calc.run")}
            </ITButton>
            {result ? (
              <div className="mt-3 flex flex-col gap-1 rounded-xl bg-slate-50 p-3 text-[12.5px]">
                <ITText className="font-semibold">{t("calc.perceptions", { value: money(result.perceptions) })}</ITText>
                <ITText muted className="!text-[11.5px]">{t("calc.taxable", { taxable: money(result.taxable), exempt: money(result.exempt) })}</ITText>
                <ITText className="!text-[12px]">{t("calc.taxes", { isr: money(result.isr), imss: money(result.imssWorker) })}</ITText>
                <ITText className="!text-[15px] font-extrabold">{t("calc.net", { value: money(result.net) })}</ITText>
                <ITText muted className="!text-[11.5px]">{t("calc.employerCost", { value: money(result.employerCost) })}</ITText>
                {result.warnings.map((warning) => (
                  <ITText key={warning} muted className="!text-[11px]">{warning}</ITText>
                ))}
              </div>
            ) : (
              <ITText muted className="mt-2 block !text-[11.5px]">
                {t("calc.hint")}
              </ITText>
            )}
          </ITCard>

          <div className="hidden lg:block">
            <ITButton variant="filled" color="primary" onClick={() => void save()} disabled={saving} className="tm-save-button w-full">
              <LuSave size={14} className="mr-1.5" />
              {saving ? t("saving") : t("save")}
            </ITButton>
          </div>
        </aside>
      </div>
      )}
      {toast && <ITToast message={toast} type="success" position="bottom-center" duration={2500} onClose={() => setToast(null)} />}
    </ITPage>
  );
}

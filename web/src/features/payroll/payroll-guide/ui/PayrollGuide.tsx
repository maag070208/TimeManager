import { useEffect, useState } from "react";
import { ITButton } from "@axzydev/axzy_ui_system";
import { useTranslation } from "react-i18next";
import { TicCoach } from "@shared/ui/tic-coach";
import type { TicAnim } from "@shared/ui/tic";

type Section = "positions" | "settings";

const ANIMS: Record<Section, TicAnim[]> = {
  positions: ["idea", "point", "think", "assigned"],
  settings: ["info", "warn", "work"],
};
const HIDDEN_KEY = "tm-payroll-guide-hidden";

/** Tic explica Nómina configurable paso a paso, según la pestaña; se puede ocultar y volver a llamar. */
export default function PayrollGuide({ section }: { section: Section }) {
  const { t } = useTranslation("payroll", { keyPrefix: "guide" });
  const [hidden, setHidden] = useState(() => localStorage.getItem(HIDDEN_KEY) === "1");
  const [step, setStep] = useState(0);
  const steps = t(section, { returnObjects: true }) as Array<{ title: string; text: string }>;

  useEffect(() => setStep(0), [section]);

  const hide = (value: boolean) => {
    if (value) localStorage.setItem(HIDDEN_KEY, "1");
    else localStorage.removeItem(HIDDEN_KEY);
    setStep(0);
    setHidden(value);
  };

  if (hidden) {
    return (
      <div className="flex justify-end">
        <ITButton variant="text" color="primary" size="sm" className="tm-row-button" onClick={() => hide(false)}>
          {t("show")}
        </ITButton>
      </div>
    );
  }

  const current = steps[Math.min(step, steps.length - 1)];
  const last = step >= steps.length - 1;
  return (
    <TicCoach
      anim={ANIMS[section][step] ?? "idle"}
      title={current.title}
      text={current.text}
      progress={t("progress", { step: step + 1, total: steps.length })}
      size={80}
    >
      <div className="flex flex-wrap gap-2">
        {step > 0 && (
          <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={() => setStep(step - 1)}>
            {t("back")}
          </ITButton>
        )}
        <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" onClick={() => (last ? hide(true) : setStep(step + 1))}>
          {last ? t("done") : t("next")}
        </ITButton>
        {!last && (
          <ITButton variant="text" color="secondary" size="sm" className="tm-row-button" onClick={() => hide(true)}>
            {t("hide")}
          </ITButton>
        )}
      </div>
    </TicCoach>
  );
}

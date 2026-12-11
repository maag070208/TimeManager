import { useState } from "react";
import { ITToast } from "@axzydev/axzy_ui_system";
import { LuClockAlert } from "react-icons/lu";
import { PunchCorrections } from "@features/nom/punch-corrections";
import { ITPage } from "@shared/ui/page";

/** Correcciones de checadas: lo que el personal reporta desde Mi jornada, en una tabla para aprobar o rechazar. */
export default function PunchCorrectionsPage() {
  const [toast, setToast] = useState<string | null>(null);
  return (
    <ITPage
      title="Correcciones de checadas"
      description="Cuando alguien avisa desde Mi jornada que olvidó checar o que una hora salió mal. Tú apruebas o rechazas; la checada original siempre se conserva."
      icon={<LuClockAlert size={20} />}
      maxWidth="7xl"
    >
      <div className="flex flex-col gap-4 pb-12">
        <PunchCorrections onDone={setToast} />
      </div>
      {toast && <ITToast message={toast} type="success" position="bottom-center" duration={2800} onClose={() => setToast(null)} />}
    </ITPage>
  );
}

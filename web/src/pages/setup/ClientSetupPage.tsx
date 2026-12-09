import { useEffect } from "react";
import { useNavigate } from "react-router-dom";
import { LuSettings2 } from "react-icons/lu";
import { ITPage } from "@shared/ui/page";
import { useTenantSlug } from "@entities/user";
import { ClientSetupWizard } from "@features/tenant/client-setup";
import { markClientSetupShown } from "@shared/lib/clientSetupFlag";

/** `/settings/setup`: configuración inicial del cliente (departamentos, puestos y checada). */
export default function ClientSetupPage() {
  const navigate = useNavigate();
  const slug = useTenantSlug();

  useEffect(() => markClientSetupShown(slug), [slug]);

  return (
    <ITPage
      className="m-0! p-0! px-8! min-w-full! pb-12!"
      title="Configura tu empresa"
      description="Unos minutos para dejar los catálogos a la medida de tu empresa. Todo se guarda al momento y lo puedes cambiar después en Catálogos."
      icon={<LuSettings2 size={20} />}
      breadcrumbs={[{ label: "Inicio", onClick: () => navigate("/") }, { label: "Configura tu empresa" }]}
      backAction={() => navigate("/")}
      noPadding
    >
      <ClientSetupWizard onFinish={() => navigate("/")} />
    </ITPage>
  );
}

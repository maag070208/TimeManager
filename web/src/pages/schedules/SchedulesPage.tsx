import { ITPage } from "@shared/ui/page";
import { FaRegClock } from "react-icons/fa";
import { LuPlus, LuUserCheck } from "react-icons/lu";
import { ITButton, ITFlex, ITText } from "@axzydev/axzy_ui_system";
import { useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { SchedulesBoard } from "@features/schedule";
import { useGoBack } from "@shared/lib/useGoBack";

export default function SchedulesPage() {
  const { t } = useTranslation(["schedules", "common"]);
  const navigate = useNavigate();
  const goBack = useGoBack();

  return (
    <ITPage className="m-0! p-0! px-8! min-w-full! pb-12!"
      noPadding
      title={t("title")}
      description={t("description")}
      icon={<FaRegClock size={20} />}
      breadcrumbs={[
        { label: t("common:breadcrumbs.home"), onClick: () => navigate("/") },
        { label: t("title") },
      ]}
      backAction={() => goBack("/")}
      actions={
        <ITFlex gap={2} wrap="wrap">
          <ITButton variant="outlined" color="secondary" className="tm-row-button" onClick={() => navigate("/schedules/assign")}>
            <ITText as="span" className="flex items-center gap-1.5 font-bold text-[11px]">
              <LuUserCheck size={13} /> {t("assign.title")}
            </ITText>
          </ITButton>
          <ITButton variant="filled" color="primary" className="tm-row-button" onClick={() => navigate("/schedules/new")}>
            <ITText as="span" className="flex items-center gap-1.5 font-bold text-[11px]">
              <LuPlus size={13} /> {t("new")}
            </ITText>
          </ITButton>
        </ITFlex>
      }
    >
      <SchedulesBoard />
    </ITPage>
  );
}

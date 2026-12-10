import { useEffect, useMemo, useRef, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import { useTranslation } from "react-i18next";
import { LuChevronDown, LuChevronRight, LuCompass, LuLightbulb, LuMousePointerClick, LuSearch, LuX } from "react-icons/lu";
import { ITButton, ITText } from "@axzydev/axzy_ui_system";
import { can, useCan, usePermissions, type Permission } from "@entities/user";
import { GuidedTour, type TourStep } from "@shared/ui/guided-tour";
import { TicAvatar } from "@shared/ui/tic";
import { pageHelpFor, searchFaqs, searchGuides, sortGuidesFor, type HelpContent, type HelpGuide } from "../model/helpContent";

/**
 * Tic como ayudante en todas las pantallas: consejos de la pantalla actual,
 * recorrido guiado y buscador de preguntas frecuentes. Todo el contenido vive
 * en el namespace i18n `help`; no sale nada del navegador.
 */
export default function HelpAssistant() {
  const { t, i18n } = useTranslation("help");
  const { pathname } = useLocation();
  const navigate = useNavigate();
  const canManage = useCan("users.view");
  const permissions = usePermissions();
  const [open, setOpen] = useState(false);
  const [tour, setTour] = useState<{ steps: TourStep[]; path: string } | null>(null);
  const [query, setQuery] = useState("");
  const [expanded, setExpanded] = useState<number | null>(null);
  const [showOthers, setShowOthers] = useState(false);
  const panelRef = useRef<HTMLDivElement | null>(null);

  const content = i18n.getResourceBundle(i18n.resolvedLanguage ?? "es", "help") as HelpContent | undefined;
  const page = content ? pageHelpFor(content.pages, pathname) : null;
  const faqs = useMemo(() => (content && canManage ? searchFaqs(content.faqs, query) : []), [content, canManage, query]);
  const allowedGuides = useMemo(
    () => (content?.guides ?? []).filter((guide) => !guide.permission || can(permissions, guide.permission as Permission)),
    [content, permissions]
  );
  const guides = useMemo(() => sortGuidesFor(searchGuides(allowedGuides, query), pathname), [allowedGuides, query, pathname]);
  const guideById = (id?: string) => allowedGuides.find((guide) => guide.id === id);

  useEffect(() => {
    setExpanded(null);
  }, [query]);

  useEffect(() => {
    setShowOthers(false);
    setTour((current) => (current && current.path !== pathname ? null : current));
  }, [pathname]);

  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => event.key === "Escape" && setOpen(false);
    const onClick = (event: MouseEvent) => {
      if (panelRef.current && !panelRef.current.contains(event.target as Node)) setOpen(false);
    };
    window.addEventListener("keydown", onKey);
    window.addEventListener("mousedown", onClick);
    return () => {
      window.removeEventListener("keydown", onKey);
      window.removeEventListener("mousedown", onClick);
    };
  }, [open]);

  const startTour = (steps: TourStep[], path = pathname) => {
    setOpen(false);
    setTour({ steps, path });
  };

  const startGuide = (guide: HelpGuide) => {
    if (pathname !== guide.route) navigate(guide.route);
    startTour(guide.steps, guide.route);
  };

  const guideButton = (guide: HelpGuide) => (
    <li key={guide.id}>
      <button
        type="button"
        onClick={() => startGuide(guide)}
        className="flex w-full items-center gap-2.5 rounded-xl px-2.5 py-2 text-left text-[12.5px] font-semibold text-slate-800 transition hover:bg-emerald-50 hover:text-emerald-800"
      >
        <LuMousePointerClick size={15} className="shrink-0 text-emerald-600" />
        <span className="min-w-0 flex-1">{guide.title}</span>
        <LuChevronRight size={14} className="shrink-0 text-slate-400" />
      </button>
    </li>
  );

  return (
    <>
      <div ref={panelRef} className="fixed bottom-4 right-4 z-[900] flex flex-col items-end gap-3 print:hidden">
        {open && (
          <section
            aria-label={t("ui.title")}
            className="flex max-h-[min(560px,calc(100vh-120px))] w-[min(360px,calc(100vw-32px))] flex-col overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-2xl"
          >
            <header className="flex items-center gap-3 border-b border-slate-100 px-4 py-3">
              <TicAvatar anim="idle" size={24} />
              <div className="min-w-0 flex-1">
                <ITText className="block truncate !text-[13px] font-bold !text-slate-800">{t("ui.title")}</ITText>
                <ITText className="block truncate !text-[11px] !text-slate-500">{page?.title ?? t("ui.generic")}</ITText>
              </div>
              <button type="button" onClick={() => setOpen(false)} aria-label={t("ui.close")} className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700">
                <LuX size={16} />
              </button>
            </header>

            <div className="flex-1 overflow-y-auto px-4 py-3 [scrollbar-width:thin]">
              {page?.tour && page.tour.length > 0 && (
                <button
                  type="button"
                  onClick={() => startTour(page.tour ?? [])}
                  className="mb-3 flex w-full items-center gap-3 rounded-xl border border-emerald-200 bg-emerald-50 px-3 py-2.5 text-left transition hover:border-emerald-400"
                >
                  <LuCompass size={18} className="shrink-0 text-emerald-600" />
                  <span className="min-w-0">
                    <span className="block text-[12.5px] font-bold text-emerald-800">{t("ui.tour")}</span>
                    <span className="block text-[11px] text-emerald-700">{t("ui.tourHint")}</span>
                  </span>
                </button>
              )}

              <ITText className="mb-1.5 block !text-[10.5px] font-bold uppercase tracking-wider !text-slate-400">{t("ui.suggestions")}</ITText>
              <ul className="mb-3 flex flex-col gap-1.5">
                {(page?.tips ?? [t("ui.genericTip")]).map((tip) => (
                  <li key={tip} className="flex gap-2 rounded-xl bg-slate-50 px-3 py-2 text-[12px] leading-relaxed text-slate-700">
                    <LuLightbulb size={14} className="mt-0.5 shrink-0 text-amber-500" />
                    {tip}
                  </li>
                ))}
              </ul>

              <label className="mb-2 flex items-center gap-2 rounded-xl border border-slate-200 px-3 py-2 focus-within:border-emerald-400">
                    <LuSearch size={14} className="text-slate-400" />
                    <input
                      value={query}
                      onChange={(event) => setQuery(event.target.value)}
                      placeholder={t("ui.search")}
                      aria-label={t("ui.searchLabel")}
                      className="w-full bg-transparent text-[12.5px] outline-none"
                    />
                  </label>
                  {guides.here.length + guides.others.length > 0 && (
                    <>
                      <ITText className="mb-0.5 mt-1 block !text-[10.5px] font-bold uppercase tracking-wider !text-slate-400">{t("ui.guides")}</ITText>
                      <ITText className="mb-1 block !text-[11px] !text-slate-500">{t("ui.guidesHint")}</ITText>
                      <ul className="mb-1 flex flex-col">{guides.here.map(guideButton)}</ul>
                      {guides.others.length > 0 &&
                        (showOthers || query.trim() || guides.here.length === 0 ? (
                          <ul className="mb-3 flex flex-col">{guides.others.map(guideButton)}</ul>
                        ) : (
                          <button
                            type="button"
                            onClick={() => setShowOthers(true)}
                            className="mb-3 px-2.5 py-1 text-[12px] font-semibold text-emerald-700 hover:underline"
                          >
                            {t("ui.otherGuides")} ({guides.others.length}) →
                          </button>
                        ))}
                    </>
                  )}
              {canManage && (
                <>
                  <ITText className="mb-1.5 block !text-[10.5px] font-bold uppercase tracking-wider !text-slate-400">{t("ui.questions")}</ITText>
                  {faqs.length === 0 ? (
                    <ITText className="block px-1 py-2 !text-[12px] !text-slate-500">{t("ui.noResults")}</ITText>
                  ) : (
                    <ul className="flex flex-col">
                      {faqs.map((faq, index) => {
                        const isOpen = expanded === index;
                        return (
                          <li key={faq.q} className="border-b border-slate-100 last:border-0">
                            <button
                              type="button"
                              aria-expanded={isOpen}
                              onClick={() => setExpanded(isOpen ? null : index)}
                              className="flex w-full items-center justify-between gap-2 py-2 text-left text-[12.5px] font-semibold text-slate-800 hover:text-emerald-700"
                            >
                              {faq.q}
                              <LuChevronDown size={14} className={`shrink-0 text-slate-400 transition ${isOpen ? "rotate-180" : ""}`} />
                            </button>
                            {isOpen && (
                              <div className="pb-3">
                                <ITText className="block !text-[12px] leading-relaxed !text-slate-600">{faq.a}</ITText>
                                {guideById(faq.guide) ? (
                                  <ITButton variant="filled" color="primary" size="sm" className="mt-2" onClick={() => startGuide(guideById(faq.guide)!)}>
                                    {t("ui.showMe")} →
                                  </ITButton>
                                ) : faq.to && faq.to !== pathname && (
                                  <ITButton
                                    variant="outlined"
                                    color="secondary"
                                    size="sm"
                                    className="mt-2"
                                    onClick={() => {
                                      setOpen(false);
                                      navigate(faq.to!);
                                    }}
                                  >
                                    {t("ui.go")} →
                                  </ITButton>
                                )}
                              </div>
                            )}
                          </li>
                        );
                      })}
                    </ul>
                  )}
                </>
              )}
            </div>
          </section>
        )}

        <button
          type="button"
          data-tour="help"
          onClick={() => setOpen((value) => !value)}
          aria-expanded={open}
          aria-label={open ? t("ui.close") : t("ui.open")}
          title={t("ui.open")}
          className="rounded-full shadow-lg ring-emerald-400 transition hover:-translate-y-0.5 hover:shadow-xl focus-visible:outline-none focus-visible:ring-2"
        >
          <TicAvatar anim={open ? "wave" : "idle"} size={30} />
        </button>
      </div>

      <GuidedTour steps={tour?.steps ?? []} open={tour !== null} onClose={() => setTour(null)} />
    </>
  );
}

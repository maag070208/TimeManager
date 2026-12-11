import { ITSearchSelect } from "@shared/ui/it-search-select";
import { useCallback, useEffect, useState } from "react";
import {
  ITAlert,
  ITBadget,
  ITButton,
  ITCard,
  ITInput,
  ITText,
  ITTextarea,
  ITDialog,
} from "@axzydev/axzy_ui_system";
import { ITPage } from "@shared/ui/page";
import { useTranslation } from "react-i18next";
import { LuBriefcaseBusiness, LuClipboardCheck, LuMessageSquare, LuPencil, LuPlus, LuRefreshCw, LuUsersRound } from "react-icons/lu";
import {
  nomApi,
  type OutOfHoursContact,
  type TeleworkChecklist,
  type TeleworkMode,
  type TeleworkPolicyTexts,
  type TeleworkRegistration,
} from "@entities/nom";
import { usersApi, type User } from "@entities/user";
import { ContentSkeleton } from "@shared/ui/content-skeleton";
import { HelpTip } from "@shared/ui/help-tip";
import { BentoKpiGrid } from "@shared/ui/bento-filter-cards";
import { TabBar } from "@shared/ui/tab-bar";
import { TicState } from "@shared/ui/tic";
import { TicConfirm } from "@shared/ui/tic-confirm";
import { errorMessage } from "@shared/api/errors";

const messageOf = (error: unknown): string =>
  errorMessage(error);

/** Temas que la política debe mencionar (NOM-037 5.2); el API rechaza la política sin alguno. */
const POLICY_SECTIONS = [
  { key: "horario", label: "Horario" },
  { key: "desconexion", label: "Desconexión" },
  { key: "riesgos", label: "Riesgos" },
  { key: "equipo", label: "Equipo" },
  { key: "lactancia", label: "Lactancia" },
  { key: "reversibilidad", label: "Reversibilidad" },
] as const;

const normalize = (value: string) => value.normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();

const formOf = (policy: TeleworkPolicyTexts | null) => ({
  teleworkPolicy: policy?.teleworkPolicy ?? "",
  disconnectPolicy: policy?.disconnectPolicy ?? "",
  equipmentPolicy: policy?.equipmentPolicy ?? "",
  returnToOfficePolicy: policy?.returnToOfficePolicy ?? "",
  privacyNotice: policy?.privacyNotice ?? "",
});

const dateOf = (iso: string): string =>
  new Date(iso).toLocaleDateString(undefined, { day: "2-digit", month: "short", year: "numeric" });

/**
 * Administración NOM-037 (F2-08): política de teletrabajo/desconexión y aviso
 * de privacidad por cliente, alta/baja de teletrabajadores, checklists
 * recibidos y registro de comunicaciones fuera de jornada.
 */
export default function TeleworkAdminPage() {
  const { t } = useTranslation("nom");
  const tr = t as unknown as (key: string, vars?: Record<string, unknown>) => string;
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [policyOpen, setPolicyOpen] = useState(false);
  const [registerOpen, setRegisterOpen] = useState(false);
  const [contactOpen, setContactOpen] = useState(false);
  const [tab, setTab] = useState<"policy" | "people" | "checklists" | "contacts">("policy");
  const [error, setError] = useState<string | null>(null);

  const [policy, setPolicy] = useState<TeleworkPolicyTexts | null>(null);
  const [policyForm, setPolicyForm] = useState(formOf(null));
  const [policyError, setPolicyError] = useState<string | null>(null);
  const [endTarget, setEndTarget] = useState<TeleworkRegistration | null>(null);
  const [openChecklist, setOpenChecklist] = useState<TeleworkChecklist | null>(null);
  const policyText = normalize(policyForm.teleworkPolicy);
  const missingSections = POLICY_SECTIONS.filter((section) => !policyText.includes(section.key));
  const saved = formOf(policy);
  const [registrations, setRegistrations] = useState<TeleworkRegistration[]>([]);
  const [checklists, setChecklists] = useState<TeleworkChecklist[]>([]);
  const [contacts, setContacts] = useState<OutOfHoursContact[]>([]);
  const [people, setPeople] = useState<User[]>([]);

  const [newRegistration, setNewRegistration] = useState<{
    userId: string;
    mode: TeleworkMode;
    homeAddress: string;
  }>({ userId: "", mode: "REMOTO", homeAddress: "" });
  const [newContact, setNewContact] = useState<{
    userId: string;
    channel: "CALL" | "MESSAGE" | "EMAIL" | "OTHER";
    reason: string;
  }>({ userId: "", channel: "CALL", reason: "" });

  const load = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const [policyData, regs, checklistRows, contactRows, employees] = await Promise.all([
        nomApi.teleworkPolicy(),
        nomApi.teleworkRegistrations(),
        nomApi.teleworkChecklists(),
        nomApi.outOfHoursContacts(),
        usersApi.employees(),
      ]);
      setPolicy(policyData);
      setRegistrations(regs);
      setChecklists(checklistRows);
      setContacts(contactRows);
      setPeople(employees);
    } catch (err) {
      setError(messageOf(err));
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const run = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      await load();
    } catch (err) {
      setError(messageOf(err));
    } finally {
      setBusy(false);
    }
  };

  const openPolicy = () => {
    setPolicyForm(formOf(policy));
    setPolicyError(null);
    setPolicyOpen(true);
  };

  const fillTemplate = async () => {
    try {
      const { template } = await nomApi.teleworkPolicyTemplate();
      setPolicyForm((form) => ({ ...form, teleworkPolicy: template }));
    } catch (err) {
      setPolicyError(messageOf(err));
    }
  };

  const savePolicy = async () => {
    setBusy(true);
    setPolicyError(null);
    try {
      await nomApi.updateTeleworkPolicy(policyForm);
      setPolicyOpen(false);
      await load();
    } catch (err) {
      setPolicyError(messageOf(err));
    } finally {
      setBusy(false);
    }
  };

  const peopleOptions = [
    { value: "", label: "—" },
    ...people.map((person) => ({
      value: person.id,
      label: person.employeeNumber ? `${person.name} (${person.employeeNumber})` : person.name,
    })),
  ];

  return (
    <ITPage
      title={t("admin.title")}
      description={t("admin.description")}
      icon={<LuBriefcaseBusiness size={20} />}
      className="min-w-full! max-w-none!"
      actions={
        <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={() => void load()}>
          <LuRefreshCw size={14} className="mr-1" />
          {t("refresh")}
        </ITButton>
      }
    >
      <div className="flex flex-col gap-4 pb-12">
        {error && (
          <ITText className="rounded-md border border-red-200 bg-red-50 px-3 py-2 !text-[13px] text-red-700">
            {error}
          </ITText>
        )}

        {loading ? (
          <ContentSkeleton />
        ) : (
          <>
            <div className="lg:col-span-12">
              <BentoKpiGrid
                items={[
                  { id: "people", label: t("admin.kpi.people"), value: registrations.filter((row) => row.status === "ACTIVE").length, caption: t("admin.kpi.peopleCaption"), icon: <LuUsersRound size={14} />, tone: "success" },
                  { id: "checklists", label: t("admin.kpi.checklists"), value: checklists.length, caption: t("admin.kpi.checklistsCaption"), icon: <LuClipboardCheck size={14} />, tone: "info" },
                  { id: "contacts", label: t("admin.kpi.contacts"), value: contacts.length, caption: t("admin.kpi.contactsCaption"), icon: <LuMessageSquare size={14} />, tone: "warning" },
                  { id: "version", label: t("admin.kpi.policy"), value: `v${policy?.policyVersion ?? 1}`, caption: t("admin.kpi.policyCaption", { version: policy?.privacyNoticeVersion ?? 1 }), icon: <LuBriefcaseBusiness size={14} /> },
                ]}
              />
            </div>

            <TabBar
              items={[
                { id: "policy", label: t("admin.tabs.policy"), icon: <LuBriefcaseBusiness size={12} /> },
                { id: "people", label: t("admin.tabs.people", { count: registrations.filter((row) => row.status === "ACTIVE").length }), icon: <LuUsersRound size={12} /> },
                { id: "checklists", label: t("admin.tabs.checklists", { count: checklists.length }), icon: <LuClipboardCheck size={12} /> },
                { id: "contacts", label: t("admin.tabs.contacts", { count: contacts.length }), icon: <LuMessageSquare size={12} /> },
              ]}
              value={tab}
              onChange={(value) => setTab(value as typeof tab)}
            />

            {tab === "policy" && (
              <ITCard className="tm-hero-card tm-hero-card--mint" contentClassName="!p-5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <ITText className="font-bold">{t("admin.policyTitle")}</ITText>
                    <HelpTip text={t("admin.policyHelp")} />
                  </div>
                  <ITButton variant="outlined" color="primary" size="sm" className="tm-row-button" onClick={openPolicy}>
                    <LuPencil size={13} className="mr-1" /> Editar política
                  </ITButton>
                </div>
                <ITText muted className="mt-1 block !text-[11.5px]">
                  {t("admin.policyHint", { policy: policy?.policyVersion ?? 1, privacy: policy?.privacyNoticeVersion ?? 1 })}
                </ITText>
                <div className="mt-3 grid gap-3" style={{ gridTemplateColumns: "repeat(auto-fit, minmax(240px, 1fr))" }}>
                  {[
                    { label: t("telework.policyTitle"), text: saved.teleworkPolicy },
                    { label: t("telework.disconnectTitle"), text: saved.disconnectPolicy },
                    { label: t("telework.equipmentTitle"), text: saved.equipmentPolicy },
                    { label: t("telework.returnTitle"), text: saved.returnToOfficePolicy },
                    { label: t("telework.privacyTitle"), text: saved.privacyNotice },
                  ].map((item) => (
                    <div key={item.label} className="rounded-xl border border-slate-100 bg-slate-50/60 p-3">
                      <ITText className="block !text-[11px] font-semibold uppercase tracking-wide text-slate-500">{item.label}</ITText>
                      <ITText className="mt-1 line-clamp-5 block !text-[12.5px] text-slate-700">{item.text || t("admin.undefinedText")}</ITText>
                    </div>
                  ))}
                </div>
              </ITCard>
            )}

            {tab === "people" && (
              <ITCard className="tm-hero-card tm-hero-card--sky" contentClassName="!p-5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <ITText className="font-bold">{t("admin.registrationsTitle")}</ITText>
                    <HelpTip text={t("admin.peopleHelp")} />
                  </div>
                  <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" onClick={() => setRegisterOpen(true)}>
                    <LuPlus size={13} className="mr-1" /> Nuevo
                  </ITButton>
                </div>
                {registrations.length === 0 ? (
                  <div className="mt-3">
                    <TicState kind="empty" size="sm" title={t("admin.empty.peopleTitle")} description={t("admin.empty.peopleText")} />
                  </div>
                ) : (
                  <div className="mt-3 flex flex-col gap-2">
                    {registrations.map((registration) => (
                      <div key={registration.id} className="flex items-center justify-between gap-2 rounded-xl bg-slate-50/70 px-3 py-2">
                        <div className="min-w-0">
                          <ITText className="block truncate font-semibold !text-[13px]">{registration.userName ?? registration.userId}</ITText>
                          <div className="mt-1 flex flex-wrap gap-1">
                            <ITBadget color={registration.status === "ACTIVE" ? "success" : "gray"} size="sm">{tr(`admin.status.${registration.status}`)}</ITBadget>
                            <ITBadget color="info" size="sm">{tr(`telework.mode.${registration.mode}`)}</ITBadget>
                            <ITBadget color={registration.consentAcceptedAt ? "success" : "warning"} size="sm">{registration.consentAcceptedAt ? t("admin.consentOk") : t("admin.consentPending")}</ITBadget>
                          </div>
                        </div>
                        {registration.status === "ACTIVE" && (
                          <ITButton variant="text" color="secondary" className="tm-row-button" onClick={() => setEndTarget(registration)}>{t("admin.end")}</ITButton>
                        )}
                      </div>
                    ))}
                  </div>
                )}
              </ITCard>
            )}

            {tab === "checklists" && (
              <ITCard className="tm-hero-card tm-hero-card--amber" contentClassName="!p-5">
                <div className="flex items-center gap-2">
                  <ITText className="font-bold">{t("admin.checklistsTitle")}</ITText>
                  <HelpTip text={t("admin.checklistsHelp")} />
                </div>
                {checklists.length === 0 ? (
                  <div className="mt-2"><TicState kind="empty" size="sm" title={t("admin.empty.checklistsTitle")} description={t("admin.empty.checklistsText")} /></div>
                ) : (
                  <div className="mt-3 flex flex-col gap-2">
                    {checklists.slice(0, 10).map((checklist) => (
                      <button
                        key={checklist.id}
                        type="button"
                        onClick={() => setOpenChecklist(checklist)}
                        className="flex items-center gap-2 rounded-xl bg-slate-50/70 px-3 py-2 text-left text-[12.5px] transition hover:bg-slate-100"
                      >
                        <ITBadget color="info" size="sm">{tr(`checklist.kind.${checklist.kind}`)}</ITBadget>
                        <ITText className="!text-[12.5px]">{checklist.userName ?? checklist.userId}</ITText>
                        <ITText muted className="ml-auto !text-[11.5px]">{dateOf(checklist.completedAt)}</ITText>
                        <ITText className="!text-[11.5px] font-semibold !text-slate-600">{t("admin.viewAnswers")}</ITText>
                      </button>
                    ))}
                  </div>
                )}
              </ITCard>
            )}

            {tab === "contacts" && (
              <ITCard className="tm-hero-card tm-hero-card--lavender" contentClassName="!p-5">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <div className="flex items-center gap-2">
                    <ITText className="font-bold">{t("admin.contactsTitle")}</ITText>
                    <HelpTip text={t("admin.contactsHelp")} />
                  </div>
                  <ITButton variant="outlined" color="primary" size="sm" className="tm-row-button" onClick={() => setContactOpen(true)}>
                    <LuPlus size={13} className="mr-1" /> Registrar
                  </ITButton>
                </div>
                <ITText muted className="mt-1 block !text-[11.5px]">{t("admin.contactsHint")}</ITText>
                {contacts.length === 0 ? (
                  <div className="mt-2"><TicState kind="empty" size="sm" title={t("admin.empty.contactsTitle")} description={t("admin.empty.contactsText")} /></div>
                ) : (
                  <div className="mt-3 flex flex-col gap-2">
                    {contacts.slice(0, 10).map((contact) => (
                      <div key={contact.id} className="flex flex-wrap items-center gap-2 rounded-xl bg-slate-50/70 px-3 py-2">
                        <ITText className="!text-[12.5px] font-semibold">{contact.userName ?? contact.userId}</ITText>
                        <ITBadget color="warning" size="sm">{tr(`admin.channels.${contact.channel}`)}</ITBadget>
                        <ITText muted className="w-full !text-[11.5px]">{dateOf(contact.contactedAt)} · {contact.reason}</ITText>
                      </div>
                    ))}
                  </div>
                )}
              </ITCard>
            )}

            <TicConfirm
              isOpen={!!endTarget}
              onClose={() => setEndTarget(null)}
              onConfirm={() => {
                const target = endTarget;
                setEndTarget(null);
                if (target) void run(() => nomApi.updateTeleworkRegistration(target.id, { status: "ENDED" }));
              }}
              loading={busy}
              variant="danger"
              title={t("admin.endConfirmTitle", { name: endTarget?.userName ?? "" })}
              message={t("admin.endConfirmMessage")}
              confirmLabel={t("admin.end")}
            />

            <ITDialog isOpen={!!openChecklist} onClose={() => setOpenChecklist(null)} title={t("admin.checklistDetailTitle", { name: openChecklist?.userName ?? "" })} className="max-w-xl">
              {openChecklist && (
                <div className="flex flex-col gap-3">
                  <ITText muted className="!text-[12px]">
                    {t("admin.checklistDetailMeta", {
                      kind: tr(`checklist.kind.${openChecklist.kind}`),
                      date: dateOf(openChecklist.completedAt),
                      yes: Object.values(openChecklist.answers).filter((answer) => answer === "YES").length,
                      total: Object.keys(openChecklist.answers).length,
                    })}
                  </ITText>
                  <div className="flex flex-col gap-1.5">
                    {Object.entries(openChecklist.answers).map(([key, answer]) => (
                      <div key={key} className="flex items-center justify-between gap-3 rounded-xl bg-slate-50/70 px-3 py-2">
                        <ITText className="!text-[12.5px]">{tr(`checklist.items.${key}`, { defaultValue: key })}</ITText>
                        <ITBadget color={answer === "YES" ? "success" : "danger"} size="sm">{tr(`checklist.${answer === "YES" ? "yes" : "no"}`)}</ITBadget>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </ITDialog>

            <ITDialog isOpen={policyOpen} onClose={() => setPolicyOpen(false)} title={t("admin.policyTitle")} className="max-w-4xl">
              <div className="flex flex-col gap-3">
                {policyError && <ITAlert variant="error" dismissible onDismiss={() => setPolicyError(null)}>{policyError}</ITAlert>}
                <ITTextarea name="teleworkPolicy" label={t("telework.policyTitle")} value={policyForm.teleworkPolicy} onChange={(value) => setPolicyForm((form) => ({ ...form, teleworkPolicy: value }))} rows={6} />
                <div className="-mt-1 flex flex-wrap items-center gap-1.5">
                  <ITText muted className="!text-[11.5px]">{t("admin.policySections")}</ITText>
                  {POLICY_SECTIONS.map((section) => (
                    <ITBadget key={section.key} size="sm" color={missingSections.includes(section) ? "gray" : "success"}>
                      {missingSections.includes(section) ? section.label : `✓ ${section.label}`}
                    </ITBadget>
                  ))}
                  {missingSections.length > 0 && (
                    <ITButton variant="text" color="primary" size="sm" className="tm-row-button" onClick={() => void fillTemplate()}>{t("admin.useTemplate")}</ITButton>
                  )}
                </div>
                <ITTextarea name="disconnectPolicy" label={t("telework.disconnectTitle")} value={policyForm.disconnectPolicy} onChange={(value) => setPolicyForm((form) => ({ ...form, disconnectPolicy: value }))} rows={5} />
                <ITTextarea name="equipmentPolicy" label={t("telework.equipmentTitle")} value={policyForm.equipmentPolicy} onChange={(value) => setPolicyForm((form) => ({ ...form, equipmentPolicy: value }))} rows={4} />
                <ITTextarea name="returnToOfficePolicy" label={t("telework.returnTitle")} value={policyForm.returnToOfficePolicy} onChange={(value) => setPolicyForm((form) => ({ ...form, returnToOfficePolicy: value }))} rows={4} />
                <ITTextarea name="privacyNotice" label={t("telework.privacyTitle")} value={policyForm.privacyNotice} onChange={(value) => setPolicyForm((form) => ({ ...form, privacyNotice: value }))} rows={6} />
                <div className="flex justify-end gap-2">
                  <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={() => setPolicyOpen(false)}>{t("cancel")}</ITButton>
                  <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" disabled={busy || missingSections.length > 0} onClick={() => void savePolicy()}>{t("admin.savePolicy")}</ITButton>
                </div>
              </div>
            </ITDialog>

            <ITDialog isOpen={registerOpen} onClose={() => setRegisterOpen(false)} title={t("admin.registrationsTitle")}>
              <div className="flex flex-col gap-3">
                <ITSearchSelect name="registrationUser" label={t("admin.person")} value={newRegistration.userId} onChange={(event) => setNewRegistration((form) => ({ ...form, userId: event.target.value }))} options={peopleOptions} />
                <ITSearchSelect name="registrationMode" label={t("admin.mode")} value={newRegistration.mode} onChange={(event) => setNewRegistration((form) => ({ ...form, mode: event.target.value as TeleworkMode }))} options={[{ value: "REMOTO", label: t("telework.mode.REMOTO") }, { value: "HIBRIDO", label: t("telework.mode.HIBRIDO") }, { value: "CAMPO", label: t("telework.mode.CAMPO") }]} />
                <ITInput name="homeAddress" label={t("admin.homeAddress")} value={newRegistration.homeAddress} onChange={(event) => setNewRegistration((form) => ({ ...form, homeAddress: event.target.value }))} />
                <div className="flex justify-end gap-2">
                  <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={() => setRegisterOpen(false)}>{t("cancel")}</ITButton>
                  <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" disabled={busy || !newRegistration.userId} onClick={() => void run(async () => { await nomApi.registerTelework({ userId: newRegistration.userId, mode: newRegistration.mode, homeAddress: newRegistration.homeAddress || undefined }); setNewRegistration({ userId: "", mode: "REMOTO", homeAddress: "" }); setRegisterOpen(false); })}>{t("admin.register")}</ITButton>
                </div>
              </div>
            </ITDialog>

            <ITDialog isOpen={contactOpen} onClose={() => setContactOpen(false)} title={t("admin.contactsTitle")}>
              <div className="flex flex-col gap-3">
                <ITSearchSelect name="contactUser" label={t("admin.person")} value={newContact.userId} onChange={(event) => setNewContact((form) => ({ ...form, userId: event.target.value }))} options={peopleOptions} />
                <ITSearchSelect name="contactChannel" label={t("admin.channel")} value={newContact.channel} onChange={(event) => setNewContact((form) => ({ ...form, channel: event.target.value as typeof form.channel }))} options={[{ value: "CALL", label: t("admin.channels.CALL") }, { value: "MESSAGE", label: t("admin.channels.MESSAGE") }, { value: "EMAIL", label: t("admin.channels.EMAIL") }, { value: "OTHER", label: t("admin.channels.OTHER") }]} />
                <ITInput name="contactReason" label={t("admin.reason")} value={newContact.reason} onChange={(event) => setNewContact((form) => ({ ...form, reason: event.target.value }))} />
                <div className="flex justify-end gap-2">
                  <ITButton variant="outlined" color="secondary" size="sm" className="tm-row-button" onClick={() => setContactOpen(false)}>{t("cancel")}</ITButton>
                  <ITButton variant="filled" color="primary" size="sm" className="tm-row-button" disabled={busy || !newContact.userId || newContact.reason.trim().length < 5} onClick={() => void run(async () => { await nomApi.registerOutOfHoursContact({ userId: newContact.userId, channel: newContact.channel, reason: newContact.reason.trim() }); setNewContact({ userId: "", channel: "CALL", reason: "" }); setContactOpen(false); })}>{t("admin.registerContact")}</ITButton>
                </div>
              </div>
            </ITDialog>
          </>
        )}
      </div>
    </ITPage>
  );
}

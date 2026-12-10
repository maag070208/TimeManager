import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { useTranslation } from "react-i18next";
import { LuMousePointerClick } from "react-icons/lu";
import { ITButton, ITText } from "@axzydev/axzy_ui_system";
import { TicAvatar } from "@shared/ui/tic";

export interface TourStep {
  /** Valor de `data-tour` del elemento a señalar. */
  target?: string;
  /** Selector CSS del elemento, si no tiene `data-tour` (p. ej. `input[name="catalogName"]`). */
  selector?: string;
  /** Botón o pestaña por su texto visible, p. ej. «Guardar» (exacto; si no, el que empiece así; si no, el que lo contenga). Varias opciones con «|». */
  label?: string;
  /** El paso avanza solo cuando la persona hace clic en lo señalado. */
  click?: boolean;
  title: string;
  text: string;
}

interface Props {
  steps: TourStep[];
  open: boolean;
  onClose: () => void;
}

type Box = { top: number; left: number; width: number; height: number };

const PAD = 6;
const CARD_W = 340;
const CARD_H = 200;
const DIM = "rgba(15, 23, 42, 0.5)";

const visible = (node: Element): HTMLElement | null => {
  const box = getComputedStyle(node).display === "contents" ? node.firstElementChild : node;
  if (!(box instanceof HTMLElement)) return null;
  const rect = box.getBoundingClientRect();
  return rect.width > 0 && rect.height > 0 ? box : null;
};

const squash = (text: string | null): string => (text ?? "").replace(/\s+/g, " ").trim();

/** Primer elemento visible que corresponde al paso (por `data-tour`, selector o texto). */
const findStepTarget = (step: TourStep | undefined): HTMLElement | null => {
  if (!step) return null;
  let nodes: Element[] = [];
  if (step.target) nodes = [...document.querySelectorAll(`[data-tour="${step.target}"]`)];
  else if (step.selector) nodes = [...document.querySelectorAll(step.selector)];
  else if (step.label) {
    const clickable = [...document.querySelectorAll("button, a, [role='tab']")];
    for (const wanted of step.label.split("|").map(squash)) {
      const exact = clickable.filter((node) => squash(node.textContent) === wanted);
      const starts = clickable.filter((node) => squash(node.textContent).startsWith(wanted));
      nodes = exact.length > 0 ? exact : starts.length > 0 ? starts : clickable.filter((node) => squash(node.textContent).includes(wanted));
      if (nodes.some((node) => visible(node))) break;
    }
  }
  for (const node of nodes) {
    const found = visible(node);
    if (found) return found;
  }
  return null;
};

const keepInside = (event: Event) => event.stopPropagation();

/**
 * Los diálogos se cierran con un mousedown fuera de ellos (escuchan en `document`).
 * La tarjeta de Tic no cuenta como «fuera»: pulsar Siguiente no cierra el diálogo
 * que la guía está acompañando.
 */
const shieldCard = (node: HTMLDivElement | null) => {
  if (!node) return;
  for (const type of ["mousedown", "pointerdown", "touchstart"]) node.addEventListener(type, keepInside);
};

const FIELD = "input, textarea, select, [contenteditable='true']";

const isTyping = (target: EventTarget | null): boolean =>
  target instanceof HTMLElement && (target.isContentEditable || ["INPUT", "TEXTAREA", "SELECT"].includes(target.tagName));

/**
 * Recorrido guiado: oscurece la pantalla menos lo señalado y Tic explica cada paso.
 * Un paso con `click` espera a que la persona haga clic en lo señalado y avanza solo,
 * así que la guía acompaña la tarea real (abrir un diálogo, llenar un campo, guardar).
 * El oscurecido no bloquea clics, y el elemento se busca de nuevo cada instante:
 * un diálogo que se abre o una pantalla que carga se encuentran solos.
 * En un paso de llenar un campo no oscurece y la tarjeta va arriba: la lista de
 * opciones o el calendario que abre el campo quedan a la vista.
 */
export default function GuidedTour({ steps, open, onClose }: Props) {
  const { t } = useTranslation("help");
  const [index, setIndex] = useState(0);
  const [box, setBox] = useState<Box | null>(null);
  const [onField, setOnField] = useState(false);
  const nodeRef = useRef<HTMLElement | null>(null);
  const scrolledFor = useRef(-1);
  const step = steps[index];
  const last = index === steps.length - 1;

  useEffect(() => {
    if (open) {
      setIndex(0);
      scrolledFor.current = -1;
    }
  }, [open, steps]);

  useEffect(() => {
    if (!open || !step) return;
    const hasTarget = Boolean(step.target || step.selector || step.label);
    const measure = () => {
      const node = hasTarget ? findStepTarget(step) : null;
      nodeRef.current = node;
      if (!node) return setBox(null);
      setOnField(node.matches(FIELD) || node.querySelector(FIELD) !== null);
      if (scrolledFor.current !== index) {
        scrolledFor.current = index;
        const reduce = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
        node.scrollIntoView({ behavior: reduce ? "auto" : "smooth", block: "center" });
      }
      const rect = node.getBoundingClientRect();
      const next = { top: rect.top - PAD, left: rect.left - PAD, width: rect.width + PAD * 2, height: rect.height + PAD * 2 };
      setBox((prev) =>
        prev && (Object.keys(next) as (keyof Box)[]).every((key) => Math.abs(prev[key] - next[key]) < 1) ? prev : next
      );
    };
    measure();
    const timer = window.setInterval(measure, 250);
    window.addEventListener("resize", measure);
    window.addEventListener("scroll", measure, true);
    return () => {
      window.clearInterval(timer);
      window.removeEventListener("resize", measure);
      window.removeEventListener("scroll", measure, true);
    };
  }, [open, step, index]);

  useEffect(() => {
    if (!open || !step?.click) return;
    const onClick = (event: MouseEvent) => {
      const node = nodeRef.current;
      if (node && event.target instanceof Node && node.contains(event.target)) {
        window.setTimeout(() => (last ? onClose() : setIndex((i) => i + 1)), 150);
      }
    };
    document.addEventListener("click", onClick, true);
    return () => document.removeEventListener("click", onClick, true);
  }, [open, step, last, onClose]);

  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
      if (isTyping(event.target)) return;
      if (event.key === "ArrowRight" && !steps[index]?.click) setIndex((i) => Math.min(i + 1, steps.length - 1));
      if (event.key === "ArrowLeft") setIndex((i) => Math.max(i - 1, 0));
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose, steps, index]);

  if (!open || !step) return null;

  const waiting = Boolean(step.target || step.selector || step.label) && !box;
  const vw = window.innerWidth;
  const vh = window.innerHeight;
  const cardWidth = Math.min(CARD_W, vw - 24);
  let cardStyle: React.CSSProperties;
  if (box) {
    const below = box.top + box.height + 12;
    const above = box.top - 12 - CARD_H;
    const fieldStep = onField && !step.click;
    const top = fieldStep
      ? (above > 12 ? above : below + CARD_H < vh ? below : vh - CARD_H - 12)
      : (below + CARD_H < vh ? below : above > 12 ? above : vh - CARD_H - 12);
    const left = Math.min(Math.max(12, box.left), vw - cardWidth - 12);
    cardStyle = { top, left, width: cardWidth };
  } else if (waiting) {
    cardStyle = { bottom: 84, right: 16, width: cardWidth };
  } else {
    cardStyle = { top: "50%", left: "50%", width: cardWidth, transform: "translate(-50%, -50%)" };
  }

  return createPortal(
    <div className="pointer-events-none fixed inset-0 z-[1000]" role="dialog" aria-modal="false" aria-label={step.title}>
      {box ? (
        <div
          className="fixed rounded-xl ring-2 ring-emerald-400 transition-all duration-300 motion-reduce:transition-none"
          style={{ ...box, boxShadow: onField && !step.click ? undefined : `0 0 0 9999px ${DIM}` }}
        >
          {step.click && <span className="absolute inset-0 animate-pulse rounded-xl ring-4 ring-emerald-300/70 motion-reduce:animate-none" />}
        </div>
      ) : (
        !waiting && <div className="fixed inset-0" style={{ background: DIM }} />
      )}
      <div ref={shieldCard} className="pointer-events-auto fixed rounded-2xl bg-white p-4 shadow-2xl ring-1 ring-slate-200" style={cardStyle} aria-live="polite">
        <div className="flex items-start gap-3">
          <TicAvatar anim={step.click ? "point" : "idle"} size={24} />
          <div className="min-w-0 flex-1">
            <ITText className="block !text-[11px] font-semibold !text-slate-400">
              {t("ui.step", { n: index + 1, total: steps.length })}
            </ITText>
            <ITText className="block !text-[14px] font-extrabold !text-slate-900">{step.title}</ITText>
            <ITText className="mt-1 block !text-[12.5px] leading-relaxed !text-slate-600">{step.text}</ITText>
            {step.click && (
              <ITText className="mt-2 flex items-center gap-1.5 !text-[11.5px] font-semibold !text-emerald-700">
                <LuMousePointerClick size={14} /> {waiting ? t("ui.waiting") : t("ui.clickHint")}
              </ITText>
            )}
          </div>
        </div>
        <div className="mt-4 flex items-center justify-between gap-2">
          <button type="button" onClick={onClose} className="text-[12px] font-semibold text-slate-500 hover:text-slate-800">
            {t("ui.exit")}
          </button>
          <div className="flex gap-2">
            {index > 0 && (
              <ITButton variant="outlined" color="secondary" size="sm" onClick={() => setIndex(index - 1)}>
                {t("ui.back")}
              </ITButton>
            )}
            {!step.click && (
              <ITButton variant="filled" color="primary" size="sm" onClick={() => (last ? onClose() : setIndex(index + 1))}>
                {last ? t("ui.done") : t("ui.next")}
              </ITButton>
            )}
          </div>
        </div>
      </div>
    </div>,
    document.body
  );
}

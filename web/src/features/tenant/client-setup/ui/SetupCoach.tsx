import { useEffect, useState, type ReactNode } from "react";
import { Tic, type TicAnim } from "@shared/ui/tic";
import { usePrefersReducedMotion } from "@shared/lib/usePrefersReducedMotion";

interface Props {
  anim: TicAnim;
  title: string;
  text: string;
  /** «Paso 3 de 7»; vacío en la bienvenida. */
  progress?: string;
  size?: number;
  children?: ReactNode;
}

/** Tic con su globo de diálogo: escribe el mensaje letra por letra (al instante si se pidió menos movimiento). */
export default function SetupCoach({ anim, title, text, progress, size = 96, children }: Props) {
  const reduced = usePrefersReducedMotion();
  const [shown, setShown] = useState(reduced ? text.length : 0);

  useEffect(() => {
    if (reduced) {
      setShown(text.length);
      return;
    }
    setShown(0);
    const timer = window.setInterval(() => {
      setShown((n) => {
        if (n >= text.length) {
          window.clearInterval(timer);
          return n;
        }
        return n + 2;
      });
    }, 18);
    return () => window.clearInterval(timer);
  }, [text, reduced]);

  return (
    <div className="flex items-end gap-3">
      <div className="shrink-0">
        <Tic anim={anim} size={size} animated={!reduced} label="Tic" />
      </div>
      <div className="relative min-w-0 flex-1 rounded-2xl rounded-bl-sm border border-slate-200 bg-white px-4 py-3 shadow-sm">
        <span aria-hidden className="absolute -left-2 bottom-3 h-3 w-3 rotate-45 border-b border-l border-slate-200 bg-white" />
        {progress && <span className="block text-[10.5px] font-semibold uppercase tracking-[0.08em] text-emerald-700">{progress}</span>}
        <p className="m-0 text-[15px] font-extrabold text-slate-900">{title}</p>
        <p className="sr-only" aria-live="polite">{text}</p>
        <p aria-hidden className="m-0 mt-0.5 min-h-[2.6em] text-[13px] text-slate-600">
          {text.slice(0, shown)}
          {shown < text.length && <span aria-hidden className="ml-0.5 inline-block h-3 w-1.5 animate-pulse bg-slate-400 align-middle" />}
        </p>
        {children && <div className="mt-3">{children}</div>}
      </div>
    </div>
  );
}

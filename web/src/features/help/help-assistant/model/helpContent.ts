import type { TourStep } from "@shared/ui/guided-tour";

export interface HelpPage {
  title: string;
  tips?: string[];
  tour?: TourStep[];
}

export interface HelpFaq {
  q: string;
  a: string;
  /** Pantalla donde se resuelve. */
  to?: string;
  /** Guía que lo hace paso a paso. */
  guide?: string;
}

/** Tarea guiada clic por clic: empieza en `route` y espera cada acción de la persona. */
export interface HelpGuide {
  id: string;
  title: string;
  route: string;
  /** Permiso que pide la pantalla de la guía; sin él, la guía no se ofrece. */
  permission?: string;
  steps: TourStep[];
}

export interface HelpContent {
  pages: Record<string, HelpPage>;
  faqs: HelpFaq[];
  guides: HelpGuide[];
}

/** Ayuda de la pantalla actual: la ruta registrada más larga que la contiene («/» solo en inicio). */
export const pageHelpFor = (pages: Record<string, HelpPage>, pathname: string): HelpPage | null => {
  const path = pathname.replace(/\/+$/, "") || "/";
  if (path === "/") return pages["/"] ?? null;
  const key = Object.keys(pages)
    .filter((route) => route !== "/" && (path === route || path.startsWith(`${route}/`)))
    .sort((a, b) => b.length - a.length)[0];
  return key ? pages[key] : null;
};

const fold = (text: string): string =>
  text.toLocaleLowerCase("es-MX").normalize("NFD").replace(/\p{M}/gu, "");

/** Guías de la pantalla actual primero; el resto después, en su orden. */
export const sortGuidesFor = (guides: HelpGuide[], pathname: string): { here: HelpGuide[]; others: HelpGuide[] } => {
  const path = pathname.replace(/\/+$/, "") || "/";
  const matches = (route: string) => (route === "/" ? path === "/" : path === route || path.startsWith(`${route}/`));
  const best = guides
    .map((guide) => guide.route)
    .filter(matches)
    .sort((a, b) => b.length - a.length)[0];
  const isHere = (guide: HelpGuide) => guide.route === best;
  return { here: guides.filter(isHere), others: guides.filter((guide) => !isHere(guide)) };
};

/** Preguntas que contienen todas las palabras buscadas (sin acentos ni mayúsculas). */
export const searchFaqs = (faqs: HelpFaq[], query: string): HelpFaq[] => matching(faqs, query, (faq) => `${faq.q} ${faq.a}`);

/** Guías cuyo título contiene todas las palabras buscadas. */
export const searchGuides = (guides: HelpGuide[], query: string): HelpGuide[] => matching(guides, query, (guide) => guide.title);

const matching = <T,>(items: T[], query: string, text: (item: T) => string): T[] => {
  const words = fold(query).split(/\s+/).filter((word) => word.length > 1);
  if (words.length === 0) return items;
  return items.filter((item) => {
    const haystack = fold(text(item));
    return words.every((word) => haystack.includes(word));
  });
};

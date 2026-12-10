import symbolLight from "@shared/assets/brand/checklab-symbol-for-light-bg.svg";
import symbolDark from "@shared/assets/brand/checklab-symbol-for-dark-bg.svg";

/**
 * Logo de CheckLab: símbolo + nombre en texto. El wordmark de los SVG dice
 * «Checklab»; aquí el nombre va escrito para que siempre sea «CheckLab».
 */
export default function BrandLogo({ tone = "light", size = 36 }: { tone?: "light" | "dark"; size?: number }) {
  return (
    <span className="inline-flex items-center font-black leading-none tracking-[-0.03em]" style={{ gap: size * 0.25, fontSize: size * 0.62 }}>
      <img src={tone === "dark" ? symbolDark : symbolLight} alt="" aria-hidden width={size} height={size} />
      <span style={{ color: tone === "dark" ? "#f4f6fa" : "#1d2636" }}>
        Check<span style={{ color: tone === "dark" ? "#34d399" : "#0e9f6e" }}>Lab</span>
      </span>
    </span>
  );
}

import { Text, View } from "@react-pdf/renderer";
import { PDF_TONES, pdfTheme, type PdfTone } from "./theme";

export interface PdfKpi {
  label: string;
  value: string;
  caption?: string;
  tone?: PdfTone;
}

/** Fila de indicadores con la forma de las tarjetas de la web. */
export default function PdfKpis({ items }: { items: PdfKpi[] }) {
  return (
    <View style={pdfTheme.summaryRow}>
      {items.map((item) => (
        <View key={item.label} style={[pdfTheme.summaryCard, { flexDirection: "column", borderBottomColor: PDF_TONES[item.tone ?? "neutral"] }]}>
          <Text style={pdfTheme.summaryLabel}>{item.label}</Text>
          <Text style={pdfTheme.summaryValue}>{item.value}</Text>
          {item.caption ? <Text style={pdfTheme.summaryCaption}>{item.caption}</Text> : null}
        </View>
      ))}
    </View>
  );
}

import { Image, Text, View } from "@react-pdf/renderer";
import { LOGO_CHECKLAB_BASE64 } from "@shared/assets/logoCheckLab";
import { pdfTheme } from "./theme";
import { i18n } from "@shared/i18n";
import { getTenantBrandColor, getTenantBrandLogo, getTenantBrandName } from "@shared/lib/tenantBrand";

interface Props {
  title: string;
  /** Línea bajo el título (p. ej. la semana o el periodo del reporte). */
  subtitle?: string;
  generatedAt: string;
  /**
   * Números de página cuando el documento declara las páginas manualmente
   * (varios `<Page>` con slices). Si se omiten, el membrete toma los números
   * reales de `@react-pdf/renderer` (render prop), para documentos que usan su
   * paginación nativa: así el rótulo siempre coincide con la página física.
   */
  pageIndex?: number;
  pageCount?: number;
}

/**
 * Membrete de los reportes: logo y nombre del cliente, título del documento y
 * una línea con el color del cliente, sobre blanco como las pantallas de la web.
 */
export default function PdfLetterhead({ title, subtitle, pageIndex, pageCount, generatedAt }: Props) {
  const manual =
    pageIndex !== undefined && pageCount !== undefined ? { pageIndex, pageCount } : null;
  const accent = getTenantBrandColor();
  return (
    <View>
      <View style={pdfTheme.band}>
        <View style={{ flexDirection: "row", alignItems: "center" }}>
          <View style={pdfTheme.logoBadge}>
            <Image src={getTenantBrandLogo() ?? LOGO_CHECKLAB_BASE64} style={pdfTheme.logoImg} />
          </View>
          <View style={pdfTheme.bandTextWrap}>
            <Text style={pdfTheme.bandHotel}>{getTenantBrandName() ?? "CheckLab"}</Text>
            <Text style={pdfTheme.bandDoc}>{title}</Text>
            {subtitle ? <Text style={pdfTheme.bandSubtitle}>{subtitle}</Text> : null}
          </View>
        </View>
        <View style={pdfTheme.bandMetaWrap}>
          <Text style={pdfTheme.bandMeta}>
            {i18n.t("common:pdf.generated")} <Text style={pdfTheme.bandMetaStrong}>{generatedAt}</Text>
          </Text>
          {manual ? (
            <Text style={pdfTheme.bandMeta}>
              {i18n.t("common:pdf.page")} <Text style={pdfTheme.bandMetaStrong}>{manual.pageIndex + 1}</Text> {i18n.t("common:pdf.of")}{" "}
              {manual.pageCount}
            </Text>
          ) : (
            <Text
              style={pdfTheme.bandMeta}
              render={({ pageNumber, totalPages }) => (
                <>
                  {i18n.t("common:pdf.page")}{" "}
                  <Text style={pdfTheme.bandMetaStrong}>{pageNumber}</Text> {i18n.t("common:pdf.of")} {totalPages}
                </>
              )}
            />
          )}
        </View>
      </View>
      <View style={pdfTheme.bandRule}>
        <View style={[pdfTheme.bandAccentLine, accent ? { backgroundColor: accent } : {}]} />
      </View>
    </View>
  );
}

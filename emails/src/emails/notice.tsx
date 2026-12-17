import { Column, Link, Row, Section, Text } from "react-email";
import { Cta, Layout, P, Pill, Title } from "../components/layout";
import { c } from "../components/theme";

/**
 * One layout for order, wallet and dispute updates. The backend fills:
 *   pill, title, message, rows (list of {label, value}), ctaLabel/ctaUrl, and optionally
 *   secondaryLabel/secondaryUrl (e.g. "Download receipt").
 * In preview (pnpm dev) the props below stand in; in the export, `rows` becomes a th:each loop and the
 * secondary link a th:if block (see scripts/export.tsx).
 */
type Props = {
  pill?: string;
  title?: string;
  message?: string;
  rows?: { label: string; value: string }[];
  ctaLabel?: string;
  ctaUrl?: string;
  secondaryLabel?: string;
  secondaryUrl?: string;
  exporting?: boolean;
};

export default function NoticeEmail({
  pill = "[[${pill}]]",
  title = "[[${title}]]",
  message = "[[${message}]]",
  rows,
  ctaLabel = "[[${ctaLabel}]]",
  ctaUrl = "${ctaUrl}",
  secondaryLabel = "[[${secondaryLabel}]]",
  secondaryUrl = "${secondaryUrl}",
  exporting = true,
}: Props) {
  const shown = exporting ? [{ label: "[[${row.label}]]", value: "[[${row.value}]]" }] : (rows ?? []);
  return (
    <Layout preview={title} footnote="You got this email because of activity on your Kova account.">
      <Pill tone="mint">{pill}</Pill>
      <Title>{title}</Title>
      <P>{message}</P>
      <Section
        data-th-if="rows"
        style={{ border: `1px solid ${c.line}`, borderRadius: 16, padding: "6px 18px", margin: "8px 0 4px" }}
      >
        {shown.map((row, i) => (
          <Row key={i} data-th-each="row : rows" style={{ borderBottom: `1px solid ${c.line}` }}>
            <Column style={{ padding: "10px 0", width: "45%" }}>
              <Text style={{ margin: 0, fontSize: 14, lineHeight: "22px", color: c.muted }}>{row.label}</Text>
            </Column>
            <Column style={{ padding: "10px 0", textAlign: "right" }}>
              <Text style={{ margin: 0, fontSize: 15, lineHeight: "22px", color: c.ink, fontWeight: 700 }}>{row.value}</Text>
            </Column>
          </Row>
        ))}
      </Section>
      <Cta href={ctaUrl}>{ctaLabel}</Cta>
      <Section data-th-if="secondaryUrl">
        <Text style={{ margin: "8px 0 0", fontSize: 14, lineHeight: "22px" }}>
          <Link href={secondaryUrl} style={{ color: c.leaf, textDecoration: "underline", fontWeight: 700 }}>
            {secondaryLabel}
          </Link>
        </Text>
      </Section>
    </Layout>
  );
}

NoticeEmail.PreviewProps = {
  exporting: false,
  pill: "Payment received",
  title: "Your money is safe with Kova",
  message: "We've got your ₦26,125. Amaka Thrifts will ship within 3 days, and the money only reaches them after you confirm delivery.",
  rows: [
    { label: "Order", value: "KV-7F3K9Q" },
    { label: "Item", value: "Vintage bomber jacket" },
    { label: "Total paid", value: "₦26,125.00" },
    { label: "Ship by", value: "Sun 20 Dec" },
  ],
  ctaLabel: "View your order",
  ctaUrl: "http://localhost:3000/orders/123",
  secondaryLabel: "Download receipt (PDF)",
  secondaryUrl: "http://localhost:3000/orders/123/receipt",
} satisfies Props;

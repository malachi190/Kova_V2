import { Body, Container, Head, Hr, Html, Img, Link, Preview, Section, Text } from "react-email";
import type { ReactNode } from "react";
import { c, font } from "./theme";

/**
 * The frame every Kova email shares: forest header with the logo, white card, quiet footer.
 * The logo is attached to the email itself (cid:kova-logo, added by SmtpEmailSender), so it shows
 * without loading anything from the web.
 */
export function Layout({ preview, children, footnote }: { preview: string; children: ReactNode; footnote: string }) {
  return (
    <Html lang="en">
      <Head>
        <meta name="color-scheme" content="light only" />
        <meta name="supported-color-schemes" content="light only" />
      </Head>
      <Preview>{preview}</Preview>
      <Body style={{ backgroundColor: c.ground, margin: 0, padding: "32px 12px", fontFamily: font }}>
        <Container style={{ maxWidth: 560, width: "100%", margin: "0 auto" }}>
          <Section style={{ backgroundColor: c.forest, borderRadius: "24px 24px 0 0", padding: "28px 32px" }}>
            <Img src="cid:kova-logo" width="104" height="32" alt="Kova" style={{ display: "block" }} />
          </Section>
          <Section style={{ backgroundColor: "#ffffff", borderRadius: "0 0 24px 24px", padding: "36px 32px 32px" }}>
            {children}
          </Section>
          <Section style={{ padding: "24px 32px 0" }}>
            <Text style={{ margin: 0, fontSize: 13, lineHeight: "20px", color: c.muted }}>{footnote}</Text>
            <Hr style={{ borderColor: c.line, margin: "16px 0" }} />
            <Text style={{ margin: 0, fontSize: 13, lineHeight: "20px", color: c.muted }}>
              <strong style={{ color: c.forest }}>Kova</strong> · Shop from verified sellers. Your money waits until your
              order arrives.
            </Text>
            <Text style={{ margin: "4px 0 0", fontSize: 13, lineHeight: "20px", color: c.muted }}>
              © 2026 Kova ·{" "}
              <Link href="${siteUrl}" style={{ color: c.leaf, textDecoration: "underline" }}>
                Visit Kova
              </Link>
            </Text>
          </Section>
        </Container>
      </Body>
    </Html>
  );
}

export function Title({ children }: { children: ReactNode }) {
  return (
    <Text style={{ margin: "0 0 12px", fontSize: 26, lineHeight: "32px", fontWeight: 800, letterSpacing: "-0.4px", color: c.ink }}>
      {children}
    </Text>
  );
}

export function P({ children, style }: { children: ReactNode; style?: React.CSSProperties }) {
  return <Text style={{ margin: "0 0 16px", fontSize: 16, lineHeight: "26px", color: c.body, ...style }}>{children}</Text>;
}

/** Big pill button. Tables, not CSS, so Outlook draws it too (react-email handles that). */
export function Cta({ href, children }: { href: string; children: ReactNode }) {
  return (
    <Section style={{ margin: "28px 0 8px" }}>
      <Link
        href={href}
        style={{
          display: "inline-block",
          backgroundColor: c.leaf,
          color: "#ffffff",
          fontSize: 16,
          fontWeight: 700,
          textDecoration: "none",
          padding: "15px 30px",
          borderRadius: 999,
        }}
      >
        {children}
      </Link>
    </Section>
  );
}

/** Small coloured pill above a title, e.g. "Verified seller". */
export function Pill({ children, tone = "sun" }: { children: ReactNode; tone?: "sun" | "mint" | "danger" }) {
  const styles = {
    sun: { backgroundColor: c.sun, color: c.forest },
    mint: { backgroundColor: c.mint, color: c.forest },
    danger: { backgroundColor: c.dangerSoft, color: c.danger },
  }[tone];
  return (
    <Text
      style={{
        ...styles,
        display: "inline-block",
        margin: "0 0 16px",
        padding: "6px 14px",
        borderRadius: 999,
        fontSize: 13,
        lineHeight: "18px",
        fontWeight: 700,
      }}
    >
      {children}
    </Text>
  );
}

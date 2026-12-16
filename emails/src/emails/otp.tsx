import { Section, Text } from "react-email";
import { Layout, P, Title } from "../components/layout";
import { c } from "../components/theme";

/** One-time code: sign-up, buyer sign-in. Rendered to templates/email/otp.html (Thymeleaf fills [[${…}]]). */
export default function OtpEmail({ code = "[[${code}]]", purpose = "[[${purpose}]]", minutes = "[[${minutes}]]" }) {
  return (
    <Layout
      preview={`${code} is your Kova code`}
      footnote="You got this email because someone entered this address on Kova. If that wasn't you, you can ignore it: nothing happens without the code."
    >
      <Title>Your Kova code</Title>
      <P>Use this code to {purpose}.</P>
      <Section style={{ backgroundColor: c.mint, borderRadius: 18, padding: "26px 16px", textAlign: "center", margin: "8px 0 12px" }}>
        <Text style={{ margin: 0, fontSize: 40, lineHeight: "44px", fontWeight: 800, letterSpacing: "12px", color: c.forest }}>{code}</Text>
      </Section>
      <P style={{ fontSize: 14, color: c.muted, textAlign: "center" }}>It expires in {minutes} minutes.</P>
      <Section style={{ backgroundColor: c.sunSoft, borderRadius: 14, padding: "14px 18px" }}>
        <Text style={{ margin: 0, fontSize: 14, lineHeight: "22px", color: c.forest }}>
          <strong>Keep it to yourself.</strong> Kova will never call, text or message you for this code.
        </Text>
      </Section>
    </Layout>
  );
}

OtpEmail.PreviewProps = { code: "482913", purpose: "sign in to Kova", minutes: "10" };

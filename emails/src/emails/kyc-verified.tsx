import { Column, Row, Section, Text } from "react-email";
import { Cta, Layout, P, Pill, Title } from "../components/layout";
import { c } from "../components/theme";

const next = [
  { done: true, text: "Store created" },
  { done: true, text: "Identity verified" },
  { done: false, text: "Add your payout account, so buyers' payments reach your bank" },
];

/** KYC passed. Rendered to templates/email/kyc-verified.html. */
export default function KycVerifiedEmail({ storeName = "[[${storeName}]]", onboardingUrl = "${onboardingUrl}" }) {
  return (
    <Layout preview={`${storeName} is verified on Kova`} footnote="You got this email because you're setting up a store on Kova.">
      <Pill>Verified seller</Pill>
      <Title>You&apos;re verified, {storeName}</Title>
      <P>Your identity check went through. Buyers will see the verified badge on your store, so they know they&apos;re buying from a real person.</P>
      <Section style={{ border: `1px solid ${c.line}`, borderRadius: 16, padding: "8px 18px", margin: "8px 0 4px" }}>
        {next.map((item) => (
          <Row key={item.text} style={{ margin: "10px 0" }}>
            <Column style={{ width: 34, verticalAlign: "top" }}>
              <Text
                style={{
                  margin: 0,
                  width: 24,
                  height: 24,
                  lineHeight: "24px",
                  borderRadius: 12,
                  textAlign: "center",
                  fontSize: 13,
                  fontWeight: 800,
                  backgroundColor: item.done ? c.leaf : c.sun,
                  color: item.done ? "#ffffff" : c.forest,
                }}
              >
                {item.done ? "✓" : "3"}
              </Text>
            </Column>
            <Column>
              <Text style={{ margin: 0, fontSize: 15, lineHeight: "24px", color: item.done ? c.muted : c.ink, fontWeight: item.done ? 400 : 700 }}>
                {item.text}
              </Text>
            </Column>
          </Row>
        ))}
      </Section>
      <Cta href={onboardingUrl}>Add payout account</Cta>
    </Layout>
  );
}

KycVerifiedEmail.PreviewProps = { storeName: "Amaka Thrifts", onboardingUrl: "http://localhost:3000/vendor/onboarding" };

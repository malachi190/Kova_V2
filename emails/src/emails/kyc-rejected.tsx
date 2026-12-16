import { Section, Text } from "react-email";
import { Cta, Layout, P, Pill, Title } from "../components/layout";
import { c } from "../components/theme";

const tips = [
  "Your first and last name on Kova match your BVN exactly",
  "Your date of birth is the one on your BVN record",
  "The BVN has all 11 digits",
];

/** KYC failed. Rendered to templates/email/kyc-rejected.html. */
export default function KycRejectedEmail({
  storeName = "[[${storeName}]]",
  reason = "[[${reason}]]",
  onboardingUrl = "${onboardingUrl}",
}) {
  return (
    <Layout preview="We couldn't verify your identity yet" footnote="You got this email because you're setting up a store on Kova.">
      <Pill tone="danger">Check didn&apos;t pass</Pill>
      <Title>We couldn&apos;t verify your identity yet</Title>
      <P>
        The identity check for <strong style={{ color: c.ink }}>{storeName}</strong> didn&apos;t go through. Nothing is wrong with your
        account; you can fix the details and try again.
      </P>
      <Section style={{ backgroundColor: c.dangerSoft, borderRadius: 14, padding: "14px 18px", margin: "0 0 20px" }}>
        <Text style={{ margin: 0, fontSize: 14, lineHeight: "22px", color: c.danger }}>
          <strong>Reason:</strong> {reason}
        </Text>
      </Section>
      <Text style={{ margin: "0 0 8px", fontSize: 15, fontWeight: 700, color: c.ink }}>Before you try again, check that:</Text>
      {tips.map((tip) => (
        <Text key={tip} style={{ margin: "0 0 6px", fontSize: 15, lineHeight: "24px", color: c.body }}>
          <span style={{ color: c.leaf, fontWeight: 800 }}>✓</span>&nbsp;&nbsp;{tip}
        </Text>
      ))}
      <Cta href={onboardingUrl}>Try again</Cta>
    </Layout>
  );
}

KycRejectedEmail.PreviewProps = {
  storeName: "Amaka Thrifts",
  reason: "The name or date of birth doesn't match your BVN.",
  onboardingUrl: "http://localhost:3000/vendor/onboarding",
};

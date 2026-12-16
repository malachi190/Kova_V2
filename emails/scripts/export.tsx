/**
 * Renders the React Email templates to Thymeleaf HTML templates the backend fills in:
 *   [[${x}]] in text  → Thymeleaf escapes and inserts the value
 *   href="${x}"       → rewritten to th:href="${x}" (Thymeleaf only fills attributes through th:*)
 * Output: backend/src/main/resources/templates/email/<name>.html. Run `pnpm export` after any change
 * and commit the result (the backend does not run Node).
 */
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { render } from "react-email";
import KycRejectedEmail from "../src/emails/kyc-rejected";
import KycVerifiedEmail from "../src/emails/kyc-verified";
import OtpEmail from "../src/emails/otp";

const out = resolve(dirname(fileURLToPath(import.meta.url)), "../../backend/src/main/resources/templates/email");
const templates = { otp: <OtpEmail />, "kyc-verified": <KycVerifiedEmail />, "kyc-rejected": <KycRejectedEmail /> };

mkdirSync(out, { recursive: true });
for (const [name, element] of Object.entries(templates)) {
  let html = await render(element);
  html = html.replace(/href="\$\{(\w+)\}"/g, 'th:href="${$1}"');
  if (/(?<!th:)href="\$\{/.test(html)) throw new Error(`${name}: unconverted link placeholder`);
  html = html.replace("<html", '<html xmlns:th="http://www.thymeleaf.org"');
  const header = "<!-- Generated from emails/src/emails/" + name + ".tsx by `pnpm export`. Do not edit by hand. -->\n";
  writeFileSync(`${out}/${name}.html`, header + html);
  console.log(`wrote templates/email/${name}.html (${html.length} bytes)`);
}

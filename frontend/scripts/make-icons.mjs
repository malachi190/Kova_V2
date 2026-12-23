// Makes the installable app's icons from src/app/icon.svg. Run after changing the logo: node scripts/make-icons.mjs
// Uses the copy of sharp that comes with Next.js.
import { mkdir, readFile } from "node:fs/promises";
import { createRequire } from "node:module";

const sharp = createRequire(createRequire(import.meta.url).resolve("next/package.json"))("sharp");
const svg = await readFile("src/app/icon.svg", "utf8");
// Maskable: phones cut their own shape, so the background fills the square and the mark sits in the safe middle.
const mark = svg.replace(/<rect[^>]*\/>/, "").replace(/^<svg[^>]*>|<\/svg>\s*$/g, "");
const maskable = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 32 32"><rect width="32" height="32" fill="#0b3b2c"/><g transform="translate(4.4 4.4) scale(0.725)">${mark}</g></svg>`;

await mkdir("public/icons", { recursive: true });
for (const [file, source, size] of [["icon-192", svg, 192], ["icon-512", svg, 512], ["maskable-512", maskable, 512]]) {
  await sharp(Buffer.from(source), { density: 1200 }).resize(size, size).png().toFile(`public/icons/${file}.png`);
}

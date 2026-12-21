// Lists catalog gaps that make good first contributions. Read-only: prints a report, changes nothing.
// Usage: node scripts/catalog-gaps.mjs [--json]
import { readFileSync } from 'node:fs';

const tools = JSON.parse(readFileSync(new URL('../data/tools.json', import.meta.url), 'utf8')).tools;
const THIN_CATEGORY = 25;

const counts = {};
for (const tool of tools) counts[tool.category] = (counts[tool.category] ?? 0) + 1;
const thinCategories = Object.entries(counts)
  .filter(([, count]) => count < THIN_CATEGORY)
  .sort((a, b) => a[1] - b[1])
  .map(([category, count]) => ({ category, count }));

const vagueVersions = tools.filter((tool) => /^latest$/i.test(String(tool.version).trim())).map((tool) => tool.name);

const byUrl = new Map();
for (const tool of tools) {
  const key = tool.url.replace(/\/+$/, '').toLowerCase();
  byUrl.set(key, [...(byUrl.get(key) ?? []), tool.name]);
}
const sharedUrls = [...byUrl.entries()]
  .filter(([, names]) => names.length > 1)
  .map(([url, names]) => ({ url, names }));

const report = { total: tools.length, thinCategories, vagueVersions, sharedUrls };

if (process.argv.includes('--json')) {
  console.log(JSON.stringify(report, null, 2));
} else {
  console.log(`Catalog: ${report.total} listings\n`);
  console.log(`Categories with fewer than ${THIN_CATEGORY} listings (add tools here):`);
  for (const { category, count } of thinCategories) console.log(`  ${category}: ${count}`);
  console.log(`\nListings whose version is just "Latest" (${vagueVersions.length}), use the real release version where the tool has numbered releases (hosted apps can stay "Latest"):`);
  console.log(`  ${vagueVersions.join(', ')}`);
  console.log(`\nListings sharing one generic URL (${sharedUrls.length}), point each to its own official page:`);
  for (const { url, names } of sharedUrls) console.log(`  ${url}: ${names.join(', ')}`);
}

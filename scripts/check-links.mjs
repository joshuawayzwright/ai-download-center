// Checks every official URL in data/tools.json and writes a Markdown report to link-report.md.
// Exits 0 either way; the report's first line says how many links are broken.
import { readFileSync, writeFileSync } from 'node:fs';

const tools = JSON.parse(readFileSync(new URL('../data/tools.json', import.meta.url), 'utf8')).tools;
const TIMEOUT_MS = 20000;
// Many sites answer bots with these codes even though they work in a browser.
const BOT_BLOCK_CODES = new Set([401, 403, 429, 503]);
const DEAD_SITE_ERRORS = new Set(['ENOTFOUND', 'EAI_AGAIN', 'ECONNREFUSED', 'ECONNRESET', 'CERT_HAS_EXPIRED', 'ERR_TLS_CERT_ALTNAME_INVALID']);

async function check(url) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    const response = await fetch(url, {
      redirect: 'follow',
      signal: controller.signal,
      headers: { 'user-agent': 'Mozilla/5.0 (compatible; AI-Download-Center-link-check)' },
    });
    if (response.ok) return { status: 'ok', code: response.status, finalUrl: response.url };
    if (BOT_BLOCK_CODES.has(response.status)) return { status: 'blocked', code: response.status };
    return { status: 'broken', code: response.status };
  } catch (error) {
    if (error.name === 'AbortError') return { status: 'broken', code: 'timeout' };
    const code = error.cause?.code || error.message;
    // Only "the site isn't there" errors count as broken. Others (oversized headers, incomplete
    // certificate chains) come from this checker being stricter than browsers.
    return { status: DEAD_SITE_ERRORS.has(code) ? 'broken' : 'unverified', code };
  } finally {
    clearTimeout(timer);
  }
}

const results = [];
for (let i = 0; i < tools.length; i += 10) {
  const batch = tools.slice(i, i + 10);
  results.push(...await Promise.all(batch.map(async (tool) => ({ tool, ...(await check(tool.url)) }))));
}

const broken = results.filter((r) => r.status === 'broken');
const blocked = results.filter((r) => r.status === 'blocked' || r.status === 'unverified');
const moved = results.filter((r) => r.status === 'ok' && r.finalUrl && new URL(r.finalUrl).host !== new URL(r.tool.url).host);

const lines = [
  `**${broken.length} broken** of ${results.length} links checked on ${new Date().toISOString().slice(0, 10)}.`,
  '',
];
if (broken.length) {
  lines.push('### Broken', '', '| Tool | URL | Result |', '|---|---|---|');
  broken.forEach((r) => lines.push(`| ${r.tool.name} | ${r.tool.url} | ${r.code} |`));
  lines.push('');
}
if (moved.length) {
  lines.push('### Moved to a new domain (update the URL)', '', '| Tool | Old URL | Now |', '|---|---|---|');
  moved.forEach((r) => lines.push(`| ${r.tool.name} | ${r.tool.url} | ${r.finalUrl} |`));
  lines.push('');
}
if (blocked.length) {
  // Grouped by host and capped, because Hugging Face rate limits can make this list hundreds
  // long, and GitHub rejects issue bodies over 65,536 characters.
  const byHost = new Map();
  blocked.forEach((r) => {
    const host = new URL(r.tool.url).host;
    byHost.set(host, [...(byHost.get(host) || []), r]);
  });
  lines.push(`<details><summary>${blocked.length} sites couldn't be verified automatically (usually fine in a browser)</summary>`, '');
  [...byHost].sort((a, b) => b[1].length - a[1].length).forEach(([host, rows]) => {
    if (rows.length > 3) {
      const codes = [...new Set(rows.map((r) => r.code))].join(', ');
      lines.push(`- ${host}: ${rows.length} links (${codes})`);
    } else {
      rows.forEach((r) => lines.push(`- ${r.tool.name}: ${r.tool.url} (${r.code})`));
    }
  });
  lines.push('', '</details>');
}

const MAX_REPORT = 60000;
let report = lines.join('\n') + '\n';
if (report.length > MAX_REPORT) {
  report = `${report.slice(0, MAX_REPORT)}\n\n_Report cut at ${MAX_REPORT} characters; run \`node scripts/check-links.mjs\` for the full list._\n`;
}
writeFileSync('link-report.md', report);
console.log(lines[0]);

import { readFile, writeFile } from 'node:fs/promises';
import { createRequire } from 'node:module';

// Adds Hugging Face model cards to data/tools.json, most-downloaded first.
//
//   node scripts/expand-catalog.mjs              # top up to 1,000 entries
//   node scripts/expand-catalog.mjs --add 500    # add 500 new cards
//   node scripts/expand-catalog.mjs --target 1500 --min-likes 25
//
// New cards need at least --min-likes likes (default 10), so near-empty uploads stay out.
const arg = (flag) => {
  const i = process.argv.indexOf(flag);
  return i === -1 ? undefined : Number(process.argv[i + 1]);
};
const MIN_LIKES = arg('--min-likes') ?? 10;
const PAGE_URL = 'https://huggingface.co/api/models?sort=downloads&direction=-1&limit=1000&full=true';
const MAX_PAGES = 20;
// Classification and test-fixture filtering are shared with the site and the normalizer.
const require = createRequire(import.meta.url);
const { classify, describe } = require('../hf-classify.js');
const { isTestFixture, isSafetyStripped } = require('./hf-fixtures.cjs');

const catalogPath = new URL('../data/tools.json', import.meta.url);
const catalog = JSON.parse(await readFile(catalogPath, 'utf8'));
const tools = Array.isArray(catalog.tools) ? catalog.tools : [];
const existingNames = new Set(tools.map((tool) => tool.name.toLowerCase()));

const TARGET_SIZE = arg('--add') !== undefined ? tools.length + arg('--add') : arg('--target') ?? 1000;

if (tools.length >= TARGET_SIZE) {
  console.log(`Catalog already has ${tools.length} entries; no expansion needed.`);
  process.exit(0);
}

// Follows the API's Link header page by page until the target is reached.
async function* hfModels() {
  let url = PAGE_URL;
  for (let page = 0; url && page < MAX_PAGES; page += 1) {
    const response = await fetch(url, { headers: { 'user-agent': 'ai-download-center-catalog-expander' } });
    if (!response.ok) throw new Error(`Hugging Face returned ${response.status}`);
    yield* await response.json();
    url = /<([^>]+)>;\s*rel="next"/.exec(response.headers.get('link') || '')?.[1];
  }
}

const startSize = tools.length;
for await (const model of hfModels()) {
  if (tools.length >= TARGET_SIZE) break;

  const modelId = String(model.id || '').trim();
  if (!modelId || existingNames.has(modelId.toLowerCase())) continue;

  const tags = Array.isArray(model.tags) ? model.tags : [];
  if (isTestFixture(modelId, model) || isSafetyStripped(modelId, model)) continue;
  if ((model.likes ?? 0) < MIN_LIKES) continue;
  if (model.private || model.disabled) continue;
  const { category, task, label } = classify(model);
  const licenseTag = tags.find((tag) => tag.startsWith('license:'));
  const extra = tags.filter((t) => !/^(license:|region:|arxiv:|base_model:|dataset:|endpoints_compatible|autotrain_compatible|deploy:|doi:)/.test(t) && t !== task);
  const modelTags = [...new Set(['community', 'hugging-face', task, ...extra.slice(0, 3)])].slice(0, 6);
  const name = modelId;

  tools.push({
    name,
    company: model.author || modelId.split('/')[0] || 'Hugging Face',
    category,
    platform: 'Hugging Face model',
    version: model.lastModified ? `Updated ${model.lastModified.slice(0, 10)}` : 'Community model',
    price: licenseTag ? licenseTag.slice('license:'.length) : 'Review license',
    tags: modelTags,
    description: describe(model, label),
    url: `https://huggingface.co/${modelId.split('/').map(encodeURIComponent).join('/')}`,
    source: 'hugging-face',
  });
  existingNames.add(name.toLowerCase());
}

if (tools.length < TARGET_SIZE) {
  throw new Error(`Only expanded to ${tools.length} entries; expected ${TARGET_SIZE}.`);
}

catalog.tools = tools;
// Keep the file's one-entry-per-line layout so diffs stay readable.
const format = (value) => (Array.isArray(value) ? `[${value.map((item) => JSON.stringify(item)).join(', ')}]` : JSON.stringify(value));
const rows = tools.map((tool) => `    { ${Object.entries(tool).map(([key, value]) => `${JSON.stringify(key)}: ${format(value)}`).join(', ')} }`);
await writeFile(catalogPath, `{\n  "tools": [\n${rows.join(',\n')}\n  ]\n}\n`);
console.log(`Added ${tools.length - startSize} Hugging Face cards; catalog now has ${tools.length} entries.`);
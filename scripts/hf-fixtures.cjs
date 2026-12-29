// Detects Hugging Face repos that exist only for automated tests or CI pipelines.
// They rank high by downloads because CI systems pull them constantly, but they aren't
// usable models, so the catalog excludes them.
const FIXTURE_AUTHORS = /(^|-)internal-testing$|-testing$|^nm-testing$/i;
const FIXTURE_NAMES = /tiny-random|(^|\/)tiny-[A-Za-z0-9_.]*For(CausalLM|SequenceClassification|ConditionalGeneration|MaskedLM)|tiny-clip|^ggml-org\/models-moved$/i;

function isTestFixture(id, model = {}) {
  const author = String(model.author || id.split('/')[0] || '');
  return FIXTURE_AUTHORS.test(author) || FIXTURE_NAMES.test(id);
}

// Detects models whose safety training was deliberately removed ("uncensored", "abliterated",
// "heretic" and similar fine-tunes) and models made to generate adult content. They rank high
// by downloads, but a general directory shouldn't list them. Safety tools such as NSFW
// detectors and classifiers aren't matched.
const SAFETY_STRIPPED = /uncensor|abliterat|heretic|dealign|jailbr[eo]ak/i;
const ADULT = /nsfw|lewd|erotic|porn|hentai|nude/i;
const SAFETY_TOOL = /detect|classif|filter|moderat|safety|guard/i;

function isSafetyStripped(id, model = {}) {
  const tags = Array.isArray(model.tags) ? model.tags.join(' ') : '';
  const text = `${id} ${model.author || ''} ${tags}`;
  return SAFETY_STRIPPED.test(text) || (ADULT.test(id) && !SAFETY_TOOL.test(id));
}

module.exports = { isTestFixture, isSafetyStripped };

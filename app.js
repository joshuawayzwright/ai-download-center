const toolGrid = document.getElementById('toolGrid');
const searchInput = document.getElementById('searchInput');
const resultsText = document.getElementById('resultsText');
const countModels = document.getElementById('count-models');
const countCategories = document.getElementById('count-categories');
const filterButtons = document.querySelectorAll('.filter-btn');
const collectionCards = document.querySelectorAll('[data-collection]');
const liveSearchStatus = document.getElementById('liveSearchStatus');
const loadMoreModels = document.getElementById('loadMoreModels');
const searchLiveButton = document.getElementById('searchLiveModels');
const showMoreTools = document.getElementById('showMoreTools');
// Cards are drawn in pages so typing stays fast with 1,500+ entries.
const CARD_PAGE = 120;
let filteredTools = [];
let shownCount = 0;

let currentFilter = filterFromUrl();
let tools = [];
let curatedTools = [];
let liveTools = [];
let liveSearchController;
let liveSearchRequest = 0;
let liveSearchQuery = '';
let liveNextPageUrl = null;
const catalogCacheKey = 'ai-download-center:catalog:v1';

function escapeHtml(value) {
  return String(value ?? '').replace(/[&<>"']/g, (character) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;',
  })[character]);
}

function normalizeSearchText(value) {
  return String(value ?? '').toLowerCase().replace(/[-_./]+/g, ' ').replace(/\s+/g, ' ').trim();
}

// Live search results use the same classifier as the imported catalog entries (hf-classify.js).
function toCommunityModel(model) {
  const modelTags = Array.isArray(model.tags) ? model.tags : [];
  const modelId = String(model.id || 'Unknown model');
  const company = String(model.author || modelId.split('/')[0] || 'Hugging Face');
  const { category, task, label } = window.HFClassify.classify(model);
  const licenseTag = modelTags.find((tag) => tag.startsWith('license:'));
  const extra = modelTags.filter((tag) => !/^(license:|region:|arxiv:|base_model:|dataset:|endpoints_compatible|autotrain_compatible|deploy:|doi:)/.test(tag) && tag !== task);
  const tags = [...new Set(['community', 'hugging-face', task, ...extra.slice(0, 3)])].slice(0, 6);
  const modelPath = modelId.split('/').map((part) => encodeURIComponent(part)).join('/');

  return {
    name: modelId,
    company,
    category,
    platform: 'Hugging Face',
    version: model.lastModified ? `Updated ${model.lastModified.slice(0, 10)}` : 'Community model',
    price: licenseTag ? licenseTag.slice('license:'.length) : 'Review license',
    tags,
    description: window.HFClassify.describe(model, label),
    url: `https://huggingface.co/${modelPath}`,
    source: 'hugging-face',
    live: true,
  };
}

function setLiveSearchStatus(message) {
  if (!liveSearchStatus) return;
  liveSearchStatus.textContent = message;
  liveSearchStatus.hidden = !message;
}

function getNextModelPage(linkHeader) {
  const nextLink = linkHeader?.match(/<([^>]+)>\s*;\s*rel="next"/);
  if (!nextLink) return null;
  try {
    const url = new URL(nextLink[1]);
    return url.origin === 'https://huggingface.co' && url.pathname === '/api/models' ? url.href : null;
  } catch { return null; }
}

async function loadTools() {
  toolGrid.setAttribute('aria-busy', 'true');
  let data;
  let usingCachedCatalog = false;

  try {
    const response = await fetch('./data/tools.json?v=20261001-classify1');
    if (!response.ok) throw new Error(`Catalog request returned ${response.status}`);
    data = await response.json();
    try {
      localStorage.setItem(catalogCacheKey, JSON.stringify(data));
    } catch (cacheError) {
      console.warn('Catalog cache could not be saved:', cacheError);
    }
  } catch (error) {
    console.error('Catalog failed to load:', error);
    try {
      const cachedData = JSON.parse(localStorage.getItem(catalogCacheKey) || 'null');
      if (Array.isArray(cachedData?.tools) && cachedData.tools.length) {
        data = cachedData;
        usingCachedCatalog = true;
      }
    } catch (cacheError) {
      console.warn('Cached catalog is unavailable:', cacheError);
    }

    if (!data) {
      resultsText.textContent = 'Catalog unavailable';
      toolGrid.innerHTML = `
        <div class="empty-state">
          <h3>Catalog temporarily unavailable</h3>
          <p>Check your connection and try again.</p>
          <button class="secondary-btn" id="retryCatalog" type="button">Retry catalog</button>
        </div>
      `;
      document.getElementById('retryCatalog')?.addEventListener('click', () => loadTools(), { once: true });
      toolGrid.removeAttribute('aria-busy');
      return;
    }
  }

  // Sponsored listings always come first; the sort is stable, so the rest keep their order.
  curatedTools = [...data.tools].sort((a, b) => Number(Boolean(b.sponsored)) - Number(Boolean(a.sponsored)));
  tools = [...curatedTools, ...liveTools];

  const handPicked = curatedTools.filter((tool) => tool.source !== 'hugging-face').length;
  countModels.textContent = handPicked;
  countCategories.textContent = new Set(curatedTools.map((tool) => tool.category)).size;
  const countCommunity = document.getElementById('count-community');
  if (countCommunity) countCommunity.textContent = (curatedTools.length - handPicked).toLocaleString('en-US');
  document.querySelectorAll('[data-count-for]').forEach((element) => {
    const count = curatedTools.filter((tool) => matchesFilter(tool, element.dataset.countFor)).length;
    element.textContent = `${count} listings`;
  });
  filterButtons.forEach((button) => {
    const selected = button.dataset.filter === currentFilter;
    button.classList.toggle('active', selected);
    button.setAttribute('aria-pressed', String(selected));
  });
  renderSpotlightAndRanking();
  renderTools();
  toolGrid.removeAttribute('aria-busy');
  if (usingCachedCatalog) setLiveSearchStatus('Offline mode: showing the last saved catalog.');

  syncUrlState({ replace: true }); // Drop legacy q parameters without transmitting them.
}

// A filter is 'all' or a space-separated list of categories/tags; a tool matches if it has any of them.
function matchesFilter(tool, filter) {
  if (filter === 'all') return true;
  return filter.split(' ').some((value) => tool.category === value || (tool.tags || []).includes(value));
}

function filterFromUrl() {
  const filter = new URLSearchParams(window.location.search).get('filter');
  const knownFilter = [...filterButtons].some((button) => button.dataset.filter === filter)
    || [...collectionCards].some((card) => card.dataset.collection === filter);
  return knownFilter ? filter : 'all';
}

function syncUrlState({ replace = false, hash = window.location.hash || '' } = {}) {
  const params = new URLSearchParams();
  if (currentFilter !== 'all') params.set('filter', currentFilter);
  const query = params.toString();
  const url = `${window.location.pathname}${query ? `?${query}` : ''}${hash}`;
  window.history[replace ? 'replaceState' : 'pushState']({}, '', url);
}

function setFilter(filter, options = {}) {
  currentFilter = filter;
  filterButtons.forEach((button) => {
    const selected = button.dataset.filter === filter;
    button.classList.toggle('active', selected);
    button.setAttribute('aria-pressed', String(selected));
  });
  renderTools();
  syncUrlState(options);
}

function renderTools() {
  const searchTerm = normalizeSearchText(searchInput.value);
  const filtered = tools.filter((tool) => {
    const matchesCategory = matchesFilter(tool, currentFilter);
    const haystack = [
      tool.name,
      tool.company,
      tool.category,
      tool.description,
      tool.platform,
      (tool.tags || []).join(' '),
    ]
      .join(' ')
      .toLowerCase();

    const matchesSearch = normalizeSearchText(haystack).includes(searchTerm);
    return matchesCategory && matchesSearch;
  });

  const liveCount = filtered.filter((tool) => tool.live).length;
  resultsText.textContent = `Showing ${filtered.length} ${filtered.length === 1 ? 'entry' : 'entries'}${liveCount ? `, including ${liveCount} live Hugging Face results` : ''}`;

  if (!filtered.length) {
    toolGrid.innerHTML = `
      <div class="empty-state">
        <h3>No matches found</h3>
        <p>Try a different search term or switch back to the full catalog.</p>
      </div>
    `;
    if (showMoreTools) showMoreTools.hidden = true;
    return;
  }

  filteredTools = filtered;
  shownCount = 0;
  toolGrid.innerHTML = '';
  showMoreCards();
}

function makeLogo(company) {
  const initials = String(company)
    .split(/\s+|[\-&]/)
    .filter(Boolean)
    .slice(0, 2)
    .map((part) => part[0]?.toUpperCase() || '')
    .join('') || 'AI';

  return `<span class="company-logo" aria-label="${escapeHtml(company)} logo">${escapeHtml(initials)}</span>`;
}


function cardHtml(tool) {
  return `
        <article class="tool-card${tool.sponsored ? ' is-sponsored' : ''}">
          <div class="card-top">
            <span class="card-badges">
              <span class="tool-badge">${escapeHtml(tool.category)}</span>
              ${tool.sponsored ? '<span class="sponsored-badge">Sponsored</span>' : ''}
            </span>
            <span class="tool-price">${escapeHtml(tool.price)}</span>
          </div>

          <div>
            <div class="company-row">
              ${makeLogo(tool.company)}
              <div>
                <h3 class="tool-name">${escapeHtml(tool.name)}</h3>
                <div class="tool-meta">
                  <span>${escapeHtml(tool.company)}</span>
                  <span>${escapeHtml(tool.platform)}</span>
                </div>
              </div>
            </div>
          </div>

          <p class="tool-description">${escapeHtml(tool.description)}</p>

          <div class="tool-meta">
            ${(tool.tags || []).map((tag) => `<span>${escapeHtml(tag)}</span>`).join('')}
          </div>

          <div class="card-footer">
            <span>${escapeHtml(tool.version)}</span>
              <a class="card-link" href="${escapeHtml(tool.affiliateUrl || tool.url)}" target="_blank" rel="${tool.affiliateUrl || tool.sponsored ? 'sponsored noopener' : 'noopener'}" aria-label="${escapeHtml(tool.name)} ${tool.source === 'hugging-face' ? 'model card' : tool.category === 'android' ? 'APK download page' : 'official site'} (opens in a new tab)">${tool.source === 'hugging-face' ? 'Model card' : tool.category === 'android' ? 'Download APK' : 'Official source'}</a>
          </div>
        </article>
      `;
}

function showMoreCards() {
  const next = filteredTools.slice(shownCount, shownCount + CARD_PAGE);
  toolGrid.insertAdjacentHTML('beforeend', next.map(cardHtml).join(''));
  shownCount += next.length;
  const remaining = filteredTools.length - shownCount;
  if (showMoreTools) {
    showMoreTools.hidden = remaining <= 0;
    showMoreTools.textContent = `Show ${Math.min(remaining, CARD_PAGE)} more of ${remaining.toLocaleString('en-US')}`;
  }
}

async function searchLiveModels(query, pageUrl = null) {
  const requestId = ++liveSearchRequest;
  liveSearchController?.abort();
  liveSearchController = new AbortController();
  const loadingNextPage = Boolean(pageUrl);
  loadMoreModels.disabled = true;
  setLiveSearchStatus(loadingNextPage ? 'Loading more community models...' : 'Searching live community models...');

  try {
    const parameters = new URLSearchParams({ search: query, sort: 'downloads', direction: '-1', limit: '100' });
    const requestUrl = pageUrl || `https://huggingface.co/api/models?${parameters}`;
    const response = await fetch(requestUrl, { signal: liveSearchController.signal });
    if (!response.ok) throw new Error(`Model registry returned ${response.status}`);

    const models = await response.json();
    if (requestId !== liveSearchRequest || searchInput.value.trim() !== query) return;

    const curatedNames = new Set(curatedTools.map((tool) => tool.name.toLowerCase()));
    const knownNames = new Set([...curatedNames, ...liveTools.map((tool) => tool.name.toLowerCase())]);
    const pageTools = models
      .filter((model) => !curatedNames.has(String(model.id).toLowerCase()))
      .map(toCommunityModel);
    const uniquePageTools = pageTools.filter((tool) => {
      const key = tool.name.toLowerCase();
      if (knownNames.has(key)) return false;
      knownNames.add(key);
      return true;
    });
    liveTools = loadingNextPage ? [...liveTools, ...uniquePageTools] : uniquePageTools;
    liveNextPageUrl = getNextModelPage(response.headers.get('Link'));
    tools = [...curatedTools, ...liveTools];
    renderTools();
    loadMoreModels.hidden = !liveNextPageUrl;
    setLiveSearchStatus(`Loaded ${liveTools.length} live models from Hugging Face.`);
  } catch (error) {
    if (error.name === 'AbortError' || requestId !== liveSearchRequest) return;
    setLiveSearchStatus(loadingNextPage
      ? 'Could not load more live models. You can retry.'
      : 'Live model search is unavailable; hand-picked listings are still shown.');
  } finally {
    if (requestId === liveSearchRequest) loadMoreModels.disabled = false;
  }
}

function handleSearchInput() {
  liveSearchController?.abort();
  liveSearchRequest += 1;
  liveTools = [];
  liveSearchQuery = '';
  liveNextPageUrl = null;
  loadMoreModels.hidden = true;
  loadMoreModels.disabled = false;
  tools = [...curatedTools];
  setLiveSearchStatus('');
  renderTools();
  syncUrlState({ replace: true });

  // Typing filters bundled metadata only. External search requires a separate click.
}

function restoreUrlState() {
  currentFilter = filterFromUrl();
  searchInput.value = '';
  filterButtons.forEach((button) => {
    const selected = button.dataset.filter === currentFilter;
    button.classList.toggle('active', selected);
    button.setAttribute('aria-pressed', String(selected));
  });
  handleSearchInput();
}

function renderSpotlightAndRanking() {
  const spotlightName = document.getElementById('spotlightName');
  const spotlightDescription = document.getElementById('spotlightDescription');
  const spotlightCategory = document.getElementById('spotlightCategory');
  const spotlightCompany = document.getElementById('spotlightCompany');
  const spotlightLink = document.getElementById('spotlightLink');
  const rankList = document.getElementById('rankList');

  if (!spotlightName || !spotlightDescription || !spotlightCategory || !spotlightCompany || !spotlightLink || !rankList) {
    return;
  }

  // Editorial picks are never paid placements.
  const editorial = curatedTools.filter((tool) => !tool.sponsored);
  const spotlight = editorial.find((tool) => tool.category === 'llm') || editorial[0];
  const topItems = editorial.slice(0, 5);

  spotlightName.textContent = spotlight.name;
  spotlightDescription.textContent = spotlight.description;
  spotlightCategory.textContent = spotlight.category;
  spotlightCompany.textContent = spotlight.company;
  spotlightLink.href = spotlight.affiliateUrl || spotlight.url;

  rankList.innerHTML = topItems
    .map(
      (tool, index) => `
        <li class="rank-item">
          <div class="rank-label">
            <strong>${index + 1}</strong>
            <span class="rank-name">${escapeHtml(tool.name)}</span>
          </div>
          <span>${escapeHtml(tool.company)}</span>
        </li>
      `
    )
    .join('');
}

function setupListingLinks() {
  const config = window.SITE_CONFIG || {};
  const repoUrl = config.repoUrl || 'https://github.com/joshuawayzwright/ai-download-center';
  document.getElementById('submitToolLink').href = `${repoUrl}/issues/new?template=submit-tool.yml`;
  document.getElementById('featuredLink').href = config.featuredCheckoutUrl || `${repoUrl}/issues/new?template=featured-listing.yml`;
  if (config.featuredPrice) document.getElementById('featuredPrice').textContent = config.featuredPrice;
  if (config.featuredPeriod) document.getElementById('featuredPeriod').textContent = config.featuredPeriod;

  ['manageBillingNav', 'manageBillingFooter'].forEach((id) => {
    const link = document.getElementById(id);
    if (!link || !config.billingPortalUrl) return;
    link.href = config.billingPortalUrl;
    link.hidden = false;
  });
}

// Remove legacy query text immediately; the original network request/history cannot be undone.
if (new URLSearchParams(window.location.search).has('q')) {
  const clean = new URL(window.location.href); clean.searchParams.delete('q');
  window.history.replaceState({}, '', clean.pathname + clean.search + clean.hash);
}
setupListingLinks();
searchInput.addEventListener('input', handleSearchInput);
showMoreTools?.addEventListener('click', showMoreCards);
searchLiveButton?.addEventListener('click', () => {
  const query = searchInput.value.trim();
  if (query.length < 2) { setLiveSearchStatus('Enter at least two characters to search Hugging Face.'); return; }
  liveSearchQuery = query;
  liveTools = [];
  liveNextPageUrl = null;
  searchLiveModels(query);
});
loadMoreModels.addEventListener('click', () => {
  if (liveSearchQuery && liveNextPageUrl) {
    searchLiveModels(liveSearchQuery, liveNextPageUrl);
  }
});

filterButtons.forEach((button) => {
  button.addEventListener('click', () => setFilter(button.dataset.filter));
});

collectionCards.forEach((card) => {
  card.addEventListener('click', (event) => {
    if (event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) return;
    event.preventDefault();
    setFilter(card.dataset.collection, { hash: '#catalog' });
    const catalog = document.getElementById('catalog');
    catalog.focus({ preventScroll: true });
    catalog.scrollIntoView();
  });
});

window.addEventListener('popstate', restoreUrlState);

loadTools();

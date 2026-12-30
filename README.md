# AI Download Center

A public directory for discovering major AI models, assistants, self-hosted tools, independent AI apps, and official download sources.

**Live site:** https://joshuawayzwright.github.io/ai-download-center/

**Configured featured-listing offer:** $99 USD/month after a 7-day free trial through Stripe. Checkout completion and fulfilment were not re-tested in the 27 October information audit.

**Manage billing:** https://billing.stripe.com/p/login/eVq00je9s5GX8oobxZeAg00

**Maintainer and support:** [hello@thesoloserviceprovider.com.au](mailto:hello@thesoloserviceprovider.com.au)

## Other work in this repository

This repository also holds development source for [The Solo Service Provider](https://thesoloserviceprovider.com.au/), a separate business, including its SOLO AI app. Its release status is tracked in [master issue #31](https://github.com/joshuawayzwright/ai-download-center/issues/31). SOLO's data, payments and governance are kept separate from the directory and from WrightWayz, a not-for-profit association.

## Features

- Search across AI models, chatbot tools, and utilities
- Filter by category such as LLM, chatbot, assistant, self-hosted, image, video, and audio
- Showcase official website and project links
- Search live public Hugging Face models alongside the hand-picked listings
- 1,503 listings (31 December 2026): 132 hand-picked tools and 1,371 community model cards imported from Hugging Face, all checked by the catalog validator. Hand-picked listings link to the official source; community cards link to their Hugging Face page.
- Mobile-friendly landing page and catalog layout
- Easy extension through the JSON-based catalog
- Video planning kit and in-browser video brief builder for the @JoshWrightAI YouTube channel

## YouTube channel workspace

Open [Creator Studio](creator-studio.html) to plan videos for the [@JoshWrightAI](https://www.youtube.com/@JoshWrightAI) YouTube channel. The browser-based planner drafts scripts and upload assets for faceless narration, on-camera, or screen-demo formats. The complete positioning, bio, content pillars, first-video plan, and launch checklist are in [youtube-channel-kit.md](youtube-channel-kit.md).

The planner is a template-based production aid. It does not generate footage, call an AI model, create a YouTube account, or publish videos. Verify facts and cite primary sources before publishing.

## Local development

Use any static file server from the project folder:

```bash
cd ai-download-center
node -e "const http=require('http');const fs=require('fs');const path=require('path');const root=process.cwd();const mime={'.html':'text/html; charset=utf-8','.css':'text/css; charset=utf-8','.js':'application/javascript; charset=utf-8','.json':'application/json; charset=utf-8'};http.createServer((req,res)=>{let p=req.url==='/'?'/index.html':req.url.split('?')[0];const file=path.join(root, p); fs.readFile(file,(err,data)=>{if(err){res.statusCode=404;res.end('Not found');return;} res.setHeader('Content-Type', mime[path.extname(file)] || 'text/plain; charset=utf-8'); res.end(data);} );}).listen(8000,()=>console.log('http://localhost:8000'));"
```

Then open:

```text
http://localhost:8000
```

## Search visibility

The public site is published with GitHub Pages. Submit `https://joshuawayzwright.github.io/ai-download-center/sitemap.xml` to Google Search Console and Bing Webmaster Tools to request indexing. Search rankings and traffic are not guaranteed; keep the catalog current and share useful pages to improve discovery.

## Notes

This directory combines hand-picked listings and imported Hugging Face model cards with on-demand search of Hugging Face's public model API. Live search requires an internet connection and returns up to 100 relevant results per page; use Load more to continue through the registry's matching public results. Private or unlisted models and models outside Hugging Face are not included. Always confirm licensing, usage terms, and platform policies on each model card before using or hosting a model.

To add community model cards (most-downloaded first, at least 10 likes, no test fixtures, no "uncensored" or adult-content models), run:

```bash
node scripts/expand-catalog.mjs --add 500   # or --target 1500
node scripts/validate-catalog.mjs
```

## Listings and revenue

Settings live in [config.js](config.js).

- **Free submissions:** the "Submit a tool" button opens a GitHub issue form ([submit-tool.yml](.github/ISSUE_TEMPLATE/submit-tool.yml)). To accept a submission, add an entry to `data/tools.json`.
- **Featured listings:** the public "Start 7-day free trial" button opens the live Stripe subscription checkout at $99 USD/month after trial. Paid entries use `"sponsored": true` and are clearly labeled Sponsored.
- **Customer billing:** sponsors can update payment details, view invoices, or cancel through the Stripe customer portal linked from the site and confirmation page.
- **Customer support:** billing and listing enquiries use [hello@thesoloserviceprovider.com.au](mailto:hello@thesoloserviceprovider.com.au). Please name AI Download Center in the enquiry.
- **Affiliate links:** run `node scripts/set-affiliate.mjs "<Tool name>" "<https tracking link>"` (or `--remove`, or `--list`), then `node scripts/validate-catalog.mjs`. It sets `"affiliateUrl"` on that one catalog line; the card's link then uses it (marked `rel="sponsored"`) instead of the plain `url`. Which tools run programs, and where to apply, is in [docs/AFFILIATE-PROGRAMS.md](docs/AFFILIATE-PROGRAMS.md).
- **Newsletter:** the signup box on the homepage and guides stays hidden until you set a provider in `config.js`. Easiest: paste your provider's hosted subscribe page (Beehiiv, Kit, Substack, ...) into `newsletterSignupUrl`. For an email box on the page itself, set `newsletterFormAction` to the provider's HTML form action URL and `newsletterEmailField` to its email field name. No provider code loads on the site; the address goes to the provider only when a visitor submits. The [free AI tools starter kit](free-ai-tools.html) is the lead magnet: link it in your welcome email, or print it to PDF (the guide pages have a clean print layout) and attach that. **Current setup:** Klaviyo list "AI Download Center Newsletter" (double opt-in, hosted subscribe page in `config.js`); the "AI Download Center · Welcome" flow emails each confirmed subscriber automatically, and issues are sent as Klaviyo campaigns to that list.

**Guide pages and the catalog:** tool cards on `free-ai-tools.html` and `free-ai-explained.html` carry `data-tool` and `data-price` attributes. `node --test scripts/test-guide-catalog.mjs` (run in CI) fails if a card's price type or official link stops matching `data/tools.json`, or if the starter kit lists a tool that isn't free to start. After changing a catalog entry that appears on those pages, update the page to match.

The footer tells visitors that sponsored placements are paid and that some links are affiliate links. Keep it there: advertising rules in most countries require that disclosure.

## Marketing agents

Ten Claude Code agents in [.claude/agents/](.claude/agents/) draft advertising for the directory: campaign plans, SEO pages, X, LinkedIn, Reddit, newsletter, sponsor outreach, launch posts, video scripts, and a compliance review. Run `/ad-campaign <goal>` in Claude Code to run a full campaign. Drafts land in `marketing/drafts/` for review, and nothing is posted automatically. See [marketing/README.md](marketing/README.md).

## Automations

These GitHub Actions run free on this public repository:

- **Validate catalog** ([validate-catalog.yml](.github/workflows/validate-catalog.yml)): checks `data/tools.json` on every pull request and every push to main (required fields, allowed categories, https links, no duplicates). Run it locally with `node scripts/validate-catalog.mjs`.
- **Weekly link check** ([link-check.yml](.github/workflows/link-check.yml)): every Monday morning (Australian time), it tests every catalog link and opens or updates a "Broken catalog links" issue when any fail. When they're fixed, it closes the issue. You can also run it from the Actions tab.

## Contributing

The whole catalog is one JSON file, so adding or fixing a tool takes about five minutes and no knowledge of the site's code. Start with [CONTRIBUTING.md](CONTRIBUTING.md), pick a [good first issue](https://github.com/joshuawayzwright/ai-download-center/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22), or run `node scripts/catalog-gaps.mjs` to see what the catalog is missing.

### Contributors

Thanks to everyone who has improved the catalog. Each merged contributor is added here.

- [@joshuawayzwright](https://github.com/joshuawayzwright): creator and maintainer

## Project ownership

AI Download Center's concept, design direction, and curation are credited to [@joshuawayzwright](https://github.com/joshuawayzwright). The site implementation was developed with GitHub Copilot and Claude Code. The original project code is covered by the MIT license in [LICENSE](LICENSE). Provider names, model names, logos, and linked resources belong to their respective owners.

## License

MIT

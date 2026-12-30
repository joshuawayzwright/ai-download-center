# Contributing

Thanks for helping improve AI Download Center. It's a free, open directory of AI models, apps and self-hosted tools, and every listing in it is plain JSON in [`data/tools.json`](data/tools.json). You don't need to know the site's code to contribute.

## Add or fix a tool in about five minutes

1. Fork the repository and open `data/tools.json`. You can do this in the browser on GitHub.
2. Add your entry to the `tools` array, or fix an existing one. The values below show the shape only; check every fact against the official site:

   ```json
   {
     "name": "Ollama",
     "company": "Ollama",
     "category": "self-hosted",
     "platform": "macOS, Windows, Linux",
     "version": "0.12",
     "price": "Open source",
     "tags": ["local", "llm", "cli"],
     "description": "Run open-weight language models on your own computer with one command.",
     "url": "https://ollama.com/"
   }
   ```

3. If you can, check it locally: `node scripts/validate-catalog.mjs`. If you can't, CI runs the same check on your pull request.
4. Open a pull request and say where you checked the facts (the official site or release page).

### Field rules

| Field | Rule |
|---|---|
| `name` | Unique in the catalog. |
| `category` | One of the site's filters: `llm`, `nlp`, `chatbot`, `assistant`, `self-hosted`, `vision`, `image`, `audio`, `code`, `video`, `utility`, `android`. |
| `version` | The real release version for tools with numbered releases. Hosted apps with no public version can use `Latest`. |
| `price` | `Free`, `Freemium`, `Paid` or `Open source`. |
| `description` | Plain and factual, 200 characters or fewer. No marketing claims ("best", "#1"). |
| `url` | `https://`, the tool's **own official page**, not a reseller, a review site or an affiliate link. |

Listings are free and reviewed by hand. Paid placement is a separate, clearly labelled featured listing; a pull request never needs to buy one.

## Not sure what to work on?

- Look for issues labelled [`good first issue`](https://github.com/joshuawayzwright/ai-download-center/issues?q=is%3Aissue+is%3Aopen+label%3A%22good+first+issue%22).
- Run `node scripts/catalog-gaps.mjs`. It lists the thinnest categories, versions to confirm and listings that point at a generic home page instead of their own page.
- Found a broken link? The weekly link check opens a "Broken catalog links" issue. Fixing one of those is a great first pull request.

## Other ways to help

- Suggest a tool without editing code by using the [submit a tool](https://github.com/joshuawayzwright/ai-download-center/issues/new?template=submit-tool.yml) form.
- Improve the site's accessibility, search or mobile layout.
- Fix typos or unclear wording in the guides.

## Local preview

From the project root:

```bash
python3 -m http.server 8000   # then open http://localhost:8000
```

## Pull requests

- Keep each pull request to one focused change.
- Run `node scripts/validate-catalog.mjs` when you change `data/tools.json`.
- Every merged contributor is credited in the README.

By contributing, you agree that your contribution is licensed under the project's [MIT licence](LICENSE).

# koaibo website and discovery

The static site is in `docs/`. No Java changes, dependencies, build steps or runtime changes are required. The site uses relative asset links and is designed for the GitHub Pages project URL `https://kobitz.github.io/koaibo/`.

## Publish once

1. Push the patch to `main`.
2. Repository Settings → Pages → Build and deployment → Deploy from a branch → `main` → `/docs` → Save. Check Actions for the Pages deployment result.
3. Visit `https://kobitz.github.io/koaibo/` after deployment completes.
4. Edit the repository's About section (gear icon). Website: `https://kobitz.github.io/koaibo/`. Description: `Open-source Shimeji-compatible desktop pets for Windows and Linux, with dynamic expressions, ambient lighting, system monitoring and optional AI assistants.` Suggested topics: `shimeji shimeji-ee desktop-pet desktop-mascot desktop-companion virtual-pet desktop-customization windows linux open-source java ai-assistant local-ai ollama system-monitor`.
5. Add a prominent `[Official website](https://kobitz.github.io/koaibo/)` link near the top of the existing README, once the site is live. Preserve its existing documentation.

## Google Search Console

Open https://search.google.com/search-console/ and add a URL-prefix property for `https://kobitz.github.io/koaibo/`. Select HTML tag verification, insert the exact meta tag provided by Google into the `<head>` of `docs/index.html` at the comment, commit and push. Once deployed, click Verify. Keep the verification tag in place. Alternatively use Google's HTML file verification in `docs/` if offered and the requested verification URL is accessible.

Submit `https://kobitz.github.io/koaibo/sitemap.xml` in Sitemaps. Use URL Inspection to request indexing for the home page and creator guide. Indexing and ranking are not guaranteed.

A project site lives under `/koaibo/`, so a `docs/robots.txt` would publish at `/koaibo/robots.txt`, not at the hostname root where crawlers look for it. No misleading subdirectory robots file is included. The HTML permits indexing and the sitemap is submitted directly.

## Maintenance

- Keep download buttons on GitHub's `releases/latest` URL.
- For each stable release, update the version shown next to the homepage download and in the What's New heading. Refresh the highlights from CHANGELOG.md and point the release notes link at the matching tag. Review feature copy and setup links for changes users need to know about.
- Commit the homepage changes with the app release. After publishing, verify the live homepage shows the released version and its release notes and download buttons work.
- Edit `docs/index.html` for product features, `docs/creators.html` for the introductory creator guide, and `docs/assets/site.css` for styles.
- The artwork in `docs/assets` is drawn from the supplied koaibo mascot sprite pack. The hop preview uses the pack's actual walk frames, not a capture of the running app. The expression poses are labeled as artwork examples. Replace or supplement these with approved real app captures later; don't publish private desktop screenshots, logs, or memory files.
- The website is static, contains no tracking scripts, and loads all assets locally. If the site URL changes, update canonical URLs, Open Graph URLs, structured data, and sitemap URLs.
- Add a sitemap entry for each new public guide. Keep guides accurate to the release rather than inventing configuration syntax or padding content with keywords.

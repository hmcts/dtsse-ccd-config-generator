---
name: frontend-security-and-dependencies
description: >-
  Security, privacy, session boundaries, and supply-chain rules for HMCTS
  frontend packages. Use when touching URLs, templates, auth demos, npm
  dependencies, or user-generated HTML.
---

# Security, privacy, and dependencies

## Security and privacy (package reality)

These libraries do **not** own production session management. Hosts (XUI, PCS, case services) do. Agents must not invent parallel auth inside shared chrome.

### Hard rules

1. **Nunjucks autoescape on** — `ui-component-lib` contract tests and Docweave demo configure `autoescape: true`. Never disable it to “fix” HTML injection.
2. **Treat macro `html` parameters as dangerous** — GOV.UK Frontend docs require sanitising HTML passed into macros ([Use Nunjucks](https://frontend.design-system.service.gov.uk/use-nunjucks/)).
3. **Open redirects / URL building** — header/footer links go through `urls.ts` (`normaliseRequiredBaseUrl`, `resolveUrl`). Keep validation when extending link builders; do not concatenate untrusted base URLs.
4. **`target="_blank"`** ⇒ always pair with `rel="noopener noreferrer"` (footer already does).
5. **Disable fingerprint headers in demos** — `app.disable("x-powered-by")` in Docweave Express demo; preserve that pattern.
6. **Snapshots are opaque** — Docweave snapshot JSON is not for hosts to parse ad hoc; use package APIs (`parseSnapshot`, `renderHtml`, `describeChanges`). Do not log full snapshots if they may contain sensitive judicial content in real hosts.
7. **No secrets in frontend packages** — no API keys in templates, demos, or client bundles.

### Privacy notes

- Footer defaults link to accessibility, cookies, privacy, terms — keep those destinations accurate when bases change.
- Do not add third-party tracking scripts to shared libraries.
- Prefer server-side handling of personal data; Docweave facts may reflect case inputs — hosts remain controllers of that data.

### Session / CSRF

Expect hosts to apply CSRF tokens, secure cookies, and CSP. When adding demo POST endpoints, follow host patterns rather than weakening checks. Local demo auth (`examples/court-order/server/local-auth.ts`) is **not** a production model.

NCSC developer guidance: [NCSC developer collection](https://www.ncsc.gov.uk/collection/developers-collection).

## Dependencies and supply chain

### Current stacks (orient before adding)

| Package | Runtime posture |
|---------|-----------------|
| ui-component-lib | TypeScript model builders; peer `nunjucks`; **no React**. CSS + Nunjucks shipped as files |
| Docweave | ProseMirror modules pinned in `package.json`; optional peer `express`; `govuk-frontend` as **devDependency** for demos |

### Rules for changes

- **Prefer zero new dependencies.** Implement with platform HTML/CSS/JS or existing ProseMirror plugins when possible.
- **Pin or lock** via package-lock; do not casually widen ranges on security-sensitive parsers.
- **Peer vs bundle:** UI chrome should peer on `govuk-frontend` when consuming official components so hosts dedupe assets. Keep `peerDependencies` and `devDependencies` pins equal in `ui-component-lib`. For version bumps and HTML fixture parity, follow [govuk-frontend-upgrade/SKILL.md](../govuk-frontend-upgrade/SKILL.md).
- **Publish surface — distinguish two npm fields:**
  - `"files"` (and npm’s defaults) control **what enters the tarball**. Anything under an allowed directory is published, including private fixtures or demos if they live there.
  - `"exports"` controls **which entry points are importable**, not what is packed. Omitting an export does **not** keep a file out of the package.
  - Keep demos/fixtures outside the `"files"` allowlist (or under paths you intentionally publish). Do not rely on `"exports"` as a secrecy or size control.
- **Azure Artifacts** publish workflows exist for both packages — version bumps are release decisions.

### Forbidden without approval

- Frontend application frameworks.
- Replacing Nunjucks with a client templating SPA.
- Adding analytics SDKs, session recorders, or remote font CDNs.
- Vendoring minified third-party JS without source and licence review.

## Verification

- `npm test` / Gradle `check` after dependency changes.
- Review `package.json` diff for unexpected transitive majors.
- Confirm escaped output in Nunjucks contract tests when adding fields rendered into HTML.

## References

- [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice)
- [NCSC secure development](https://www.ncsc.gov.uk/collection/developers-collection)
- GOV.UK Frontend XSS note on Nunjucks HTML options

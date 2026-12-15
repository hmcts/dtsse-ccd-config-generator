---
name: frontend-legacy-and-ai
description: >-
  Incremental modernisation of legacy HMCTS frontend packages and responsible
  AI-assisted development. Use when refactoring chrome, aligning with GOV.UK
  Frontend, removing debt, or deciding what an AI agent may change unsupervised.
---

# Legacy maintenance, incremental modernisation, and responsible AI

## Legacy posture

`frontend/` packages are established and already consumed (PCS consumer checks, Azure Artifacts publishing). They are **not** greenfield.

### Before changing behaviour

1. Read neighbouring code, package README, and `frontend/AGENTS.md`.
2. Identify whether the pattern is **intentional** (e.g. GOV.UK header composer, ProseMirror editor) or **debt** (e.g. leftover shadow stylesheet export, desktop `min-width`).
3. Prefer the smallest diff that fixes the user need.
4. Extend tests that already encode the contract.

### Incremental modernisation playbook

| Opportunity | Safe incremental step | Avoid |
|-------------|----------------------|--------|
| Leftover header shadow CSS export | Keep empty shim only while hosts migrate; document `govuk-overrides.css` | Reintroducing Shadow DOM or forked header CSS |
| Custom CSS duplication | Delete rules once official assets load in hosts | Copying yet another partial GOV.UK subset |
| Heavy client JS ideas | Challenge need; keep Docweave as the sole complex island | Spreading editor assumptions into chrome |
| Outdated class names | Align to current Frontend release notes | Silent visual changes without PCS run |
| Accessibility debt | Fix in the component you touch; add axe/contract coverage | Drive-by ARIA across unrelated files |

### When to stop and ask a human

- Public macro/model API breaks for hosts.
- User-facing copy changes (footer, skip link, judicial wording).
- Introducing a no-JS path for Docweave (there is none today — JS authoring on court devices is by design).
- Introducing any frontend application framework or SPA routing.
- Broad responsive redesign of judicial desktop chrome.
- Dependency majors for `govuk-frontend` or ProseMirror. For any `govuk-frontend` bump (including minors), follow [govuk-frontend-upgrade/SKILL.md](../govuk-frontend-upgrade/SKILL.md) and keep 100% fixture HTML parity.
- Anything that needs a Service Standard / accessibility assessment judgement.

Document discrepancies in PRs using the table style in `frontend/AGENTS.md` (current state → preferred direction → approval needed).

## Responsible AI-assisted development

Follow the [AI Playbook for the UK Government](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government) principles: appropriate use, transparency about limitations, security, and human accountability.

### Agents may

- Apply Design System and progressive enhancement rules already written here.
- Fix clear accessibility bugs with tests.
- Remove dead CSS/JS when proven unused.
- Add contract tests and GOV.UK fixture comparisons.
- Propose (but not silently merge) modernisation ADRs-style notes in PR text.

### Agents must not

- Rewrite Docweave onto React/Vue/Angular/Svelte.
- Replace published Nunjucks library contracts (macros, model builders, demo templates) with client-only templating or a frontend framework. Staff/judicial **host pages** may still rely on JavaScript — that is not the same as rewriting these packages.
- Invent custom HTML/CSS that recreates GOV.UK Design System components. Call official `govuk-frontend` Nunjucks macros instead; only wrap them when the package needs thin product defaults. Custom lookalike markup makes upgrades harder, can introduce accessibility defects, and duplicates maintained upstream behaviour.
- Use `!important` or inline styles (`style` attributes, `style` in macro `attributes`, `element.style` from JavaScript) to make a change look right. These are banned under any circumstances; resolve clashes with standard CSS specificity.
- Treat anything other than the `govuk-frontend` HTML / Nunjucks macros as the source of truth for UI markup. Existing code that departs from them is debt to remove, not a pattern to copy.
- Invent product policy (which roles see which nav).
- Claim WCAG conformance without stating what was actually tested.
- Bypass CI or weaken axe/contract assertions to make a change pass.
- Commit secrets, production case data, or real personal data into fixtures.

### Human review required

Treat AI output as untrusted until a person verifies:

- Keyboard and AT behaviour for interaction changes.
- Consumer visual regression for chrome.
- Legal/content accuracy for user-facing strings.
- Security impact of URL or HTML-rendering changes.

## Definition of done for modernisation PRs

- Behaviour preserved or intentionally changed with host communication.
- Tests updated; Gradle checks green for touched packages.
- Gap table updated if a discrepancy remains.
- No new framework; dependencies justified.
- Manual test notes included for UI-affecting work.

## References

- [AI Playbook for the UK Government](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government)
- [Service Standard](https://www.gov.uk/service-manual/service-standard)
- [GOV.UK Frontend roadmap](https://github.com/orgs/alphagov/projects/53) (directional only)
- `frontend/AGENTS.md` — known gaps

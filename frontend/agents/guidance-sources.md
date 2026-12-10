# Guidance sources and classification

Use this register when deciding whether a practice is mandatory, recommended, or experimental. Prefer the newest published government page when versions conflict.

## Mandatory or legislative

| Source | Why it binds this frontend |
|--------|----------------------------|
| [Public sector accessibility requirements](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps) | Legal accessibility obligation for public sector bodies; WCAG 2.2 AA is the current monitored bar |
| [Equality Act 2010](https://www.gov.uk/guidance/equality-act-2010-guidance) | Non-discrimination duties that accessible services help meet |
| [Service Standard](https://www.gov.uk/service-manual/service-standard) | Assessed standard for government services (including points on accessibility, openness, and technology choice) |
| [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice) | Mandatory for central government technology decisions (use open standards, make things secure, etc.) |

## Strongly recommended government practice

| Source | Use for |
|--------|---------|
| [GOV.UK Design System](https://design-system.service.gov.uk/) | Components, patterns, styles, accessibility guidance |
| [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/) | Installation, Nunjucks macros, JS init, releases |
| [GOV.UK Frontend releases](https://github.com/alphagov/govuk-frontend/releases) | Upgrade planning and breaking changes |
| [Test if your HTML matches GOV.UK Frontend](https://frontend.design-system.service.gov.uk/testing-your-html/) | Fixture-based parity checks when wrapping or re-implementing components; see also [govuk-frontend-upgrade/SKILL.md](govuk-frontend-upgrade/SKILL.md) for the repo upgrade process |
| [Building a robust frontend using progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement) | HTML-first, no SPA default, JS as enhancement |
| [Making your frontend accessible](https://www.gov.uk/service-manual/technology/accessibility-for-developers-an-introduction) | Developer-facing a11y practice |
| [Service Manual](https://www.gov.uk/service-manual) | Broader delivery practice |
| [Service assessments](https://www.gov.uk/service-manual/service-assessments) | How assessors apply the Service Standard |
| [AI Playbook for the UK Government](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government) | Responsible AI-assisted development |

## Community / roadmap (not mandatory)

| Source | Treat as |
|--------|----------|
| [GOV.UK Frontend Roadmap](https://github.com/orgs/alphagov/projects/53) | Proposed direction — do not implement speculative APIs early |
| [GOV.UK Design System discussions](https://github.com/alphagov/govuk-design-system/discussions) | Emerging patterns; need human review before adopting |
| Design System cycle / project boards | Planning signals only |

## HMCTS audience and platform guidance

| Source | Use for |
|--------|---------|
| [HMCTS frontend applications standard](https://hmcts.github.io/standards/practices/frontend.html) | Citizen SSR vs professional host stacks; browser support; Design System baseline |
| [HMCTS technology stack](https://hmcts.github.io/standards/technology-stack/) | Platform defaults for citizen vs professional frontends |
| [MyHMCTS guidance for professionals](https://www.gov.uk/guidance/submit-or-respond-to-an-application-with-myhmcts) | External legal professionals’ browser/IT constraints |
| [HMCTS Citizens User Experience Research](https://assets.publishing.service.gov.uk/media/5b28b78b40f0b634abe91325/HMCTS_Citizens_User_Experience_Research_June_2018.pdf) | Citizen journey and inclusion evidence |
| [Evaluation of remote hearings](https://assets.publishing.service.gov.uk/media/61b71ebd8fa8f5037b09c7b1/Evaluation_of_remote_hearings_v23.pdf) | Device/connectivity differences between public and professional users |

Audience model for this repo: [users/SKILL.md](users/SKILL.md).

## Supporting technical authorities

| Source | Use for |
|--------|---------|
| [WCAG 2.2](https://www.w3.org/TR/WCAG22/) | Success criteria |
| [WAI](https://www.w3.org/WAI/) | Accessibility fundamentals |
| [WHATWG HTML](https://html.spec.whatwg.org/) | Semantic HTML semantics |
| [MDN](https://developer.mozilla.org/) | Browser APIs, ARIA patterns |
| [web.dev](https://web.dev/) | Performance and Core Web Vitals practice |
| [NCSC guidance](https://www.ncsc.gov.uk/collection/developers-collection) | Secure development |

## Repository evidence (implementation truth)

| Location | What it proves |
|----------|----------------|
| `frontend/ui-component-lib/**` | Shared SSR chrome package |
| `frontend/docweave/**` | Editor package + GOV.UK demo |
| `frontend/docweave/architecture.md` | Editor a11y and reconciliation design |
| `test-projects/pcs-frontend` (submodule) | Real consumer integration for ui-component-lib |
| `.github/workflows/*ui-component*`, `*docweave*` | CI gates |

When government guidance and this repository diverge, follow [frontend/AGENTS.md](../AGENTS.md#known-gaps-and-human-decisions): document the gap, avoid widening it, and seek approval before large corrections.

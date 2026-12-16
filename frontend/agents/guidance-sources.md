# Guidance sources and classification

Use this register to decide whether a practice is a requirement, a strong recommendation or a signal. `frontend/AGENTS.md` sets the precedence order. When two government pages disagree, follow the newer one and say so in the PR. Last reviewed December 2026 (GOV.UK Frontend 6.6.0).

## Law: requirement

| Source | Why it binds this code |
|--------|------------------------|
| [Accessibility requirements for public sector websites and apps](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps) | The 2018 accessibility regulations. WCAG 2.2 AA is the monitored bar. Intranets and extranets are in scope. Hosts need an accessibility statement |
| [Equality Act 2010](https://www.gov.uk/guidance/equality-act-2010-guidance) | Reasonable adjustments, and the Public Sector Equality Duty |
| UK GDPR / Data Protection Act 2018 | Privacy by design and data minimisation (TCoP point 7) |

## Assessed government standards: requirement for hosts

| Source | Use for |
|--------|---------|
| [Service Standard](https://www.gov.uk/service-manual/service-standard) | 14 points assessed at alpha, beta and live. Points 5, 9, 11, 12, 13 and 14 bite hardest on frontend code. Mapping: [government-standards/SKILL.md](government-standards/SKILL.md) |
| [Service assessments](https://www.gov.uk/service-manual/service-assessments) | Who is assessed (all transactional central government services, internal ones included) and what panels ask, including about AI use since 2026 |
| [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice) | Technology decisions: open source, open standards, security, privacy, reuse, sustainability. Central spend controls ended on 1 April 2026. Departmental assurance now decides which points must be evidenced |

## Strongly recommended government practice

| Source | Use for |
|--------|---------|
| [Service Manual](https://www.gov.uk/service-manual) | Delivery practice. Its *must* statements carry assessment weight: progressive enhancement, WCAG 2.2 AA, assistive technology support, monitoring by public beta |
| [Progressive enhancement](https://www.gov.uk/service-manual/technology/using-progressive-enhancement) | "All government services must follow progressive enhancement". No SPAs. Frameworks only for isolated parts that HTML and CSS can't do |
| [Browsers and devices](https://www.gov.uk/service-manual/technology/designing-for-different-browsers-and-devices) | The browser list, revised each year (current list from February 2026) |
| [Testing with assistive technologies](https://www.gov.uk/service-manual/technology/testing-with-assistive-technologies) | Minimum screen reader, magnifier and voice combinations before public beta |
| [Making your frontend accessible](https://www.gov.uk/service-manual/technology/accessibility-for-developers-an-introduction) | Developer accessibility practice |
| [GOV.UK Design System](https://design-system.service.gov.uk/) | Components, patterns, styles, the accessibility strategy, [extending and modifying components](https://design-system.service.gov.uk/get-started/extending-and-modifying-components/), component lifecycle (Trial and Stable) |
| [GOV.UK Frontend](https://frontend.design-system.service.gov.uk/) | Nunjucks setup, the HTML sanitising requirement, JS initialisation, browser grades, CSP hash and nonce, Sass modules |
| [Test if your HTML matches GOV.UK Frontend](https://frontend.design-system.service.gov.uk/testing-your-html/) | Fixture parity. This repo is stricter (byte-for-byte): see [govuk-frontend-upgrade/SKILL.md](govuk-frontend-upgrade/SKILL.md) |
| [GOV.UK Frontend releases](https://github.com/alphagov/govuk-frontend/releases) | Upgrade notes, deprecations, new and trial components |
| [AI Playbook for the UK Government](https://www.gov.uk/government/publications/ai-playbook-for-the-uk-government/artificial-intelligence-playbook-for-the-uk-government-html) | Ten principles. Review LLM code as untrusted, check dependencies, protect data, keep human control |
| [GOV.UK style guide](https://www.gov.uk/guidance/style-guide), [writing for user interfaces](https://www.gov.uk/service-manual/design/writing-for-user-interfaces) | Content |

## Signals, not rules

| Source | Treat as |
|--------|----------|
| [Design System roadmap](https://design-system.service.gov.uk/community/roadmap/) | Direction, and "might change". Don't implement ahead of a release |
| [GOV.UK Design System project boards](https://github.com/orgs/alphagov/projects/43) and [cycle board](https://github.com/orgs/alphagov/projects/53) | Planning signals. Reading them needs a signed-in account (`gh auth refresh -s read:project`) |
| [govuk-frontend milestones](https://github.com/alphagov/govuk-frontend/milestones) (v6.7.0, v7.0) | Upcoming removals to prepare for |
| [Design System discussions](https://github.com/alphagov/govuk-design-system/discussions) | Emerging patterns. They may not have been tested with users |
| Trial-status components | Released, but can change. Adopt with design approval |

## HMCTS audience and platform guidance

| Source | Use for |
|--------|---------|
| [HMCTS frontend applications standard](https://hmcts.github.io/standards/practices/frontend.html) | Citizen SSR vs professional host stacks, browser support, Design System baseline |
| [HMCTS technology stack](https://hmcts.github.io/standards/technology-stack/) | Platform defaults for citizen and professional frontends |
| [MyHMCTS guidance for professionals](https://www.gov.uk/guidance/submit-or-respond-to-an-application-with-myhmcts) | External legal professionals' browser and IT constraints |
| [HMCTS Citizens User Experience Research](https://assets.publishing.service.gov.uk/media/5b28b78b40f0b634abe91325/HMCTS_Citizens_User_Experience_Research_June_2018.pdf) | Citizen journey and inclusion evidence |
| [Evaluation of remote hearings](https://assets.publishing.service.gov.uk/media/61b71ebd8fa8f5037b09c7b1/Evaluation_of_remote_hearings_v23.pdf) | Device and connectivity differences between public and professional users |

Audience model for this repo: [users/SKILL.md](users/SKILL.md).

## Supporting technical authorities

| Source | Use for |
|--------|---------|
| [WCAG 2.2](https://www.w3.org/TR/WCAG22/) | Success criteria (use the 2.2 document: some GOV.UK pages still link to 2.1) |
| [WAI](https://www.w3.org/WAI/), [ARIA Authoring Practices](https://www.w3.org/WAI/ARIA/apg/) | Accessibility fundamentals and widget patterns |
| [WHATWG HTML](https://html.spec.whatwg.org/), [MDN](https://developer.mozilla.org/) | Semantics, browser APIs |
| [web.dev](https://web.dev/) | Performance practice |
| [NCSC developer guidance](https://www.ncsc.gov.uk/collection/developers-collection), [Secure by Design](https://www.security.gov.uk/policy-and-guidance/secure-by-design/) | Secure development |

## Repository evidence (implementation truth)

| Location | What it proves |
|----------|----------------|
| `frontend/ui-component-lib/**` | Shared SSR chrome package |
| `frontend/docweave/**` | Editor package and GOV.UK demo |
| `frontend/docweave/architecture.md` | Editor accessibility and reconciliation design |
| `test-projects/pcs-frontend` (submodule) | Real consumer integration for ui-component-lib |
| `.github/workflows/*ui-component*`, `*docweave*` | CI gates |

When government guidance and this repository diverge, follow [Known gaps](../AGENTS.md#known-gaps-and-human-decisions): record the gap, don't widen it, and get approval before a large correction.

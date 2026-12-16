---
name: frontend-government-standards
description: >-
  What the Service Standard, service assessments, the Technology Code of
  Practice and the public sector accessibility regulations require, mapped to
  frontend library code in this repo. Use when deciding whether something is
  mandatory, when a change affects what host services must evidence at an
  assessment, or when weighing technology, openness, privacy or accessibility
  statement questions.
---

# Government standards, mapped to this code

This repository publishes libraries, not a service, so nobody assesses it directly. The HMCTS services that consume it are assessed, and they inherit what it ships. Judge a change by whether it makes it easier or harder for a host team to meet these standards and show evidence for them.

## Accessibility law (requirement)

- **Legal basis.** The Public Sector Bodies (Websites and Mobile Applications) (No. 2) Accessibility Regulations 2018, and the Equality Act 2010 duty to make reasonable adjustments (the Disability Discrimination Act 1995 in Northern Ireland). The regulations ask for content that is perceivable, operable, understandable and robust. Meeting **WCAG 2.2 AA** is how you show that, and the Service Manual says services *must* meet it as a minimum.
- **Internal tools are in scope.** Public sector intranets and extranets are covered and need an accessibility statement. Disabled court staff and judges use the internal surfaces. Only mobile *apps* for defined groups, such as employees, are excluded. "Internal" relaxes device assumptions, never accessibility.
- **Accessibility statement.** Each host publishes one: compliance status, the non-accessible parts and why, alternatives, how to report a problem, and the enforcement route. Known accessibility defects in shared chrome become lines in every host's statement. Tell hosts about them in the PR and the package README.
- **Disproportionate burden** is a per-item legal assessment, not an exemption. "Lack of time or knowledge" doesn't count. A cheap fix such as colour contrast almost never qualifies. Never defer an accessibility fix in this repo on cost grounds without a human decision.
- **Enforcement.** GDS monitors a sample of sites every year with automated tests (axe) and manual audits. Bodies get 12 weeks to fix what it finds. The EHRC (or ECNI in Northern Ireland) enforces.
- **Third-party content** you didn't pay for or build is outside the regulations, but its problems still go in the statement. Anything in this repo is first-party for every host.

## Service Standard: the points that touch frontend code

All 14 points matter to a service team. These are the ones a change here can help or hurt.

| Point | What assessors look for | What it means here |
|-------|-------------------------|--------------------|
| 1, 2 Understand users; solve a whole problem | Research-led decisions, not solutions chosen up front (including AI) | Name the user need in the PR. Don't add features without one |
| 4 Simple to use | Consistent with GOV.UK design and style, tested with real users, works on the devices people use | Use Design System patterns. Departures need research evidence |
| 5 Everyone can use it | WCAG 2.2 AA, works with common assistive technology, research with disabled people, assisted digital | Requirement 1 in `frontend/AGENTS.md`. Test with assistive technology, not only axe |
| 8 Iterate frequently | Technical flexibility to keep improving | Keep the libraries easy to upgrade: pinned versions, fixture parity, no forks |
| 9 Secure and private | Secure by Design, due diligence on third-party software, regular security testing, cookie consent | Escaping, sanitised `html` params, dependency review, no tracking, CSP-compatible output |
| 11 Right tools | Understand the tools (including AI), avoid lock-in, manage legacy, consider the effect on inclusion | No frameworks. Justify every dependency. Treat ExUI as legacy and the demo shell as the way out |
| 12 Open source | New code open from the start, minus secrets | This repo is public: never commit secrets, real case data or personal data, even in fixtures |
| 13 Common components and patterns | Use the Design System. Share new components and patterns publicly | The contract. Share HMCTS patterns back (HMCTS or MoJ, or a Design System discussion) rather than keeping private variants |
| 14 Reliable | Deploy without downtime, monitoring, QA overseen by the team (automated tests are not enough) | Chrome must not break a host page when JS fails or a model is incomplete. Manual checks are part of done |

**Phase expectations.** By *public beta* a service must meet WCAG 2.2 AA, publish an accessibility statement and a cookies page, have monitoring, and test accessibility with each new feature. Code here should be beta-ready even when a host is in alpha.

## Service assessments

- Every transactional central government service must be assessed, internal staff-only ones included, at alpha, beta and live. Panels include a technical lead and a designer. Since 2026 they include an AI specialist if the service uses AI, and they ask teams how AI tools were used to design or build it.
- Panels want to see unhappy paths: errors, failure, no JS, assistive technology. Results are green, amber or red. Accessibility and security are the things "you cannot iterate away": they must be right by the time real users arrive.
- **Evidence a host team needs from us:** which WCAG criteria the components were tested against and how; known issues; the browsers and assistive technology tested; dependency and licence posture; how AI was used. Put these in PR descriptions and package READMEs so host teams can cite them.

## Technology Code of Practice (TCoP)

Every technology project *should* use it. Departmental assurance teams decide which points must be evidenced. Since 1 April 2026 there are no central spend controls, so older TCoP sub-pages that mention them are out of date.

| TCoP point | Implication for this code |
|------------|---------------------------|
| 1 Define user needs | Include support, operations and integrating teams: hosts are users of these libraries |
| 2 Accessible and inclusive | WCAG 2.2 AA minimum. Consider GOV.UK Frontend (we must use it) |
| 3 Open source | Publish code. Count exit costs of dependencies |
| 4 Open standards | HTML, CSS and JS standards. No proprietary formats. Avoid lock-in |
| 6 Secure | Security from the start: NCSC principles, Secure by Design, patching |
| 7 Privacy integral | UK GDPR privacy by design. Shared libraries collect no personal data |
| 8 Share and reuse | Check existing components and common platforms before building |
| 9 Integrate and adapt | Automated component and integration tests. Plan for a dependency being discontinued |
| 12 Sustainable | Prefer HTML to PDF, collect less, use less multimedia: fewer bytes, less energy |

## When unsure whether something is mandatory

1. Is it in law (accessibility, equality, data protection)? Then it is a requirement.
2. Does the Service Manual say *must*, or will an assessor check it? Then treat it as a requirement for the hosts, and make the library support it.
3. Does the Design System or Service Manual say *should*? Then it is a strong recommendation: depart only with evidence.
4. Is it on a roadmap, project board or discussion? Then it is a signal, not a rule.

## References

- [Service Standard](https://www.gov.uk/service-manual/service-standard) and its 14 point pages
- [Service assessments](https://www.gov.uk/service-manual/service-assessments)
- [Technology Code of Practice](https://www.gov.uk/guidance/the-technology-code-of-practice)
- [Accessibility requirements for public sector websites and apps](https://www.gov.uk/guidance/accessibility-requirements-for-public-sector-websites-and-apps)
- [Make your website or app accessible and publish a statement](https://www.gov.uk/guidance/make-your-website-or-app-accessible-and-publish-an-accessibility-statement)
- [Accessibility monitoring](https://www.gov.uk/guidance/public-sector-website-and-mobile-application-accessibility-monitoring)

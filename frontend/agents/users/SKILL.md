---
name: frontend-users
description: >-
  HMCTS user groups for frontend work in this repository: court staff
  (internal), solicitors and other legal professionals (external), and
  citizens (external). Use when deciding device support, performance budget,
  progressive enhancement strictness, content, or testing scope.
---

# HMCTS user groups in this project

Do not treat “HMCTS users” as one audience. Frontend decisions must name which group is in scope. Accessibility legislation still applies to all groups; what changes is device control, connection reliability, digital confidence, and how strict the progressive-enhancement and performance bar must be.

## The three groups

| Group | Relationship | Typical people | Devices and networks | Digital expertise |
|-------|--------------|----------------|----------------------|-------------------|
| **Court staff** | Internal | Judges, tribunal judiciary, caseworkers, court and tribunal staff | Prescribed / managed estate devices and networks inside the court system | Professional users of HMCTS tools; often desktop-first workflows |
| **Solicitors and other legal professionals** | External professional | Solicitors, legal representatives, organisation case managers (for example MyHMCTS) | Their own devices and organisation IT (firewalls, VPNs, locked browsers) | Expert / power users; frequent casework; still not controlled by HMCTS IT |
| **Citizens** | External public | Litigants in person, applicants, respondents, and other members of the public | Any phone, tablet, or computer; any connection speed; assistive technology; shared or borrowed devices | Widest range of literacy, confidence, and access needs |

### Court staff (internal)

- Work on **prescribed devices and networks** provided or constrained by the court estate.
- Products often assume **desktop** layouts (Docweave explicitly: judicial desktop; mobile not required — `frontend/docweave/AGENTS.md`).
- Still need WCAG 2.2 AA, keyboard and AT support — “managed desktop” is not “mouse only”.
- Header themes for caseworker and judicial roles in `ui-component-lib` primarily serve this group (and related internal professional roles).

### Solicitors and legal professionals (external)

- **Expert users** on **their own** hardware and corporate networks.
- HMCTS guidance for MyHMCTS recommends up-to-date **Chrome or Edge**, and calls out firewall/security settings and organisation IT support ([Submit or respond with MyHMCTS](https://www.gov.uk/guidance/submit-or-respond-to-an-application-with-myhmcts)).
- Expect power-user density (many cases, repeated journeys) but **do not** assume HMCTS-managed browsers or identical screen sizes.
- `ui-component-lib` MyHMCTS / PUI themes and the PCS legal-representative consumer check exercise this audience.
- Corporate proxies and locked-down browsers are a resilience concern — progressive enhancement and minimal JS still matter.

### Citizens (external public)

- Use **any and all devices**, connection qualities, and accessibility needs.
- HMCTS citizen research stresses clear journeys, timely information, and avoiding jargon that excludes people without professional support ([HMCTS Citizens User Experience Research](https://assets.publishing.service.gov.uk/media/5b28b78b40f0b634abe91325/HMCTS_Citizens_User_Experience_Research_June_2018.pdf)).
- Remote-hearing evaluations show public users often join on **mobile phones** and face connectivity and equipment limits more often than professionals ([Evaluation of remote hearings](https://assets.publishing.service.gov.uk/media/61b71ebd8fa8f5037b09c7b1/Evaluation_of_remote_hearings_v23.pdf)).
- For any surface that citizens use (or that shared packages might leak constraints into), apply the **strictest** bar: responsive layout, performance on slow networks, no-JS core journeys, and full inclusive design.
- Do **not** copy court-staff desktop assumptions (for example footer `min-width: 1020px`) into citizen journeys.

## How this maps to packages here

| Package / surface | Primary audiences today | Implication |
|-------------------|-------------------------|-------------|
| Docweave editor | Court staff (judicial desktop authoring) | Desktop-first is an approved product constraint; keep AT/keyboard quality high; mobile not required |
| Docweave `renderHtml` / review output | May be read by court staff, professionals, or embedded in wider services | Prefer semantic, resilient HTML; do not assume an editor is present |
| `ui-component-lib` header/footer | Court staff and solicitors/legal professionals via XUI / MyHMCTS-style hosts | Professional chrome; still evergreen-browser safe; avoid baking citizen-hostile constraints into shared CSS |
| Host citizen frontends (outside this repo) | Citizens | Hosts should follow HMCTS citizen SSR practice; shared libs must not force desktop-only or JS-only behaviour onto those hosts |

## HMCTS platform context (do not confuse with this repo)

[HMCTS frontend standards](https://hmcts.github.io/standards/practices/frontend.html) distinguish:

- **Citizen** applications — Node.js SSR (for example Express)
- **Professional** applications — often SPA hosts such as Angular

Both should use the GOV.UK Design System / GOV.UK Frontend (or HMCTS Frontend derivative).

**This repository’s packages remain SSR Nunjucks libraries without frontend application frameworks**, even when consumed by professional SPA hosts. Host architecture does not override `frontend/AGENTS.md` non-negotiables for code inside `frontend/`.

## Decision checklist

Before implementing UI behaviour, answer:

1. Which group(s) are in scope?
2. Is the device environment managed (court staff) or uncontrolled (solicitors / citizens)?
3. Is mobile and slow-network support required? (Default **yes** for citizens; product-constrained for Docweave judicial editing.)
4. Are we about to spread an internal desktop constraint into a shared artefact used by solicitors or citizens?
5. Have we preserved WCAG 2.2 AA for the named audience?

## References

- [HMCTS frontend applications standard](https://hmcts.github.io/standards/practices/frontend.html)
- [Register for MyHMCTS](https://www.gov.uk/guidance/register-for-myhmcts-online-case-management-for-professionals)
- [Submit or respond with MyHMCTS](https://www.gov.uk/guidance/submit-or-respond-to-an-application-with-myhmcts)
- [HMCTS Citizens User Experience Research (2018)](https://assets.publishing.service.gov.uk/media/5b28b78b40f0b634abe91325/HMCTS_Citizens_User_Experience_Research_June_2018.pdf)
- [Evaluation of remote hearings during COVID-19](https://assets.publishing.service.gov.uk/media/61b71ebd8fa8f5037b09c7b1/Evaluation_of_remote_hearings_v23.pdf)
- `frontend/docweave/AGENTS.md`

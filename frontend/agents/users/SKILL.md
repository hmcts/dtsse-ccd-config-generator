---
name: frontend-users
description: >-
  HMCTS audience model for frontend work: primary split is internal vs
  external (whether HMCTS can predict and control the hardware), then court
  staff, solicitors/legal professionals, and citizens. Use when deciding
  device support, performance, progressive enhancement, content, or testing.
---

# HMCTS user groups in this project

Do not treat “HMCTS users” as one audience. Frontend decisions must name who is in scope.

Accessibility legislation still applies to everyone. What changes is **whether HMCTS can predict and control the hardware**, and therefore how strict device, network, and progressive-enhancement assumptions may be.

## Primary boundary: internal vs external

The useful dividing line is **internal vs external**, not “expert” vs “non-expert”.

| | **Internal** | **External** |
|--|--------------|--------------|
| **Question** | Can HMCTS predict and control the hardware and network? | Hardware and network are outside HMCTS control |
| **Who** | Court staff: judges, caseworkers, court and tribunal staff | Solicitors and other legal professionals; citizens / members of the public |
| **Devices** | Prescribed / managed estate devices and networks | Own devices, organisation IT, phones, shared machines, any connection |
| **Frontend implication** | Desktop-first constraints can be a deliberate product choice (for example Docweave); JS may be required | Do not assume managed desktops. For PE/no-JS, use the **surface**: professional UI may require JS; public-facing / citizen journeys need HTML-first PE |

### Do not use “expert” as the boundary

- Solicitors are **professional** users, but that does **not** make “expert” a reliable classification for engineering decisions.
- Avoid basing device support, PE, or performance rules on whether someone is an “expert”.
- Product or historical labels such as “expert UI” describe a **surface**, not a user type. **External** users (including solicitors) may use professional / “expert” UIs **and** public-facing UIs. Do not infer audience or hardware control from the UI product name alone.

## Audiences within that split

| Audience | Internal / external | Typical people | Hardware control |
|----------|---------------------|----------------|------------------|
| **Court staff** | Internal | Judges, tribunal judiciary, caseworkers, court and tribunal staff | HMCTS/court estate can prescribe devices and networks |
| **Solicitors and other legal professionals** | External | Solicitors, legal representatives, organisation case managers (for example MyHMCTS) | Their own or firm devices and IT — professional role, **not** internal estate |
| **Citizens** | External | Litigants in person, applicants, respondents, other members of the public | Any device, connection, and accessibility need |

### Court staff (internal)

- Work on **prescribed devices and networks** inside the court system — hardware is comparatively predictable.
- Products may assume **desktop** layouts where the product owner has decided that (Docweave: judicial desktop; mobile not required — `frontend/docweave/AGENTS.md`).
- Still meet WCAG 2.2 AA with keyboard and AT support — “managed desktop” is not “mouse only”.
- Header themes for caseworker and judicial roles in `ui-component-lib` primarily serve this group.

### Solicitors and legal professionals (external)

- **External**, even though they are legal professionals doing frequent casework.
- Use **their own** hardware and organisation IT (firewalls, VPNs, locked browsers). HMCTS does **not** control that estate.
- May use **professional UIs and public-facing UIs** depending on the journey — design for the surface in front of them, not a single “expert user” stereotype.
- **Which PE / no-JS rule applies?** Decide by **surface**, not by “solicitor”:
  - **Professional UI** (ExUI / MyHMCTS-style casework hosts): **no no-JS expectation** — ExUI already requires JavaScript. Still meet WCAG 2.2 AA; keep JS and dependencies lean for firm IT constraints.
  - **Public-facing / citizen journeys** that solicitors also use: apply the **citizen** SSR and no-JS bar.
- MyHMCTS guidance recommends up-to-date **Chrome or Edge** and calls out firewall/security settings ([Submit or respond with MyHMCTS](https://www.gov.uk/guidance/submit-or-respond-to-an-application-with-myhmcts)).
- `ui-component-lib` MyHMCTS / PUI themes and the PCS legal-representative consumer check exercise professional external hosts.
- Corporate proxies and locked-down browsers remain a resilience concern on professional UIs — prefer minimal JS and resilient chrome, without inventing a no-JS core-journey mandate for ExUI.

### Citizens (external)

- Also **external**, with the least predictable devices and networks.
- HMCTS citizen research stresses clear journeys, timely information, and avoiding jargon ([HMCTS Citizens User Experience Research](https://assets.publishing.service.gov.uk/media/5b28b78b40f0b634abe91325/HMCTS_Citizens_User_Experience_Research_June_2018.pdf)).
- Remote-hearing evaluations show public users often join on **mobile phones** and face connectivity limits more often than court staff or legal professionals ([Evaluation of remote hearings](https://assets.publishing.service.gov.uk/media/61b71ebd8fa8f5037b09c7b1/Evaluation_of_remote_hearings_v23.pdf)).
- For citizen surfaces (or shared code that might constrain them), apply the **strictest** bar: responsive layout, performance on slow networks, no-JS core journeys, inclusive design.
- Do **not** copy internal desktop assumptions (for example footer `min-width: 1020px`) into citizen journeys.

## How this maps to packages here

| Package / surface | Primary audiences today | Implication |
|-------------------|-------------------------|-------------|
| Docweave editor | Court staff (internal, judicial desktop) | Desktop-first is an approved **internal** product constraint; keep AT/keyboard quality high; mobile not required |
| Docweave `renderHtml` / review output | May be consumed beyond the editor’s internal audience | Prefer semantic, resilient HTML; do not assume an editor or managed desktop |
| `ui-component-lib` header/footer | Internal court staff and external solicitors via XUI / MyHMCTS-style hosts | Shared professional chrome; evergreen-browser safe; avoid baking internal-only constraints into CSS used on external journeys |
| Host citizen frontends (outside this repo) | Citizens (external) | Hosts follow HMCTS citizen SSR practice; shared libs must not force desktop-only or JS-only behaviour onto those hosts |

## HMCTS platform context (do not confuse with this repo)

[HMCTS frontend standards](https://hmcts.github.io/standards/practices/frontend.html) distinguish:

- **Citizen** applications — Node.js SSR (for example Express)
- **Professional** applications — often SPA hosts such as Angular

Both should use the GOV.UK Design System / GOV.UK Frontend (or HMCTS Frontend derivative).

Those labels describe **application types**, not the internal/external hardware boundary. **This repository’s packages remain Nunjucks libraries without frontend application frameworks**, even when a professional SPA host consumes them. Preserve those package contracts; do not read them as a no-JS mandate for staff/judicial hosts or solicitor professional UIs. Host architecture does not override `frontend/AGENTS.md` non-negotiables for code inside `frontend/`.

## Decision checklist

Before implementing UI behaviour, answer:

1. Is the audience **internal** or **external** (can HMCTS predict and control the hardware)?
2. Within that, which audience(s): court staff, solicitors/legal professionals, citizens?
3. Which **UI surface** is this (professional host, public-facing / citizen service, Docweave editor)? Do not derive audience from a product nickname such as “expert UI”.
4. **PE / no-JS rule for this surface?** Citizen and public-facing: HTML-first, no-JS core journey. Staff/judicial and solicitor **professional UI** (ExUI): JS allowed — no no-JS mandate. Do not default solicitors to the citizen PE bar when they are in ExUI.
5. Is mobile and slow-network support required? (Default **yes** for citizens / public-facing; professional UIs: evergreen desktop browsers and firm IT; Docweave: desktop only, no mobile, but 400% zoom.)
6. Are we about to spread an **internal** or **professional-UI** constraint into a **citizen** journey (or the reverse)?
7. Have we preserved WCAG 2.2 AA for the named audience and surface?

## References

- [HMCTS frontend applications standard](https://hmcts.github.io/standards/practices/frontend.html)
- [Register for MyHMCTS](https://www.gov.uk/guidance/register-for-myhmcts-online-case-management-for-professionals)
- [Submit or respond with MyHMCTS](https://www.gov.uk/guidance/submit-or-respond-to-an-application-with-myhmcts)
- [HMCTS Citizens User Experience Research (2018)](https://assets.publishing.service.gov.uk/media/5b28b78b40f0b634abe91325/HMCTS_Citizens_User_Experience_Research_June_2018.pdf)
- [Evaluation of remote hearings during COVID-19](https://assets.publishing.service.gov.uk/media/61b71ebd8fa8f5037b09c7b1/Evaluation_of_remote_hearings_v23.pdf)
- `frontend/docweave/AGENTS.md`

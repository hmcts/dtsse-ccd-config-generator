---
name: frontend-patterns-and-content
description: >-
  GOV.UK Design System patterns and content rules an engineer must get right:
  question pages, validation and error messages, error summary, check answers,
  confirmation, service error pages, cookies, links, buttons, tables, tabs,
  pagination, notification banners and page titles. Use when building or
  reviewing a page shell, form, journey or any user-facing text in
  ui-component-lib, Docweave demos or a host.
---

# Design System patterns and content

Components tell you how to render a thing. Patterns tell you how to use them in a journey, and most of what an assessment panel or user notices is in the patterns. Render every component with its official macro (the contract in `frontend/AGENTS.md`). This skill covers how to put them together.

Labels: **must** is in the GDS guidance as a requirement; **should** is a strong recommendation; **if** is contextual. Professional surfaces (court staff, solicitors) may depart from citizen-oriented patterns such as one thing per page, **if** research supports it. Record the evidence in the PR.

## Pages and titles

- One `h1` per page. Make `<title>` "Page heading – Service name – GOV.UK" (drop "GOV.UK" off GOV.UK domains). Each page's title is unique. Prefix it with "Error: " when the page shows validation errors. Add the page number on paginated pages.
- **Question pages** must have a back link, a heading and a button. Ask one thing per page to start with, and make the label or legend the heading. Label the button "Continue" (not "Next"), left-aligned. Never mark mandatory fields with asterisks: mark optional ones "(optional)". Don't repeat a heading across pages (use a caption for the section). Keep links out of hint text. Don't ask for the same information twice. Don't break the browser back button.
- **Check answers** comes before submission. Use a summary list, with a "Change" link per row carrying visually hidden text ("Change name"). Return the user to check answers after a change. Show skipped optional questions as "Not provided". Make it clear nothing is sent until they confirm.
- **Confirmation** must include the reference number (if there is one), what happens next and when, contact details, a feedback link and a way to keep a record. No links or buttons inside the green panel.

## Validation and errors

- **Must** validate on the server. Add `novalidate` to forms and no `required` attributes, so GOV.UK errors replace browser bubbles.
- Validate when the user submits, not when they leave a field. Accept unambiguous formats, and ignore stray spaces and hyphens. Never clear what the user typed.
- **Error summary** (must, whenever there is an error, even one): at the top of `main`, before the `h1`. The heading is "There is a problem". Each entry links to its field (date input: the first field in error; radios and checkboxes: the first option). Focus moves to it (the component JS does this). Its text matches the inline message exactly.
- **Error message**: next to each failing field. Be specific and use the label's words: "Enter your date of birth", "Date of birth must include a year". Avoid "please", "sorry", "valid", "invalid", "oops", and generic messages such as "This field is required".
- Don't use error messages for ineligibility, missing permission or a service fault. Use a page for those.
- Don't show a notification banner for validation errors, or on the same page as an error summary.

## Service error pages

| Page | Title and `h1` | Must / should |
|------|----------------|---------------|
| Page not found (404) | "Page not found" | Explain how to check the address. No "404", "oops" or blame |
| Problem with the service (500) | "Sorry, there is a problem with the service" | "Try again later." Use one page for all unexpected errors. Keep the user's answers. No jargon or "technical difficulties" |
| Service unavailable (503 / shutter) | "Sorry, the service is unavailable" | Say when it will be back (day, date, time) and what happened to answers. Avoid "maintenance". Keep one ready to switch on |

No breadcrumbs and no red warning text on these pages.

## Cookies

- **Must:** consent before any non-essential cookie or storage. A service-specific cookies page by public beta, linked from the footer and the banner. Radios default to "no" on first visit. Show a success banner after saving. If the consent flow needs JS, provide a version that works without it.
- Shared libraries set no cookies and add no analytics. Any host that does owns the consent.

## Components with rules engineers break

- **Buttons:** one primary per page. Labels are sentence-case verbs ("Save and continue"; "Accept and send" for legal declarations). Avoid disabled buttons. A start button is a link styled as a button. Use `preventDoubleClick` only if research shows a need, and the server still de-duplicates. Use a warning button only for destructive actions, with a confirmation step.
- **Links:** link text makes sense on its own (never "click here"). Avoid new tabs. If you must open one, say "(opens in new tab)" in the text and use `rel="noreferrer noopener"`. No external-link icons.
- **Tables** hold data, never layout. Use a `<caption>` and `scope`, and the numeric classes for numbers. Split large tables, and don't use infinite scroll.
- **Pagination** only when one page would be too slow or users need only the first few pages. Never in linear journeys. Hide it when there is one page.
- **Tabs** only for related content where users need one section at a time. Never for steps or comparisons, never as site navigation, never disabled. Without JS, tabs show all sections in order.
- **Notification banner:** at most one per page, just before the `h1`. Not for anything about the current task. The success variant only confirms something the user expected.
- **Summary list** holds key and value pairs, not tables or task lists. Summary card titles must be unique.
- **Skip link:** first in `<body>`, or right after the cookie banner. Not inside a `<nav>` or the header.
- **Exit this page:** only in services where being seen using them could put users at risk. An interruption page must explain it before the first page that shows the button.

## Content

- Write in plain English and sentence case. Spell out acronyms. Don't use "e.g." or "i.e." Avoid negative contractions ("can't", "don't"). Say "sorry" only for serious failures, and never make jokes in errors.
- Describe the action, not the interface ("Select Continue", not "click the green button").
- Every input has a programmatic label or legend. A visually hidden one is acceptable when the heading already asks the question.
- Court and legal terms may be necessary. Explain them for citizens, and keep them consistent with the wording HMCTS uses on GOV.UK.
- User-facing copy in shared packages (footer links, skip link, phase banner, judicial wording) changes only with content design review.

## References

- [Design System patterns](https://design-system.service.gov.uk/patterns/) and [components](https://design-system.service.gov.uk/components/)
- [Validation](https://design-system.service.gov.uk/patterns/validation/), [error summary](https://design-system.service.gov.uk/components/error-summary/), [error message](https://design-system.service.gov.uk/components/error-message/)
- [Question pages](https://design-system.service.gov.uk/patterns/question-pages/), [check answers](https://design-system.service.gov.uk/patterns/check-answers/), [confirmation pages](https://design-system.service.gov.uk/patterns/confirmation-pages/)
- [Cookies page](https://design-system.service.gov.uk/patterns/cookies-page/), [links](https://design-system.service.gov.uk/styles/links/)
- [Form structure](https://www.gov.uk/service-manual/design/form-structure), [writing for user interfaces](https://www.gov.uk/service-manual/design/writing-for-user-interfaces), [GOV.UK style guide](https://www.gov.uk/guidance/style-guide)

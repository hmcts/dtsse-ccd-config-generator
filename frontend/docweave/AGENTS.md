This is designed for judicial users for use on desktop computers; mobile support is not required.

# GOV.UK Frontend is the contract

[frontend/AGENTS.md](../AGENTS.md#the-contract-govuk-frontend-comes-first) applies here above all else:
- The `govuk-frontend` HTML and Nunjucks macros are the source of truth for any UI, including the demos.
- CSS changes rely on standard specificity, and `!important` is never used.
- Inline styles are never added to HTML elements, including from editor JavaScript.

# Pasting from Word and Google Docs

Do not reimplement Word or Google Docs. Paste handling fixes content that would otherwise be lost or misplaced, such as dropped list items; it does not interpret source-app features such as tracked changes, struck-through wording, suggestions or comments. That content pastes as ordinary text for the author to correct in the editor.

### Change description ###



### Checklist ###

- [ ] Tests follow [docs/testing-strategy.md](../docs/testing-strategy.md), or this PR explains why they don't
- [ ] Docs, `AGENTS.md` and READMEs updated where behaviour, commands or configuration changed
- [ ] Database changes are new migrations; no released migration was edited, renamed or removed
- [ ] If `sdk/doc-toolkit` output can change: `DocRequestJson.RENDERING_VERSION` bumped and goldens regenerated
- [ ] If services on Spring Boot 3 need this change: a matching PR raised against `7.x`
- [ ] Frontend: `govuk-frontend` markup kept, no `!important` and no inline styles
- [ ] No personal data (names, addresses, case data, tokens) added to logs

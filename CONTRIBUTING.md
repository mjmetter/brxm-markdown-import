# Contributing to brxm-markdown-import

Thanks for considering a contribution. Bug reports, docs fixes, support for more field kinds
and reports from other brXM versions are all welcome. This project follows a
[Code of Conduct](CODE_OF_CONDUCT.md). Please report security problems privately, as described
in [SECURITY.md](SECURITY.md).

This is an independent project, not affiliated with Bloomreach. Questions about brXM itself
belong with Bloomreach's own channels.

## Before you start

- **Small fixes** (typos, docs, an obvious bug): open a pull request directly.
- **Bigger changes** (a new front matter key, a new field kind, a change to the API or the
  send script): open an issue first, so we can agree on the approach before you put in the
  work.

A few principles decide what gets merged:

- **Through the workflow API only.** Documents are created, edited and published the way the
  CMS editor does it, as the authenticated user. Fields are only written on the draft the
  workflow hands out (`obtainEditableInstance`), never on the published or unpublished variant
  directly.
- **Validate everything before writing anything.** A bad request leaves the repository as it
  was.
- **Small and self-contained.** brXM libraries are `provided`; anything else must be small and
  shaded into the jar. No new dependencies without discussion.

## Licence

brxm-markdown-import is licensed under the [MIT License](LICENSE). By submitting a
contribution, you agree that it is licensed under the same MIT License ("inbound = outbound").
You keep the copyright to your work.

## Getting started

You need Java 17 and Maven 3.9. brXM is downloaded from Bloomreach's public Maven repository
(declared in `pom.xml`); no account is needed.

```bash
# Fork the repository on GitHub, then:
git clone https://github.com/<your-username>/brxm-markdown-import.git
cd brxm-markdown-import
mvn verify          # build and all tests, the same as CI
```

## Development loop

```bash
git checkout -b short-description-of-change
mvn verify
git commit
git push origin short-description-of-change   # then open a pull request
```

## Pull request expectations

- CI must be green. `main` is protected: every change goes through a pull request with
  passing CI.
- Add unit tests for new logic. Everything that doesn't need a repository (front matter,
  Markdown, field mapping, the create/update rules, the REST resource, the send script) is
  unit-tested; `jcr/` is the thin glue to the workflow API.
- If you change anything in `jcr/` or the REST resource, check it by hand against a running
  brXM CMS, following "Verifying an installation" in the [README](README.md#verifying-an-installation),
  and say in the pull request which steps you ran and on which brXM version.
- Follow the style of the code around your change. Keep changes focused: one concern per pull
  request.
- Keep the README in line with the code (front matter keys, error codes, configuration).
- Add a line under `Unreleased` in [CHANGELOG.md](CHANGELOG.md) for anything a user would
  notice. Say so clearly if it is a breaking change (the changelog defines what counts).

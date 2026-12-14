# Changelog

Notable changes to brxm-markdown-import. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/).

A breaking change needs a new major version. Breaking means that something which worked
before stops working or behaves differently:

- the front matter: a reserved key removed or renamed, or its meaning changed; a field value
  that was accepted is now rejected
- the API: the endpoint path or its default configuration, the response fields, the HTTP
  status codes or the error codes
- the send script `bin/md-import`: its options, environment variables, exit codes, or the way
  it writes the id into the file
- the brXM versions it runs on

## [Unreleased]

## [1.1.0] - 2026-12-14

### Added

- Hero images: an image link field in the front matter names an image file sent in the same
  request (`multipart/form-data`, with an `X-Requested-By` header). The image is stored in the
  gallery folder given by the new `imageFolder` key, with the CMS's own variants and upload
  limits, and linked from the field. A changed image is replaced only when this document alone
  shows it; otherwise `409`, and nothing is written.
- `bin/md-import` sends the image files the front matter refers to.
- Module setting `gallery.root` (default `/content/gallery`).
- The response has an `images` list.

## [1.0.1] - 2026-12-14

### Added

- Published to Maven Central (`nl.michaelmetternich:brxm-markdown-import`): add the dependency
  to the CMS webapp, no need to build it yourself first. Releases include sources and javadoc
  jars and are signed with GPG.
- Security policy, contribution guide and code of conduct.
- CI runs `mvn verify` on every pull request; Dependabot proposes dependency and GitHub Actions
  updates (brXM minor and major versions are upgraded by hand).

### Changed

- commonmark, shaded into the jar, from 0.24.0 to 0.33.0. Rendered HTML can differ in details
  from 1.0.0; for the Markdown tested so far it is identical.
- Compiled against brXM 16.1.1 (was 16.1.0), and tested with 16.1.1 community edition.

## [1.0.0] - 2026-12-02

First release, tested with brXM 16.1.0 community edition.

- REST endpoint in the CMS webapp (`/cms/ws/markdown-import/documents`): send a Markdown file
  with YAML front matter and it creates or updates a document in the running CMS, without a
  restart.
- Works for any document type: front matter keys are matched against the fields of the type,
  read from the CMS at request time. Text, boolean, whole number, decimal, date and
  multi-valued text fields.
- The body is rendered to HTML (CommonMark with tables) and stored in the type's rich text
  field, through the CMS's own rich text filter.
- Documents are created, edited and optionally published (`?publish=true`) through the brXM
  workflow API, as the authenticated CMS user.
- All input is validated before anything is written; errors are JSON with a status, a code
  and the field.
- `bin/md-import`: a bash script that sends a file and writes the id of a new document back
  into it, so the next run updates the same document.

[Unreleased]: https://github.com/mjmetter/brxm-markdown-import/compare/v1.1.0...HEAD
[1.1.0]: https://github.com/mjmetter/brxm-markdown-import/compare/v1.0.1...v1.1.0
[1.0.1]: https://github.com/mjmetter/brxm-markdown-import/compare/v1.0.0...v1.0.1
[1.0.0]: https://github.com/mjmetter/brxm-markdown-import/releases/tag/v1.0.0

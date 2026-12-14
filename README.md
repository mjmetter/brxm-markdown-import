# Markdown import for brXM (community edition)

A small extension for Bloomreach Experience Manager (brXM) 16.1 community edition. It adds a REST endpoint to
the CMS webapp: send it a Markdown file with YAML front matter and it creates or updates a document in the
running CMS. No conversion to YAML, no restart.

> Unofficial. This is an independent open-source project and is not affiliated with, endorsed by or supported
> by Bloomreach.

How it was built, with the workflow skill: [Building a tool with my own workflow](https://michaelmetternich.com/articles/building-a-tool-with-my-own-workflow/).

- Works for any document type: the front matter keys are matched against the fields of the type, read from the
  CMS at request time.
- The Markdown body is rendered to HTML (commonmark, with tables) and stored in the type's rich text field,
  passed through the CMS's own rich text filter.
- Documents are created and edited only through the brXM workflow API, as the authenticated CMS user, the way
  the CMS editor does it. The result is a normal document in preview; `?publish=true` publishes it as well.
- A hero image can come along in the same request: it is stored in a gallery folder with the CMS's own
  scaling (thumbnail and any custom variants), and linked from the document's image field.
- `bin/md-import` is a small bash script that sends a file and writes the id of a new document back into it,
  so the next run updates the same document.

Status: tested with brXM **16.1.0 and 16.1.1 community edition** (see "Tested"). It relies on brXM 16.1 internals (see
"Notes").

## Tested

Unit tests (`mvn verify`) cover the front matter parsing, Markdown rendering, field mapping, the create and
update rules, the REST mapping and the send script. The workflow part of 1.0.0 was verified by hand against a
running brXM 16.1.0 community edition CMS, with one admin user:

- Tested: `401` without or with wrong credentials; create (`201`, id written back, draft and unpublished
  variants, fields, rich text, display name); unknown field (`400`, nothing created); update (`200`, preview
  only); `--publish` (`200`, live); no id for an existing name (`409`); unknown id (`404`); missing folder
  (`400`).
- Not tested: `403` for a user without the author role, and `409 document-in-use` for a document another user
  has open in the editor (both need a second user).
- 1.0.1 against brXM 16.1.1 community edition: `401` without or with wrong credentials, unknown field
  (`400`), create (`201`), update (`200`). The stored rich text was identical to that of the same
  Markdown imported with 1.0.0.
- Images (1.1.0) against brXM 16.1.1 community edition, admin user: create (`created`, original and
  thumbnail stored like a CMS upload, field linked); re-import of the same file (`unchanged`); changed file
  for the only document that shows it (`replaced`); a different file under an existing name from another
  document (`409 image-exists`); a changed file for an image other documents show too (`409 image-shared`);
  multipart without `X-Requested-By` (`400 missing-header`).
- Other brXM versions: untested.

## Install

1. Add it to the CMS webapp of your project (`cms/pom.xml`):

   ```xml
   <dependency>
     <groupId>nl.michaelmetternich</groupId>
     <artifactId>brxm-markdown-import</artifactId>
     <version>1.0.1</version>
   </dependency>
   ```

   It is on Maven Central, which every Maven build uses by default: no extra repository needed. Needs
   Java 17. The jar is self-contained apart from the brXM libraries: commonmark is shaded and relocated
   into it, so it adds no dependencies to your project.

   To build it yourself instead: clone this repository, run `mvn install` and use the version in
   `pom.xml`.

2. Rebuild and restart the CMS once. The module registers itself through its own HCM module
   (`hcm-module.yaml`, `hcm-config/markdown-import-module.yaml`); afterwards
   `/hippo:configuration/hippo:modules/markdown-import` exists in the console.

Configuration (properties of `/hippo:configuration/hippo:modules/markdown-import/hippo:moduleconfig`):

| Property | Default | Meaning |
|---|---|---|
| `jaxrs.endpoint.address` | `/markdown-import` | Endpoint address below `/cms/ws` |
| `content.root` | `/content/documents` | Documents can only be created below this node |
| `gallery.root` | `/content/gallery` | Images can only be stored below this node |
| `authorization.permission` | `hippo:author` | Permission the user needs on `content.root` |

## Front matter

The file starts with a `---` line, YAML, and a closing `---` (or `...`) line. Everything after is the body.
The YAML must be a flat mapping; values are text, numbers, booleans or lists of those.

```markdown
---
type: website:article
folder: website/articles
title: Hello world
introduction: A first article.
publicationdate: 2026-12-02
---
# Hello

The body is **Markdown**.
```

Reserved keys:

| Key | Meaning |
|---|---|
| `id` | UUID of an existing document (its handle). Present: update that document. Absent: create. |
| `type` | Document type, e.g. `website:article`. Required to create. |
| `folder` | Folder, relative to `content.root` or absolute inside it. Must exist. Required to create. |
| `name` | Node name of a new document. Default: slug of the display name. |
| `displayName` | Display name of the document. On create it defaults to the type's `title` field. |
| `bodyField` | Rich text field for the body. Only needed when the type has several. |
| `imageFolder` | Gallery folder for images, relative to `gallery.root` or absolute inside it. Must exist. Required when an image field is set. |

All other keys are field values. Use the full name (`website:title`) or the short name (`title`, resolved with
the prefix of the document type). Rules:

- Text, boolean, whole number, decimal and date fields are supported. Multi-valued text fields take a list.
- Dates: `2026-12-02` (start of day in the server's time zone) or an ISO date-time such as
  `2026-12-02T10:30:00+01:00`.
- An unknown key is an error (nothing is written), as is a value of the wrong kind.
- Rich text fields cannot be set from front matter (the body goes there). Other compound fields are not
  supported and are left untouched.
- Image link fields (`hippogallerypicker:imagelink`) take the path of an image file sent with the request; see
  "Images".
- When updating, `folder` and `name` are ignored with a warning: documents are not moved or renamed. The
  `type`, if given, must match the document.

Out of scope: images in the body, other assets (PDFs and such), creating folders, moving or renaming documents.

## Images

A front matter value for an image link field names an image file, by the same path the request sends it under
(the send script uses the path relative to the Markdown file):

```markdown
---
type: website:article
folder: website/articles
title: Hello world
image: images/hello-hero.png
imageFolder: website
---
```

- The image is stored as `<imageFolder>/<file name>` (`/content/gallery/website/hello-hero.png`), through the
  gallery workflow as the authenticated user, like an upload in the CMS: same image set type, same variants
  (thumbnail and any custom ones from the `galleryProcessorService` configuration), same scaling.
- Accepted: PNG, JPEG and GIF, within the CMS upload limits of `imageValidationService` (default 4 MB,
  1920 × 1280 pixels, file types from its `extensions.allowed`). SVG is not accepted. The content must match the
  file extension.
- Re-import with the same file: the image is reused, nothing is written to it.
- An image with that name already exists with different content:
  - it is replaced only when it is the image this document already shows in that field, and nothing else
    (another document, a link in rich text) links to it, as far as the user can read;
  - otherwise `409 image-exists` or `409 image-shared`, and nothing is written: rename the file to add a new
    image, or replace it in the CMS.
- Images are checked before anything is written, and stored before the document. If writing the document then
  fails, the stored image stays in the gallery; the next import reuses it.
- The gallery and upload settings are read when the CMS starts: restart it after changing them.


## API

```
POST http://localhost:8080/cms/ws/markdown-import/documents[?publish=true]
Authorization: Basic ...
Content-Type: text/markdown; charset=utf-8

<the .md file>
```

With images, the same as one `multipart/form-data` request: a part named `markdown` with the file, and a part
named `file` per image, its `filename` being the path the front matter uses. Multipart requests must carry an
`X-Requested-By` header (any value): a form on another website can't set it, so a browser that is logged in to
the CMS can't be made to send one. Each part may be up to 32 MB.

```
curl -u editor -H 'X-Requested-By: md-import' \
  -F 'markdown=@hello.md;type=text/markdown' \
  -F 'file=@images/hello-hero.png;filename=images/hello-hero.png' \
  http://localhost:8080/cms/ws/markdown-import/documents
```

Success: `201` for a new document, `200` for an update. `images` lists each image field with what happened to
the image: `created`, `replaced` or `unchanged`.

```json
{"id":"3f2504e0-4f89-11d3-9a0c-0305e82c3301","path":"/content/documents/website/articles/hello-world",
 "type":"website:article","name":"hello-world","displayName":"Hello world",
 "created":true,"published":false,"warnings":[],
 "images":[{"field":"website:image","id":"9b2e…","path":"/content/gallery/website/hello-hero.png","action":"created"}]}
```

Errors have the shape `{"status":409,"code":"name-exists","message":"...","field":"name"}`:

| Status | Codes |
|---|---|
| 400 | `invalid-front-matter`, `unknown-field`, `invalid-value`, `unsupported-field`, `missing-type`, `unknown-type`, `missing-folder`, `invalid-folder`, `folder-not-found`, `missing-display-name`, `invalid-name`, `type-mismatch`, `no-html-field`, `ambiguous-body-field`; images: `missing-image-folder`, `image-folder-not-found`, `image-not-sent`, `image-type-not-allowed`, `invalid-image`, `image-too-large`, `invalid-image-name`, `image-name-conflict`; multipart: `missing-header`, `invalid-request` |
| 401 | Missing or wrong credentials |
| 403 | The user lacks the permission on `content.root`; `publish-not-allowed`; `folder-not-writable`; `image-folder-not-writable`; `workflow-not-available` |
| 404 | `document-not-found` (unknown `id`, or a document outside `content.root`) |
| 409 | `name-exists` (create), `document-in-use` (someone else is editing the document), `image-exists`, `image-shared` (see "Images") |
| 413 | `too-large`: a multipart part over 32 MB |
| 415 | Content type is not `text/markdown`, `text/plain` or `multipart/form-data` |
| 500 | `repository-error` (details in the CMS log) |

All input is validated before anything is written. If a failure happens after a new document was created, the
error message names its path so the leftover draft can be finished or deleted in the CMS.

### Roles

The user needs the `author` role on the content root to import, and the `editor` role on the folder (or
document) to use `publish=true`.

## Send script

`bin/md-import [--publish] FILE.md` (bash and curl):

```
export MD_IMPORT_USER=editor
export MD_IMPORT_PASSWORD=...
bin/md-import article.md             # create or update, document ends up in preview
bin/md-import --publish article.md   # and publish
```

- `MD_IMPORT_URL` overrides the endpoint (default `http://localhost:8080/cms/ws/markdown-import/documents`).
- The credentials are passed to curl on stdin, so they do not appear in the process list. Use HTTPS (or
  localhost) anyway: Basic authentication sends them in the clear.
- Images: a front matter value that is a relative path to an existing `.png`, `.jpg`, `.jpeg` or `.gif` file
  next to the Markdown file (letters, digits, `.`, `_`, `-` and `/` only; no `..`) is sent along, in one
  multipart request with the `X-Requested-By` header. Without such values the request is plain
  `text/markdown`, as before.
- On a created document (201) the script inserts `id: <uuid>` as the first front matter line, unless the file
  has one already. An update leaves the file alone.
- Any non-2xx answer: the error JSON goes to stderr and the exit code is 1 (2 for usage errors).

## Verifying an installation

Against a running CMS, with a test file in a folder you can delete from:

1. POST without credentials: `401` with `WWW-Authenticate: Basic`.
2. `bin/md-import test.md`: `201`, `id:` written into the file; the document shows up in the CMS with the right
   fields, rich text and display name, in preview, created by the user.
3. Edit the body and run again: `200`, unpublished changes only. `--publish`: `200`, `"published":true`.
4. Remove the `id:` line: `409 name-exists`. A random UUID: `404`.
5. Open the document in the CMS editor as another user and import: `409 document-in-use`.
6. A user without the author role: `403`.

## Notes

- The endpoint authenticates with HTTP Basic through brXM's own JAX-RS invoker. To give the resource the
  logged-in JCR session, `SessionExposingInvoker` overrides the protected `checkAuthorized` hook of
  `AuthorizingRepositoryJaxrsInvoker`. That is small and isolated in one class, but it is internal API and may
  break in a future brXM version.
- Images are written with the CMS's own gallery code (`ScalingGalleryProcessor`, `ImageBinary` from the CMS
  frontend libraries), which is internal API too. The CMS's `makeImage` itself can't be used outside the CMS UI
  (it needs a Wicket session), so the plugin repeats its steps and reads the variants from the image set's node
  type. An image set type whose variants come only from the editor's type definition, not from the node type,
  would get only the variants it already has.
- The CMS must have the Jackson, CXF, rich text processor and gallery libraries it ships with; nothing else
  needs to be added.

## Development

```
export JAVA_HOME=...   # JDK 17
mvn verify
```

JUnit 5 and Mockito. Everything that does not need a repository (front matter, Markdown, field mapping, the
create/update rules, the REST resource, the send script against a stub server) is unit-tested; `jcr/` is the
thin glue to the workflow API.

## Contributing and security

Contributions are welcome: see [CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md).
Changes are listed in [CHANGELOG.md](CHANGELOG.md). Please report security problems privately, as described in
[SECURITY.md](SECURITY.md), not in a public issue.

## Licence

MIT, see [LICENSE](LICENSE).

# Security policy

## Reporting a vulnerability

Please don't report security problems in a public issue. Use GitHub's private reporting
instead: on the repository's **Security** tab, choose **Report a vulnerability**
([direct link](https://github.com/mjmetter/brxm-markdown-import/security/advisories/new)).
Only the maintainer sees the report. If you can't use GitHub, email
[opensource@michaelmetternich.com](mailto:opensource@michaelmetternich.com) instead.

Include what you found, how to reproduce it (brXM version, request, front matter), and what
an attacker could do with it.

## What to expect

brxm-markdown-import is maintained by one person in their own time. You can expect a first
reply within two weeks, and a fix or a decision as soon after as the problem warrants. You'll
be credited in the advisory unless you'd rather not be.

## Supported versions

Only the latest release and `main` get security fixes.

## Scope

The endpoint writes documents into a CMS on behalf of an authenticated user, so these are in
scope:

- **Authentication and authorization:** requests without valid credentials, or by a user
  without the required role, that create, update or publish documents. This includes
  publishing without the `editor` role. (The `403` case for a user without the `author` role
  has not been tested against a running CMS yet; see "Tested" in the [README](README.md#tested).)
- **Writing outside the requested place:** creating documents outside `content.root` or the
  requested folder, or updating a document the given `id` doesn't belong to, through path,
  name or id manipulation.
- **Images:** storing images outside `gallery.root` or the requested folder; replacing an
  image that another document shows; files that are not the image type they claim to be, or
  that get past the upload limits; a cross-site multipart request (from a browser that is logged
  in to the CMS) that gets through without the `X-Requested-By` header.
- **Script injection in stored rich text:** front matter or Markdown that ends up as script in
  the stored HTML, for example raw HTML in the Markdown or links with `javascript:` URLs.
- **Information leaks in error responses:** stack traces, internal details or JCR paths beyond
  what the caller needs to fix the request.
- **The `bin/md-import` script:** credentials showing up in the process list, shell history or
  logs; values from the environment or the file that break out of quoting and change the
  request.

Out of scope: running the CMS on the internet with the default `admin`/`admin` credentials, or
any other default account left unchanged.

# Releasing

Releases go to Maven Central through the Central Portal (central.sonatype.com), from the
maintainer's machine. A published version can never be changed or removed: check the deployment
in the portal before publishing it.

## One-off setup

1. **Portal account and namespace.** Sign in at central.sonatype.com. The namespace
   `nl.michaelmetternich` is verified with a DNS TXT record on `michaelmetternich.nl`.
2. **User token.** Portal → account → *Generate User Token*. Put it in `~/.m2/settings.xml`, never
   in the repository:

   ```xml
   <settings>
     <servers>
       <server>
         <id>central</id>
         <username>TOKEN-USERNAME</username>
         <password>TOKEN-PASSWORD</password>
       </server>
     </servers>
   </settings>
   ```

3. **GPG key.** `gpg --full-generate-key` (ed25519 or RSA 4096), then publish the public key so
   Central can check the signatures:

   ```
   gpg --keyserver keys.openpgp.org --send-keys FINGERPRINT
   gpg --keyserver keyserver.ubuntu.com --send-keys FINGERPRINT
   ```

   Current key (since 2026-12-11): ed25519, fingerprint
   `62EE C9FC 4251 A968 1D66 42F8 56EF 207C AD00 9E53`, uid `opensource@michaelmetternich.com`,
   expires 2028-12-10. Extend it before then (`gpg --quick-set-expire FINGERPRINT 2y`) and send it to
   the keyservers again.

   If the GPG step fails with "Exit code: 2", the passphrase prompt didn't come up in time: sign
   any file once (`echo test | gpg --clearsign`) so the agent caches the passphrase, then run Maven
   again.

## Each release

`main` only takes changes through a pull request, so the release version goes in through one too.

1. On a branch: move the `Unreleased` entries in `CHANGELOG.md` to a new version section, update
   the version in the README "Install" section, and set the version:

   ```
   mvn versions:set -DnewVersion=X.Y.Z -DgenerateBackupPoms=false
   ```

   Commit `chore: release X.Y.Z`, open a pull request, merge it once CI is green.
2. On the updated `main`, build and upload. Sign something first so the GPG agent has the
   passphrase cached (Maven's own prompt tends to time out):

   ```
   echo test | gpg --clearsign > /dev/null
   mvn -P release clean deploy
   ```

   The `release` profile adds the sources and javadoc jars, signs everything (GPG asks for the
   passphrase) and uploads the bundle. The build waits until the portal has validated it.
3. Portal → *Deployments*: check the files (jar, pom, sources, javadoc, `.asc` signatures), then
   *Publish*. It shows up on repo1.maven.org within about 30 minutes; the changelog date is
   the day it was published.
4. Tag the release commit `vX.Y.Z` (`git tag -a vX.Y.Z -m "brxm-markdown-import X.Y.Z"`), push the
   tag, and make a GitHub release with the changelog section.
5. In a second pull request, set the next snapshot version (`X.Y.(Z+1)-SNAPSHOT`):
   `chore: start X.Y.(Z+1)-SNAPSHOT`.

If validation fails, nothing is published: fix it, drop the failed deployment in the portal and
deploy again.

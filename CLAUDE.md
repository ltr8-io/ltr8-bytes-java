# ltr8-bytes — RFC 4648 base encodings

A Java library, `io.ltr8.bytes`, for the base encodings of RFC 4648: base64, base64url, base32 and base16. Its runtime
dependencies are of the ltr8 family alone: it may depend on another ltr8 library, and on nothing outside the family.
It has none.

The repository holds the build and no source yet. The library is being prepared within the TSON implementations for
Java and TypeScript, which write and confirm it first, and it moves here once they have confirmed it. What the library
answers is settled at the hub, and `README.md` and this file gain their account of it in the change that brings it.

`README.md` is the account a consumer reads. Outstanding work is the hub's issues, and this repository keeps no list
of its own.

This repository is the Java port of the ltr8-bytes project, one library in several languages, managed from its hub,
`../ltr8-bytes` (`ltr8-io/ltr8-bytes`). The hub holds what every port shares: the issues, the conformance suite
(`conformance/`), each question's name in each language (`docs/surface.md`), the differences that are deliberate
(`docs/differences.md`) and the rules of a release (`docs/releasing.md`).

- **No port is the reference.** Two ports that differ are settled by RFC 4648, and never by what another port
  answers.
- **The value's type is the host's, where it has one.** A sequence of octets is answered with the JDK's own type for
  it, preferably an immutable one, and no new type is defined beside it: the library parses strictly itself, answers
  with the JDK's type, and adds what the type lacks as functions over it. Where the JDK has no such type, or its type
  cannot hold the standard's value exactly, the library defines its own. The ports agree in their answers, not in
  their types.
- **A parser refuses with a typed syntax exception** that carries a stable reason code and an index, and nothing
  returns null. The reason and the index are the contract between ports; the message is this port's own. A check that
  answers a boolean, with no exception, may stand beside a parser.
- **A change starts from an issue at the hub**, which commits and pull requests reference as
  `Refs ltr8-io/ltr8-bytes#N` and never close: an issue that names ports is closed at the hub, when its fix is
  released in every port it names. No issue is opened in this repository, and no pull request is taken from outside
  the project: a change is made across every port at once.
- **The version is the project's.** `X.Y.Z` means the same answers in every port, but for the differences
  `docs/differences.md` lists, and a release is cut in every port together.

The TSON implementation for Java is `litterat/ltr8-io-tson-java`, where the library is prepared as its module
`ltr8-bytes`. A commit imported from there carries an `Imported-from:` trailer naming the original, and an issue or
pull request such a message names is that repository's (`litterat/ltr8-io-tson-java#N`).

## Build

```
./gradlew build                  # compiles, generates the Javadoc (doclint) and runs the tests
./gradlew test --tests "io.ltr8.bytes.<a test class>"
./gradlew publishToMavenLocal    # unsigned, and needs no key
scripts/check-line-length.sh     # lines this working tree adds over 125 characters
```

The build compiles for Java 21 on whichever JDK runs it. The tests run on that JDK, so a change is tested on Java 21
and on the latest by running the build under each (`JAVA_HOME`).

JDKs on the development machine are installed with SDKMAN, one directory a version under
`~/.sdkman/candidates/java/` (list it for what is there): `JAVA_HOME=~/.sdkman/candidates/java/<version> ./gradlew build`.

The module is `io.ltr8.bytes`, and exports the one package of that name. `src/main/java/module-info.java` is written
with the first type: a module cannot export a package that holds none, so there is no module descriptor while there
is no source.

## A change

All work goes through a pull request: a branch off `main`, a pull request against `main`, and nothing committed to
`main` directly. A commit to a branch waits for nothing.

A pull request of code is assessed by an agent that did not write it, one given this repository and the pull request
and nothing else, and its assessment is a comment on the pull request. Code is everything but prose: sources, tests,
the build, the workflow and the scripts. A pull request of documentation alone, the Markdown files, needs no
assessment. The hub's manager merges, as a merge commit, when the assessment is clean and CI is green for the head
commit. A finding goes back to the writer, and the pull request is assessed again.

Whoever writes a change does not assess it and does not merge it.

### Before a pull request

Run these and report the results; fix what fails.

1. **Tests for the area, then `./gradlew build`, on Java 21 and on the latest Java installed.** The build compiles for
   21 whichever JDK runs it, and the tests run on that JDK: `JAVA_HOME=<jdk> ./gradlew build` for each. `build` runs
   javadoc, so a dangling `{@link}` fails here. Count the tests that ran from `build/test-results`, not the last line.
2. **A fix's test fails without the fix.** Undo the main-code change in the working tree, rerun the new test, watch it
   fail, restore. Say in the report that you did. A test that passes either way guards nothing.
3. **`scripts/check-line-length.sh main`**: lines the branch adds over 125 *characters*. Long lines already in a
   touched file are not this change's to fix.
4. **Comments in every edited class say why, never what**: the ones the edit made untrue or unnecessary are deleted,
   and none was added to describe the change (Conventions).
5. **`README.md` says what the library now does.** A change a caller can see changes the README in the same pull
   request.
6. **This file's invariants are updated only if an invariant changed**, and each still names the test that holds it.
7. **Check the hub's open issues**, which are the outstanding work (`gh issue list -R ltr8-io/ltr8-bytes`). Ask of
   *each* "does this branch settle it, or make it false?", not only the issue the work started from, and name each
   one that it does in the report, for the manager. Closing an issue is the hub's.

### The pull request

1. The issue at the hub that the work starts from (`gh issue view <n> -R ltr8-io/ltr8-bytes`): the defect or the goal,
   with the reproduction, and the durable record of *why*. It exists before the work does. No issue is opened in this
   repository; where the work has none at the hub, say so and wait for it.
2. One commit, or the cadence the manager set; the message ends `Refs ltr8-io/ltr8-bytes#N`, then the co-author line.
   Never a closing keyword (`Closes`, `Fixes`), in the commit or in the pull request: it would close the hub issue at
   the merge, and an issue that names ports closes when its fix is released in every port it names.
3. `git push -u origin <branch>`, then `gh pr create --base main`.
4. CI, matched to the head commit: `gh pr checks --watch` can return at once with the *previous* commit's finished
   run.

   ```
   SHA=$(git rev-parse HEAD)
   gh run list --commit "$SHA" --json databaseId,status,conclusion
   gh run watch <id> --exit-status        # never piped: a pipe reports the last command's status
   ```

   Report the pull request's link and the conclusion for that SHA. Then stop: the assessment and the merge are not
   the writer's.

## Releasing

A release waits for the owner's word for that version, and it is the one thing here that does. It goes to Maven
Central as one signed archive, and once published it is permanent. The version released is the project's: every port
releases it, each by its own steps, under the rules of the hub's `docs/releasing.md`. Only Gradle's own plugins take
part; the upload is `curl`.

1. A pull request sets `version` in `build.gradle.kts` to the release, and its merge commit is tagged `v<version>`.
2. `./gradlew centralBundle`, on that tag, makes `build/central/ltr8-bytes-<version>-central-bundle.zip`: the jars,
   the POM and the module metadata, each with its signature and checksums. It refuses a snapshot. The signer is the
   `gpg` on the path, with its default key or the one `signing.gnupg.keyName` names in `~/.gradle/gradle.properties`.
   A machine with no keyring passes the private key, ascii-armoured, in `ORG_GRADLE_PROJECT_signingKey` and its
   passphrase in `ORG_GRADLE_PROJECT_signingPassword`.
3. `scripts/upload-central-bundle.sh <the zip>` uploads it, with a Central Portal user token in
   `CENTRAL_TOKEN_USERNAME` and `CENTRAL_TOKEN_PASSWORD`. Maven Central validates the bundle and holds it.
4. The owner publishes the held deployment in the Central Portal. Nothing else publishes it.
5. A pull request sets `version` to the next snapshot, and the README's coordinates name the version released.

## Conventions

- Java 21, and no runtime dependency outside the ltr8 family; JUnit (Jupiter) for tests only.
- **A comment says why, never what.** The code says what it does and a test's name says what must hold. A comment
  earns its place with the invariant a reader would break or the reason the obvious alternative is wrong. Present
  tense, current contract: no dates, no "used to", no "no longer". An edit deletes the comments it makes untrue.
- Public API (the exported package) is the one place a comment says what: what a caller may pass and what comes back.
  Javadoc and the README describe RFC 4648 in words that read without the RFC.
- A behaviour is pinned by a test that asserts results exactly, and a fix's test is shown to fail without the fix.
- Lines are at most 125 characters, comments and code.
- No literal control, BOM, NEL, LS or PS character and no lone surrogate in source or tests: `\uXXXX` escapes.
- Every jar carries `LICENSE` and `NOTICE` in its `META-INF`. `LICENSE` is the one every ltr8 repository carries.

## Invariants

Each is easy to break silently; the test that holds it is named.

None is stated yet. An invariant is added here with the code that keeps it and the test that holds it.

# ltr8-bytes — RFC 4648 base encodings

A Java library, `io.ltr8.bytes`, for the base encodings of RFC 4648: base64, base64url, base32 and base16. Its runtime
dependencies are of the ltr8 family alone: it may depend on another ltr8 library, and on nothing outside the family.
It has one, ltr8-unicode-units (`io.ltr8:ltr8-unicode-units` 1.0.0, module `io.ltr8.unicode.units`): a refused
text's length in code points is that library's, and this one holds no copy of it. Where the JDK answers
that question alike and faster, ltr8-unicode-units takes the JDK's answer itself; this library does not go round it.

The value is the octets, a `byte[]`: the JDK's type, so the library defines none. `BytesEncoding` names the four
encodings and counts, and `BytesFormat` reads text, a `CharSequence` or ASCII octets, to octets and writes octets back
under one set of options, made by its builder: the encoding, a length, a minimum and a maximum for the number of octets,
base64's padding allowed to be left off (`allowMissingPadding`), and the `BytesFormat.ReadRefusal` and
`BytesFormat.WriteRefusal`, nested in it, that answer the exception a refusal throws. A `BytesValue` is given at the
read (`readValue`). What the library answers is settled at the hub. `BytesFormat` is an experiment for
ltr8-io/ltr8-io-standards#99, on the branch `experiment/format`, and replaces 1.0.0's `BytesParser`, `BytesRefusal` and
the reads and writes of `BytesEncoding`.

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
- **A format refuses with a typed syntax exception** that carries a stable reason code and an index, and nothing
  returns null. The reason and the index are the contract between ports; the message is this port's own. A check that
  answers a boolean, with no exception, may stand beside a read.
- **A change starts from an issue at the hub**, which commits and pull requests reference as
  `Refs ltr8-io/ltr8-bytes#N` and never close: an issue that names ports is closed at the hub, when its fix is
  released in every port it names. No issue is opened in this repository, and no pull request is taken from outside
  the project: a change is made across every port at once.
- **The ports agree on `MAJOR.MINOR`, and the patch is this port's own**. Every port at `X.Y` gives the answers of the
  conformance suite at `X.Y`, which is the hub at the tag `vX.Y.0`, but for the differences `docs/differences.md`
  lists. A minor or major version changes what a caller sees, and is released in every port together. A patch fixes
  this port alone: a defect against the suite, the cost, the build, or packaging that Java alone needs and that breaks
  no dependent. It changes no answer the suite asks for, and moves no other port's number. A prerelease, `-SNAPSHOT`,
  is this port's own and claims no alignment.

The TSON implementation for Java is `litterat/ltr8-io-tson-java`, where the library is prepared as its module
`ltr8-bytes`. A commit imported from there carries an `Imported-from:` trailer naming the original, and an issue or
pull request such a message names is that repository's (`litterat/ltr8-io-tson-java#N`).

## Build

```
scripts/fetch-suite.sh           # the conformance suite at the hub commit SUITE_PIN names, into .suite/
./gradlew build                  # compiles, generates the Javadoc (doclint) and runs the tests
./gradlew test --tests "io.ltr8.bytes.<a test class>"
./gradlew parseAllocation        # the allocation figures, in the interpreter; `test` runs it
./gradlew publishToMavenLocal    # unsigned, and needs no key
scripts/check-line-length.sh     # lines this working tree adds over 125 characters
```

The build compiles for Java 21 on whichever JDK runs it. The tests run on that JDK, so a change is tested on Java 21
and on the latest by running the build under each (`JAVA_HOME`).

JDKs on the development machine are installed with SDKMAN, one directory a version under
`~/.sdkman/candidates/java/` (list it for what is there): `JAVA_HOME=~/.sdkman/candidates/java/<version> ./gradlew build`.

The module is `io.ltr8.bytes`, and exports the one package of that name.

The tests include the project's conformance suite, which `HubVectorsTest` reads through `io.ltr8.vectors.HubSuite` from
`.suite/cases/`: the hub's `conformance/cases/` at the commit `SUITE_PIN` names, whose `README.md` is the contract the
reader is written to. `scripts/fetch-suite.sh` fetches it, from the sibling `../ltr8-bytes` when that holds the commit
and otherwise from GitHub, replaces a `.suite/` at another commit and leaves one at the pin alone. CI runs it before
the build. Without `.suite/`, or with `.suite/PIN` other than `SUITE_PIN`, the reader fails and says to run the
script; it never skips. `.suite/` is ignored by git and is in no jar. Moving the pin is a change of its own, and the
report gives the count of cases run, which `HubVectorsTest` asserts.

The suite at the pin is written to version 3 of the case format: 18 files and 6,790 cases, which the reader runs all
of. The reader reads version 3 alone, and holds the README's table of capabilities to its own marks both ways.
`HubAnswers.same` compares an answer whole: its verdict, its kind, its reason and index or its constraint, count and
bound, and its value. `FormatReads` asks each case through every read of a text, of octets and of a range, the try
forms and the checks, with the library's refusal and a caller's, and every value case through every write. Each
format an accepted case is asked of reads its `written` back, through `readBytes` of a `String`, to the value read. A
text refused for a length is read again without the lengths, and its value written again and refused for the same
constraint and count. The tallies of answers, of counts, of checks and of the texts written and refused again are held
to their figures at the pin, and `HubRunnerTest` and the `io.ltr8.vectors` tests each plant a wrong answer or a wrong
case that must fail.

The reader asks the format only through `Entries.Points`, which declares each of the format's 36 public reads, writes,
checks and counts, of the same name and parameters, and holds no code. One handler finds the format's method by the name
and parameter types of the point called, and calls it with the arguments as given, so a call is counted under the method
it calls. `Entries.NAMES` is held to the format's public methods found by reflection, and each name the handler looks a
method up under to that method's own signature. A call is counted under its site: its name, the host type of its
`CharSequence`, and whether it asks a whole sequence or a range. `HubAnswers.judged` holds each case's sites to what its
shape asks (`HubAnswers.required`), and `HubVectorsTest` holds the count of each site over the suite exactly, so a call
swapped for a sibling, a host type changed, or a whole asked for a range fails. `HubRunnerTest` plants each site of each
format wrong alone: its value, its syntax refusal, its constraint's count, its quiet refusal, its range read from 0 or
to the end, and its sink cleared. Each plant that takes must be seen, and the plants that take are held to their number;
the proof is itself planted. The suite's last tests, of the README's lists, the tallies and the sites, are planted
through the suite's own entry point. A new read or write of the format is added to `Entries.Points`, to the shape it
belongs to, and to a comparison, in one change.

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
Central as one signed archive, and once published it is permanent. A minor or major version is the project's: every
port releases it together, each by its own steps, under the rules of the hub's `docs/releasing.md`, and a port with
nothing to change still releases the number. A patch is this port's own: it is released here alone, by the same steps,
and moves no other port's number. Only Gradle's own plugins take part; the upload is `curl`.

1. A pull request sets `version` in `build.gradle.kts` to the release, gives `CHANGELOG.md`'s section its version and
   day, and takes from the README that nothing is released, naming the coordinates with the version. Once CI is green
   for its merge commit on `main`, matched by SHA, that commit is tagged `v<version>`, on the owner's word.
2. `./gradlew centralBundle`, on that tag, makes `build/central/ltr8-bytes-<version>-central-bundle.zip`: the jars,
   the POM and the module metadata, each with its signature and checksums. It refuses a snapshot. The signer is the
   `gpg` on the path, with its default key or the one `signing.gnupg.keyName` names in `~/.gradle/gradle.properties`.
   A machine with no keyring passes the private key, ascii-armoured, in `ORG_GRADLE_PROJECT_signingKey` and its
   passphrase in `ORG_GRADLE_PROJECT_signingPassword`.
3. `scripts/upload-central-bundle.sh <the zip>` uploads it, with a Central Portal user token in
   `CENTRAL_TOKEN_USERNAME` and `CENTRAL_TOKEN_PASSWORD`. Maven Central validates the bundle and holds it.
4. The owner publishes the held deployment in the Central Portal. Nothing else publishes it.
5. A pull request sets `version` to the next snapshot.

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

- **The value is the caller's.** Every array a read makes is new, no array given is kept, and an array given to be
  written into is written from the offset given and no further; a read into it answers the index after the octets
  (`TextTest.eachReadReturnsANewArray`, `JdkPathTest.eachArrayReturnedIsNewAndTheTextIsUnchanged`,
  `CallerFunctionsTest.readBytesAnswersANewArrayAndTheReadIntoTheCallersItsEnd`,
  `CallerFunctionsTest.theRoomAboutTheOctetsIsLeftAsItWas`,
  `BytesParseAllocationTest.anArrayWithRoomAfterTheOctetsIsNotTheJdksToDecodeInto`, `WriteTextTest`).
- **The length is judged before any character, and a refusal states it in code points**, on every path, of text held
  as characters or as octets. Before a text is read its length is judged in its own units, UTF-16's or octets, so that
  an accepted text is never counted; a text refused is counted again in code points, by the scanner or where
  `java.util.Base64` refused it, before a reason is given (`ReasonTest.theLengthIsCountedInCodePointsOnEveryPath`,
  `InputAgreementTest`). Octets are counted by ltr8-unicode-units, each maximal subpart of an ill-formed sequence one;
  the JDK's UTF-8 decoder is not alike, since it writes one U+FFFD for the first two octets of an encoded surrogate
  (`OctetRangeTest`, `HubVectorsTest`'s `no-utf8`). The JDK takes text whose padding is missing, so it is handed a
  length that is not whole in the text's own units only by a format that allows missing padding, and then only a text
  whose last quantum has no `=` (`JdkBase64.decodes`, `MissingPaddingTest.everyShortTextReadsAsItsLastQuantumPadded`).
- **A read of a range reads nothing outside it.** A refused text is whole in characters and may not be in its own
  units, octets or UTF-16's, so a scanner that takes more than one unit at a time asks whether the last is there
  (`OctetRangeTest`, over octets that are no UTF-8).
- **A refusal holds nothing of the text, and is safe to log**, as every port's does: base64 is how keys and tokens
  travel. Its message states the reason, the index and the text's length or count, and quotes nothing; it has no cause,
  so the JDK's exception, whose message names a character of the text, is dropped
  (`RefusalHoldsNothingOfTheTextTest`, `ReasonTest.theMessageNamesTheEncodingTheIndexAndTheLength`).
- **Every method of `ReadRefusal` and `WriteRefusal` is required, and `BytesValue` has its one alone**: a default that
  threw would compile as a lambda and then throw at a text past the bound every format has. A refusal answers the
  exception to throw, and never a value, so a read answers only what it read (`PublicSurfaceTest`, `FormatSurfaceTest`,
  `CallerFunctionsTest.eachKindOfRefusalReachesItsOwnFunction`). A read's refusal is handed the very sequence the read
  was given (`FormatTest.aReadsRefusalIsHandedTheVerySequence`). A write's `syntax` is handed the caller's own `String`,
  and its `length` the format, the constraint and the figures and nothing of the value, and the library's own exceptions
  hold nothing of it (`FormatReads`, `FormatTest.aRefusalIsTheCallersOwnExceptionForEveryRead`,
  `RefusalHoldsNothingOfTheTextTest.noRefusedWriteHoldsTheOctetsOrTheText`, `FormatParseAllocationTest`).
- **A format's refusals are its builder's, and the value function is the read's**: `readValue` takes it, and no
  builder holds it; the destination array and offset are the call's. A format is immutable, and its builder may be
  changed after `build()` without changing it (`FormatSurfaceTest`,
  `CallerFunctionsTest.aFormatIsNotChangedByItsBuilderAfterward`, `CallerFunctionsTest.aFormatIsImmutableByConstruction`).
- **A `tryRead` form makes its value with the value function it is given and never calls a refusal**, which throws, and
  `isValid` and `isWritable` call none. A value function may not answer null: every read through it, `readValue` and
  `tryReadValue` alike, throws a `NullPointerException` whose message is `the value function answered null`. So an
  empty `tryReadValue` is always a refusal (`CallerFunctionsTest.tryReadValueMakesItsValueAndNeverCallsTheRefusal`,
  `isValidCallsNoRefusal`, `aValueFunctionThatAnswersNullMakesEveryReadThrow`, `HubVectorsTest`). Its refusal is
  told by identity, the sentinel `REFUSED`, so that a refusal makes no view of octets (`BytesParseAllocationTest`) and
  a text past the bound is read no further (`LengthBoundTest.aTextPastTheBoundIsNotReadToJudgeIt`).
- **A write appends what the same format reads back as the same value, and refuses where that read would refuse**:
  octets whose number an option refuses, the default bound among them, and a `String` the read refuses, with the
  read's reason and index. A refused write appends nothing (`FormatTest`, `FormatReads`, `LengthBoundTest`).
- **The JDK's decoder accepts exactly what the scanner accepts.** It is taken for speed alone, so a text it reads
  differently from the scanner is a defect, under `allowMissingPadding` too (`JdkPathTest`,
  `MissingPaddingTest.everyShortTextReadsAsItsLastQuantumPadded`).
- **A refusal's reason and index are the scanner's, whatever holds the text, and only a caller who asks for them pays
  for a second read.** The JDK names neither, so a text it refuses is read again by `Rfc4648.refusal`, from
  `BytesFormat.judged`, where the read is not a quiet one; `isValid` uses no JDK. No reason stands for the JDK's
  refusal. Where the scan admits a text the JDK refused, which no JDK is known to do, the scan's verdict stands and the
  text is read by it, so nothing but a typed refusal is thrown
  (`JdkPathTest.aTextTheScanAdmitsIsReadByItWhereTheJdkRefusesIt`). A text the JDK accepts is read once
  (`ReasonTest.theJdksRefusalIsScannedForItsReasonAndIndex`, `ReasonTest.theJdksRefusalCountsCodePointsForTheLength`,
  `ReasonTest.theLengthOfOctetsIsCountedInCodePoints`,
  `MissingPaddingTest.theReasonAndTheIndexDoNotTurnOnWhatHoldsTheText`,
  `MissingPaddingTest.onlyAParseReadsARefusedTextAgain`, `BytesParseAllocationTest`).
- **`allowMissingPadding` acts on the length alone**: in `Rfc4648.lengthRefuses`, in `Rfc4648.shortCount` and in the
  texts `JdkBase64.decodes`. The scanners read a short last quantum wherever the length admitted one, so a text of
  whole quanta is read the same with the option or without it, and off, a text is refused as RFC 4648's padded text
  is. `build()` refuses it for base32 and base16 (`MissingPaddingTest`, `InputAgreementTest`). It counts two `=` at
  most, so that a long run of them is read only where a refusal's count of code points reads the text
  (`MissingPaddingTest.aLongRunOfPaddingIsNotReadToCountIt`).
- **A refusal's reason and index are the contract**, the index into the caller's sequence, in its own units, never into
  a copy or a range (`ReasonTest`, `CharSequenceInputTest.aRangeIsReadAsTheTextItHoldsAndARefusalIndexesTheBuffer`).
- **Non-canonical trailing bits are read, and written canonical** (RFC 4648 §3.5 lets a decoder refuse them;
  `TextTest.nonCanonicalTrailingBitsAreReadAndWrittenCanonical`).
- **A character of a text is read by `Rfc4648.charAt`**, never by the sequence's own method, which is an interface call
  in a program that passes sequences of several types, and several times as slow for a `String` (`CharacterReadTest`,
  over the sources).
- **Every form over every kind of input agrees**: `String`, `StringBuilder`, any other `CharSequence`, a range, octets,
  and `readBytes`, `readValue`, `readString`, their `tryRead` forms, `isValid` and the read into the caller's array,
  with the option set and not
  (`InputAgreementTest`, `CharSequenceInputTest`, `MissingPaddingTest`).
- **The options are judged before the form, on the number of octets the text's size says it holds**, in the order
  minimum, maximum, exact length; `build()` refuses options that admit nothing (`ConfigurableParserTest`,
  `ConstraintEquivalenceTest`, `LengthBoundTest`). The number counts code points, as every bound of the library's own
  does, and is counted only for a text about to be refused: an accepted text is ASCII, so its own units tell it. A
  text an option refuses in its own units is refused with no more of it read, and no array is made (`LengthBoundTest`,
  `BytesParseAllocationTest`). A thrown refusal is not read for the options where the range of code points its units
  allow settles them, and is otherwise counted in one pass, never estimated in one and counted in another
  (`LengthBoundTest`).
- **Every read and every write has a bound**, 16 MiB of octets unless an option sets another, and 128 MiB at most,
  which `maxLengthCeiling()` answers and the builder checks against, from the one constant
  (`FormatTest.theCeilingIsTheLargestMaxLengthTheBuilderTakes`). The suite holds no text of either size, so this
  port's tests do (`LengthBoundTest`, and `MaximumLengthTest`, run by `maximumLength` with a heap of 1,536 MiB): each of
  the hub's three sizes in each encoding, through every read and write, with a refused write appending nothing and
  writing nothing into its array, and a text past the ceiling refused with the bound `maxLengthCeiling()` answers.
- **A read into the caller's array judges the options, the length and the room before it writes**: an array too
  short is an `IndexOutOfBoundsException` with nothing written (`CallerFunctionsTest`).
- **Every verdict and every text written is `LegacyBytesCodec`'s**, the test oracle of a length check, then
  `java.util.Base64`, a scan for base32 and `HexFormat`; it is never fixed. Where it refuses a text, the library's
  reason and index are the scan's, and the oracle's words are rebuilt from them exactly, the JDK's decoder's included
  (`EquivalenceTest`, `LegacyBytesCodec.words`).
- **The allocation figures the README states hold**, measured in the interpreter, each as a ceiling and zero as zero
  (`BytesParseAllocationTest` and `FormatParseAllocationTest`, run by `parseAllocation`): a figure guards against a
  regression, and a JDK that allocates less has made none. The value a call is measured against is built as the call
  builds it, so that what the JDK spends on it cancels. They are of one object layout, which `parseAllocation` sets,
  since JDK 27's default differs, and every call is measured from a stack made up to a fixed depth, since a refusal's
  stack trace grows with the runner's, which is not. A refusal's message is built without `String.format`, whose
  `Formatter` allocates differently on each JDK.
- **The public surface is exactly the settled one**, the module requiring `java.base` and `io.ltr8.unicode.units`
  alone, neither transitively (`PublicSurfaceTest`).
- **Every case of the hub's suite runs and passes, skipping none** (`HubVectorsTest`), held to its reason and index,
  or its constraint, count and bound, through every entry point and every write: the reader takes no allowance for a
  host's decoder. A failing case is a defect of the library or of the case, and either is a hub issue; neither the
  reader nor the case is bent to pass.

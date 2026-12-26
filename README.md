# ltr8-bytes

ltr8-bytes reads and writes the base encodings of [RFC 4648](https://www.rfc-editor.org/rfc/rfc4648): base64 (§4),
base64url (§5), base32 (§6) and base16 (§8). The value is the octets, a `byte[]`, and the library defines no type
for it; `BytesEncoding` names the four encodings and reads text to octets and octets to text, and `BytesParser` also
judges the number of octets against a length, a minimum and a maximum. Every host library decides padding, case,
whitespace and trailing bits differently, and `java.util.Base64` takes text whose padding is missing; this library
decides each once, as stated below, and refuses with a reason code and an index. A parser of base64 or base64url may
allow its padding to be left off, as RFC 9651 and RFC 7515 write it ([Padding left off](#padding-left-off)).

It is the Java port of the ltr8-bytes project, one library in several languages, whose hub is
[ltr8-io/ltr8-bytes](https://github.com/ltr8-io/ltr8-bytes). The documentation of the ltr8 libraries is published at
https://ltr8.io.

## Requirements

- Java 21 or later: the jar is compiled with `--release 21`.
- JPMS module `io.ltr8.bytes`, exporting `io.ltr8.bytes`.
- One runtime dependency, [ltr8-unicode-units](https://github.com/ltr8-io/ltr8-unicode-units)
  (`io.ltr8:ltr8-unicode-units` 1.0.0, module `io.ltr8.unicode.units`), which counts a refused text's code points,
  and none outside the ltr8 libraries.

The coordinates are `io.ltr8:ltr8-bytes:1.0.0`, on Maven Central:

```kotlin
implementation("io.ltr8:ltr8-bytes:1.0.0")
```

```xml
<dependency>
    <groupId>io.ltr8</groupId>
    <artifactId>ltr8-bytes</artifactId>
    <version>1.0.0</version>
</dependency>
```

## What it reads, and what it refuses

Every encoding reads its alphabet and nothing else: a space, a tab, a line break, a character beyond ASCII and a
character of another alphabet are refused, as RFC 4648 §3.3 requires where nothing says otherwise. The length of
every text, in code points, is a whole number of the encoding's quanta, and is judged before any character. The number
of octets is judged before both (see [The bound on the number of octets](#the-bound-on-the-number-of-octets)).

| Encoding | Alphabet | Quantum | Padding | Case |
|---|---|---|---|---|
| `BASE64` | `A`-`Z` `a`-`z` `0`-`9` `+` `/` | 4 | required: the last quantum is 4 characters, 3 and `=`, or 2 and `==` | as the alphabet |
| `BASE64URL` | `A`-`Z` `a`-`z` `0`-`9` `-` `_` | 4 | as base64 | as the alphabet |
| `BASE32` | `A`-`Z` `2`-`7` | 8 | required: the run of `=` that ends the text is 0, 1, 3, 4 or 6 long | upper case only |
| `BASE16` | `0`-`9` `A`-`F` `a`-`f` | 2 | none | either, mixed included; written in lower case |

A minor version may add an encoding; a caller that matches every encoding keeps a default arm.

- **Base64 and base64url** are judged from the left: a `=` that begins a quantum, or follows its first character, or
  follows its second without a second `=`, is refused, and so is any character after the padding. Each refuses the
  other's two characters (`+` `/` against `-` `_`).
- **Base32** is judged for its length, then for the run of `=` that ends it, then from the left, so a `=` before that
  run is a character outside the alphabet.
- **Non-canonical trailing bits are accepted** (RFC 4648 §3.5, where a decoder MAY refuse them): the bits of a final
  character beyond the last whole octet are ignored, so `TR==` reads as the one octet `TQ==` names, and `text` writes
  it back as `TQ==`. Base16 has no such bits.
- **Writing** pads always, writes base32 in upper case and base16 in lower case, and reads back to the same octets.

A refusal is a `BytesSyntaxException` with a reason and an index into the caller's sequence:

| Reason | What is wrong | Index |
|---|---|---|
| `LENGTH` | the length is not a whole number of quanta | -1 |
| `CHARACTER` | a character outside the alphabet where one of it belongs | that character |
| `PADDING` | padding that cannot end the text: in base64, misplaced within its quantum; in base32, a run of a length §6 has no quantum for | the quantum's first `=`; in base32 the run's first `=` |
| `TRAILING` | a character after the padding, in base64 and base64url | the first character after it |

`DECODER` is a member of the enum that no read gives: it is kept so that a caller's switch that names it still
compiles. A minor version may add a reason; a caller that matches every reason keeps a default arm. A new kind of
refusal, a new subclass of `BytesParserException`, is a change a caller sees: it breaks a switch over that base with no
`default`.

A base64 or base64url text of 24 characters or more held in a `String` or a `StringBuilder`, or of 64 or more held as
octets, is decoded by `java.util.Base64` (see [Speed](#speed)) once its length is judged and the options of its parser
admit its count of octets. The JDK names no reason and no index where it refuses, so a `parse` reads the text again
with this library's scan, and refuses it with the reason and the index the scan gives. A refusal is the same
whatever holds the text: a `String`, a `StringBuilder`, any other `CharSequence`, a range or octets. That second read
runs only where a caller asks for the reason and the index: a `tryParse` and an `isValid`, which answer neither, do
not run it, and a text the JDK accepts is read once. A character is a code point here: a text whose length in them is
wrong is refused for its length however many `char`s hold it.

**A refusal holds nothing of the text, and is safe to log**: base64 is how API keys, tokens and key material travel. Its
message states the reason, the index, and the text's length or count of octets, and quotes none of it. It has no cause:
`java.util.Base64`'s exception, whose message names a character of the text, is dropped. A caller that wants to show the
text it refused quotes it itself, with ltr8-unicode-units' `io.ltr8.unicode.units.Quote`. Refusals are not meant to be
serialized; no serialized form is kept between versions.

## Use

```java
byte[] digest = BytesEncoding.BASE16.parse("e3b0c44298fc1c149afbf4c8996fb924");  // BytesSyntaxException if not
Optional<byte[]> maybe = BytesEncoding.BASE64.tryParse(text);
boolean isOne = BytesEncoding.BASE64URL.isValid(buffer, from, to);              // a range of a larger CharSequence
String text = BytesEncoding.BASE32.text(octets);                                // "MZXW6YTBOI======" for "foobar"
```

A configured parser admits only some numbers of octets, and refuses the rest with a `BytesConstraintException`, which
names the option and the count. The count is known from the text's size and padding, so the refusal decodes nothing.

```java
BytesParser<byte[]> sha256 = BytesEncoding.BASE64.parser().length(32).build();
sha256.parse("47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=");             // 32 octets
sha256.tryParse("TWFu");                                                   // Optional.empty(): 3 octets
```

`BytesParser.BASE64`, `BASE64URL`, `BASE32` and `BASE16` are the parsers with no option set. A parser is immutable,
and safe to share between threads where its functions are, as the library's defaults are. The options are judged in
the order `MIN_LENGTH`, `MAX_LENGTH`, `LENGTH`, and `build()` refuses options that admit nothing: a minimum above the
maximum, set or not, and a length outside them. It refuses a negative option and one above 134,217,728 too.

### Padding left off

RFC 4648 §3.2 requires the padding "unless the specification referring to this document explicitly states
otherwise". RFC 9651's Byte Sequence and RFC 7515's base64url, which JWS and JWT write, state otherwise. A parser of
base64 or base64url built with `allowMissingPadding(true)` reads a last quantum short of its padding as the padded
quantum it stands for: two characters and one `=` or none, or three and none.

```java
BytesParser<byte[]> jws = BytesEncoding.BASE64URL.parser().allowMissingPadding(true).build();
jws.parse("eyJhbGciOiJIUzI1NiJ9");                  // {"alg":"HS256"}, padded or not
jws.parse("TQ");                                    // the octet 4d, as TQ== is
String field = ":eyJhbGciOiJIUzI1NiJ9:";
byte[] octets = new byte[jws.count(field, 1, field.length() - 1)];  // 15, counted under the option
jws.parse(field, 1, field.length() - 1, octets, 0);
```

| Text | Without the option | With it |
|---|---|---|
| `TWE` | `LENGTH` | `4d61`, as `TWE=`, and written `TWE=` |
| `TQ`, `TQ=` | `LENGTH` | `4d`, as `TQ==` |
| `T`, `TWFuT` | `LENGTH` | `LENGTH`: a quantum of one character holds no octet |
| `TWFuT=` | `LENGTH` | `PADDING` at 5, the `=` after the quantum's first character |
| `TQ===`, `TWE==` | `LENGTH` | `TRAILING` at 4, the first `=` too many |

The option is off unless it is set, and off is RFC 4648's reading: a parser without it refuses a text the option
would admit as `BytesEncoding` refuses it, for the same reason at the same index. A text of whole quanta is read the
same with it or without it. Under it, the length is judged first, and refuses a text of 4n + 1 characters that ends
in no `=`; a text that ends in `=` is then judged from the left as without the option, where a `=` that ends the text
after two characters of a quantum stands for `==`. The length options count the octets as without it, from the text's
code points less the `=` that end it, up to two. `count` of a parser counts under its option, where
`BytesEncoding.count` counts RFC 4648's padded text alone. Writing pads always. `build()` refuses the option set for
base32 or base16.

### The bound on the number of octets

Every read refuses a text of more octets than a bound, before it judges the text's form or makes an array. The bound
protects the memory and the time of a program that reads text it did not write. It is this library's own: RFC 4648
bounds no text.

| Option | Not set | Set | Refuses |
|---|---|---|---|
| `maxLength` | 16 MiB, 16,777,216 octets; none where `length` is set | 0 to 128 MiB, 134,217,728 | more octets |
| `minLength` | none | 0 to 128 MiB, and above 16 MiB only with a `maxLength` beside it | fewer octets |
| `length` | none | 0 to 128 MiB | any other number of octets |

16 MiB of octets is 22,369,624 characters of base64 and 33,554,432 of base16. A caller that reads more sets
`maxLength`, up to 128 MiB, or `length` where the size is known:

```java
BytesParser<byte[]> upload = BytesEncoding.BASE64.parser().maxLength(64 << 20).build();   // up to 64 MiB
byte[] octets = upload.parse(text);
```

A text of more than 128 MiB of octets is a stream's, and no parser here reads it. Writing is not bounded.

**It is told from a malformed text by its type.** A text too long is refused with a `BytesConstraintException` whose
`constraint()` is `MAX_LENGTH`, whatever else is wrong with it, and a text not of the encoding with a
`BytesSyntaxException`. `tryParse` and `isValid` answer the same for both. A caller that must tell them apart uses
`parse`, or a parser built with a `BytesRefusal`, whose `constraint` is called for the one and `syntax` for the
other.

Both are a `BytesParserException`, a sealed class that permits these two alone, so one `catch` takes either, and a switch
over it needs no `default`. It extends `IllegalArgumentException`, which a caller may catch instead.

```java
try {
    octets = parser.parse(text);
} catch (BytesParserException refused) {
    String why = switch (refused) {
        case BytesSyntaxException e -> "not " + parser.encoding() + ": " + e.reason();
        case BytesConstraintException e -> e.count() + " octets, refused by " + e.constraint() + " " + e.bound();
    };
}
```

A minor version may add a constraint; a caller that matches every constraint keeps a default arm. A new kind of
refusal, a new subclass of `BytesParserException`, is a change a caller sees: it breaks a switch over that base with no
`default`.

**The number is counted from the text's code points**: its code points, less the `=` that end it, up to two in
base64 and base64url and six in base32, are so many characters of 6, 5 or 4 bits, and the whole octets they hold are
counted. A lone surrogate is one code point, and octets that are no UTF-8 count one for each maximal subpart. For a
text of the encoding, which is ASCII, it is the number of octets read. For any other it says only which refusal comes
first:
`TW$=` counts two, so a `length` of 2 refuses its `$` and a `length` of 3 refuses its count. `exception.count()` is
that number, and `exception.bound()` the value of the option that refused it, so that a caller reads both
without the message. A `MAX_LENGTH` refusal whose bound is 134,217,728 is one no option can move.

An accepted text is not read for this: it is ASCII, so its length is its code points. `tryParse` and `isValid` refuse
a text past the bound from its length and its last characters. A `parse` refuses it as soon, and then reads through it
once, octets as well, for the number it reports, and copies none of it. A text refused for its form is not read for
the options where its length in its own units settles them: n units hold n code points at most, and n UTF-16 units n/2
at least, n octets n/4. Any other is counted once, and where no option refuses it, it holds no more code points than
the options admit, m of them, so the count reads at most 4m octets of it, or 2m UTF-16 units.

### A format, which reads and writes

`BytesFormat` reads text and writes it under one set of options, the parser's, on one immutable object made by its
builder. Its encoding is an option, `BASE64` until given, and `BytesFormat.STANDARD` is base64 with no option set.
Each read is named for what it answers, and the caller's value function is given at the read, not on the builder:

```java
BytesFormat sha256 = BytesFormat.builder().length(32).build();
byte[] digest = sha256.readBytes("47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=");
String kept = sha256.readString(text);                       // judged by every option, and answered as given
Key key = sha256.readValue(text, (octets, from, to) -> new Key(octets));
int end = sha256.read(destination, offset, in, from, to);    // into the caller's array: the index after the octets
Optional<byte[]> maybe = sha256.tryReadBytes(text);          // empty in place of a refusal; tryReadValue, tryRead too
boolean valid = sha256.isValid(text);

StringBuilder out = new StringBuilder();
sha256.write(out, digest);                                   // 44 characters, padded
sha256.write(out, digest, 0, 32);                            // the array and the range a value function is handed
sha256.write(out, kept);                                     // a String, appended as given where readString reads it
int written = sha256.write(buffer, offset, digest, 0, 32);   // into the caller's array: the index after the text
```

A write appends the text that the same format's read gives back as the same octets, and refuses where that read would
refuse its text: octets whose number an option refuses, the 16 MiB bound among them, and a `String` the read refuses.
A refused write appends nothing. `violation(octets)` says what a write of them would be refused for. A write chooses
one spelling where a read admits several: it pads always, under `allowMissingPadding` too, writes base32 in upper case
and base16 in lower case, writes the bits after the last octet as zero, and breaks no line. `readString` and the write
of a `String` keep the spelling the text was given in.

A refused read throws what the format's `ReadRefusal` answers, and a refused write what its `WriteRefusal` answers.
Each is given on the builder, `readRefusal` and `writeRefusal`, and answers the exception to throw, never a value: the
library's own exceptions, `ReadRefusal.throwing()` and `WriteRefusal.throwing()`, until another is given. A read's
refusal is handed what a parser's `BytesRefusal` is, and a write's the constraint and the count, or the `String` it
refused with the reason and the index. `tryRead` and `isValid` call neither, and make no exception.

### What a parse answers

A parser's builder binds what its parses answer, once: `reading(value, refusal)` takes a `BytesValue`, which makes
the value of the octets a parse admits, and a `BytesRefusal`, which answers a refusal in place of throwing. A parser
built without it answers the octets (`BytesValue.octets()`) and throws (`BytesRefusal.throwing()`), and is a
`BytesParser<byte[]>`; one built with it is a `BytesParser<T>` of the value the two answer. `reading` makes a new
builder, of the options set so far, and leaves the one it is called on as it was.

The refusal is handed the reason and index (`syntax`), or the constraint, count and bound (`constraint`). Each is
required, since every parser has a bound. `decoder` is required too, and no read calls it: it is kept so that a refusal
written against it still compiles. `BytesRefusal.of` takes one function for `syntax` and one for `constraint`, and
answers `decoder` with the first, of `DECODER` at -1. What either function returns is the parse's result, so a refusal
answers a value the caller reads as refused, or throws the caller's own exception: one exception, not the library's and
then the caller's.

A parser that validates, and says why where it refuses, answers a held `Boolean`; what each of its parses allocates
is in [What a parse allocates](#what-a-parse-allocates). Its refusal writes one `Why`, so the parser belongs to one
thread:

```java
final class Why { Enum<?> code; long at; }                   // the caller's, kept by the refusal
Why why = new Why();
BytesParser<Boolean> digests = BytesEncoding.BASE64.parser().length(32).reading(
        (octets, from, to) -> Boolean.TRUE,
        BytesRefusal.of(
                (text, from, to, encoding, reason, index) -> {   // not of the encoding
                    why.code = reason;
                    why.at = index;
                    return Boolean.FALSE;
                },
                (text, from, to, constraint, count, bound) -> {  // a number of octets the options refuse
                    why.code = constraint;
                    why.at = bound;
                    return Boolean.FALSE;
                }))
        .build();
```

`parse` answers through the two functions. `tryParse` makes its value with the value function and answers a refusal
empty itself, never calling the refusal, and a value function that returns null makes it empty, where `parse`
returns that null. `isValid` and `violation` call neither. The value function is called once a parse, after the
options and the text are judged, and never for a text refused.

### Into the caller's array, and from octets

A serializer holds encoded text as ASCII octets in a buffer of its own, and writes octets into one. Every read also
takes a range of a `byte[]`, read in place. It gives the verdict of the same text as characters, and the reason, since
the length is counted in the characters UTF-8 decodes the octets to. Octets that are no UTF-8 are counted as
ltr8-unicode-units counts them, each maximal subpart of an ill-formed sequence (Unicode §3.9) one character, the one
U+FFFD a decoder puts in its place: the octet BF alone is one character, and `E2 82`, a character cut short, is one.
An index counts octets. It is the same as in characters, but for base32's `PADDING` after a character beyond ASCII.
Both sides take the caller's array at an offset, its length known first:

```java
int count = BytesEncoding.BASE64.count(in, from, to);              // -1 where the length already refuses it
sha256.parse(in, from, to, octets, at);                            // the octets at [at, at + count): octets itself
boolean read = digests.parse(in, from, to, octets, at);            // false where refused, and why says why
int length = (int) BytesEncoding.BASE64.textLength(octets.length); // 44 for 32 octets
int written = BytesEncoding.BASE64.writeText(octets, 0, octets.length, out, offset);  // offset + length
```

A parse into the caller's array is a parser's: the array and the offset are given at each call, and the value function
is handed that array and the range written, `[offset, offset + count)`. With no `reading`, the parse answers the array
it was given. It judges the options, then the text's length, then the room in the array, and only then writes: an
array too short is an `IndexOutOfBoundsException` before anything is written, and a text refused after that may leave
some octets written. Every other parse hands the value function a new array of exactly the octets, from 0. Over
octets, a refusal is handed them as a `CharSequence` whose every character is the octet of its value, made only for
it.

Every array a parse makes is new and the caller's: a later parse never returns it again. A parse into the caller's
array answers what the value function makes of it, which with no `reading` is that array itself. No array given is
kept, and an array given to be written into is written from the offset given and no further than what is written.

## What a parse allocates

Bytes allocated per call, for the 32 octets of a SHA-256 digest: 44 characters of base64 or base64url, 56 of base32,
64 of base16. **Beyond the value** is what a successful call allocates and drops: its bytes less those of
`new byte[32]` (48). A `tryParse`'s `Optional` (16 bytes) is counted beyond the value. For a form that returns a
`boolean`, the figure is everything it allocates. A thrown refusal is the exception, its message and its stack trace,
most of it the stack trace, which grows with the caller's stack, as does that of the JDK's exception a `tryParse`
catches: these were measured with the call made from a frame 200 deep. The figures are the same in every encoding
but where the row says otherwise. The validating parser is the one [What a parse answers](#what-a-parse-answers)
builds: its value is a held `Boolean`, so the array a parse of its own reads into is beyond the value, and a parser
built with `reading` allocates nothing for its functions at a call.

A text that `java.util.Base64` decodes, base64 or base64url of 24 characters or more held in a `String` or a
`StringBuilder`, is copied to octets for it, because it reads octets and not characters: a whole `String` once
(`getBytes`), a range of one or a `StringBuilder` twice (a `String` of the range, then its octets). The copy grows
with the text and is dropped when the call returns, and a refusal adds the JDK's exception, which a `tryParse`
catches. Octets it decodes, 64 characters or more, are read in place, but the JDK reads all of an array only: a range
is decoded through two `ByteBuffer`s into an array of the JDK's, which a `parse` returns and a parse into the
caller's array copies across. Any other text is decoded straight into the caller's array only where its octets are
all of that array. With an offset, or room after the octets, it too is decoded into an array of the JDK's and copied
across: the JDK writes from index 0, and may write over the room after the octets. Every other text is read in place,
by index, so a whole text, a range `[from, to)`, any other `CharSequence` and octets cost the same; `isValid` always
reads in place. Each is measured.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| `BytesEncoding.parse`: base32, base16, and any text read in place | `byte[]` (48) | 0 | 4,992 for a character, 4,960 for the length | |
| the same, base64 and base64url, a whole `String` | `byte[]` (48) | 64: the copy (1,384 for 1,024 octets) | 10,200 for a character (base64url 8 more): the copy, the JDK's exception and the library's, whose reason and index a second read of the text finds, which allocates nothing (12,520 for 1,024 octets, either encoding); 4,960 for the length (base64url 8 more) | |
| the same, a range of a `String`, or a `StringBuilder` | `byte[]` (48) | 152: the range as a `String`, and its copy (2,792 for 1,024 octets) | 10,288 for a character (base64url 8 more): as above, and the `String` of the range | |
| `BytesEncoding.tryParse`: base32, base16, and any text read in place | `Optional<byte[]>` | 16: the `Optional` | | 0 for the length; 48 for a character: the array, sized before the scan finds it |
| the same, base64 and base64url, a whole `String` | `Optional<byte[]>` | 80: the copy and the `Optional` (1,400 for 1,024 octets) | | 0 for the length; 5,256 for a character: the copy and the JDK's exception, caught, and the text is not read again (7,568 for 1,024 octets) |
| the same, a range of a `String` | `Optional<byte[]>` | 168 | | |
| `BytesEncoding.isValid` | `boolean` | 0 | | 0 |
| `BytesParser.BASE64.parse` and the other three | `byte[]` (48) | as `BytesEncoding.parse` | as `BytesEncoding.parse` | |
| the same, `.tryParse` | `Optional<byte[]>` | as `BytesEncoding.tryParse` | | as `BytesEncoding.tryParse` |
| the same, `.isValid` | `boolean` | 0 | | 0 |
| `length(16)` parser, `.parse` of 32 octets | | | 5,032 | |
| the same parser, `.tryParse` and `.isValid` | | | | 0: the count is refused before anything is copied or made |
| the same parser, `.violation` | `Optional<Constraint>` | | | 0: one `Optional` held for each constraint |
| `BytesEncoding.text`, base64, base64url and base32 | `String` (88 base64, 96 base32) | base64: 0 beyond the JDK encoder's own `String`, but for part of an array, which it copies (48 for 30 of 32 octets); base32: the array it is built in, which `String` copies (72) | | |
| the same, base16 | `String` (104) | 0: `HexFormat` builds the `String` on the array it writes | | |
| `count`, of characters or of octets | `int` | 0 | | |
| a parser's `parse` into the caller's array: base32, base16, and any text read in place | `destination`, or the validating parser's `Boolean` | 0 | 4,944 for a character | 0, the validating parser |
| the same, base64 and base64url, a whole `String`, into an array its octets fill | as above | 64: the copy | 10,152 for a character (base64url 8 more) | 5,208: the copy and the JDK's exception |
| the same, into an array with room after the octets, or from an offset | as above | 112: the copy and the JDK's array (2,424 for 1,024 octets) | | 5,256 |
| the same, a range of a `String` into the array from offset 3 | as above | 200: the range, its copy and the JDK's array | | |
| the same, a `StringBuilder` into an array its octets fill | as above | 152 | | |
| the `length(16)` parser, validating, into the caller's array | | | | 0 |
| the validating parser's `parse`, whole or ranged: base32, base16, and any text read in place | `Boolean`, held | 48 | | 0 for the length; 48 for a character |
| the same, base64 and base64url, a whole `String` | `Boolean`, held | 112 (200 for a range) | | 5,256 for a character |
| the same, `.tryParse` | `Optional<Boolean>` | 64 (128 for base64 and base64url) | | 48 for a character (5,256 for base64 and base64url) |
| the same, `.isValid` | `boolean` | 0 | | |
| `parse(byte[], from, to)`, whole or ranged, below 64 characters | `byte[]` (48) | 0 | 5,008 for a character (base64url 8 more) | |
| the same, octets the JDK decodes: 1,024, whole | `byte[]` (1,040) | 0 | 11,152 for a character at the end | |
| the same, ranged | `byte[]` (1,040) | 112: the JDK's two `ByteBuffer`s; the array they wrap is the value | 11,208 for a character at the end | |
| `tryParse(byte[], from, to)` | `Optional<byte[]>` | 16 | | 0 for the length; 48 for a character; of 1,024 octets the JDK decodes, 6,184 for a character at the end, 6,240 ranged |
| `isValid(byte[], from, to)` | `boolean` | 0 | | 0 |
| a parser that allows missing padding, `.parse` of a whole `String` with its `=` left off, which the JDK decodes | `byte[]` (48) | 64: the copy, as of the padded text | | |
| the same, `.tryParse`, and `.isValid` | `Optional<byte[]>`, `boolean` | 80, and 0 | | 5,256 for a character, and 0 |
| the same, `.parse` into an array the octets fill | as above | 64 | | |
| the same, `.parse` of a text with one `=` of two, which the JDK refuses and the library scans | `byte[]` (47 for 31 octets) | 0 | | |
| the same, `.count` | `int` | 0 | | |
| the validating parser's `parse(byte[], from, to)`, of 1,024 octets the JDK decodes | `Boolean`, held | | | 6,200 for a character at the end, 6,256 ranged |
| a parser's `parse(byte[], ...)` into the caller's array, below 64 characters | `destination`, or the validating parser's `Boolean` | 0 | | 16: the `CharSequence` the refusal is handed |
| the same, octets the JDK decodes: 1,024, whole, into an array they fill | as above | 0 | | 5,160 for a character: the JDK's exception and the `CharSequence` |
| the same, into an array with room after the octets, or from an offset | as above | 1,040: the JDK's array | | |
| the same, ranged | as above | 1,152: the JDK's array and its two `ByteBuffer`s | | 6,256 for a character at the end |
| `writeText`: base32, base16, base64 of fewer than 24 octets, and all of an array written from index 0 | the end | 0 | | |
| the same, base64 and base64url of part of an array or from an offset | the end | 168 for 30 octets, 1,496 for 1,024: the JDK's array and its two `ByteBuffer`s | | |

Measured **in the interpreter** (`-Xint`), with compressed oops and class pointers and without compact object
headers, the same on JDK 21 to 26 (and on 27, where `parseAllocation` turns compact headers off). The interpreter
allocates exactly what the bytecode does, the same on every run; compiled code only allocates less. So each figure is
the most a call allocates. A refusal that is thrown, or that the JDK throws and the library catches, is measured with
its caller 200 frames deep, since its stack trace grows with the stack.

`BytesParseAllocationTest` asserts every figure as a ceiling, and a figure of zero as zero: a call fails it only by
allocating more, since a figure guards against a regression and a JDK that allocates less has made none.
`./gradlew parseAllocation` runs it, and `test` runs it.

## Speed

`java.util.Base64`'s decoder and encoder are compiled by HotSpot to vector instructions, so each entry point takes
the JDK where it is faster, and this library's own scanner and writer elsewhere:

- **`parse` and `tryParse` of base64 and base64url**: the length is judged here, which is where the JDK is lenient (it
  takes text with its padding left off), and then a `String` or a `StringBuilder` of 24 characters or more, or octets of
  64 or more, are decoded by the JDK, which accepts exactly what the scanner does. Below those lengths the copy the JDK
  needs costs what it saves, and any other `CharSequence` would be copied one `charAt` at a time, which costs what the
  scan does; those are scanned. The JDK names no reason and no index where it refuses, so a `parse` of a text it refuses
  reads the text again with the scanner, and a `tryParse` answers empty without that read (see the table of refusals
  below). Under `allowMissingPadding` the JDK is handed a text whose last quantum is short and has no `=`, which it
  reads as the scanner does; one that ends in one `=` of two, which it refuses, is scanned. A `parse` returns the array
  the JDK decodes into; a parse into the caller's array is decoded into it where the octets are all of it, unless the
  text is a range of octets, and is otherwise copied across, so an array of exactly `count` octets is the fastest to
  give. With room after the octets, a whole `String` of 24 to 44 characters is slower than its scan would be.
- **`isValid`** always scans: it builds no array and no exception, so it allocates nothing. Octets are scanned a
  quantum at a time.
- **Base32 and base16 are always scanned**: the JDK has no base32, and `HexFormat.parseHex` is a `charAt` loop like
  the scanner, no faster, which copies a range before reading it and names no index.
- **`text`**: base64 and base64url by the JDK's encoder, base16 by `HexFormat`, base32 by this library.
- **`writeText`**: base64 and base64url of 24 octets or more by the JDK's encoder, into the caller's array where it
  is all of an array written from index 0, and otherwise copied across; fewer octets, base32 and base16 by this
  library, since `HexFormat` writes into no array of octets.

There is no form that appends to a `StringBuilder`: one character at a time it is slower than
`builder.append(encoding.text(octets, from, to))` at every length measured, from 256 octets by eight times or more for
base64, and `HexFormat.formatHex` builds a `String` to append too.

Throughput in MB/s of octets, median of 14 timed runs over two JVMs (interquartile range in brackets), JDK 25.0.2,
Apple M3 Max, JIT warmed. The caller's array is written from offset 3 unless the row says otherwise, and a range is
read from within a larger `String` or array:

| | 16 octets | 256 | 4 KiB | 64 KiB |
|---|---|---|---|---|
| `BASE64.parse`, `String` | 380 (370-454) | 3,882 (3,726-4,059) | 6,281 (6,178-6,477) | 7,408 (7,379-7,443) |
| `BASE64.parse`, a range of a `String` | 748 | 3,750 | 4,984 | 6,154 |
| `BASE64.parse`, `StringBuilder` | 732 | 3,408 | 4,982 | 6,154 |
| `BASE64.parse`, `CharBuffer` (scanned) | 666 | 980 | 964 | 778 |
| `BASE64.tryParse`, `String` | 443 | 3,854 | 6,421 | 7,485 |
| `BASE64.isValid`, `String` | 1,138 | 1,707 | 2,156 | 2,157 |
| `BASE16.parse`, `String` | 845 | 1,352 | 1,784 | 1,984 |
| `BASE32.parse`, `String` | 578 | 706 | 721 | 748 |
| `BASE64.parse` into an array the octets fill, `String` | 918 | 4,673 | 7,291 | 7,853 |
| the same, into an array with room after them, from index 0 | 383 | 3,793 | 5,989 | 6,520 |
| the same, a range of a `String` | 518 | 3,292 | 4,685 | 5,386 |
| `BASE64.parse` into an array the octets fill, octets | 1,499 | 5,272 | 9,640 | 10,265 |
| the same, into an array with room after them, from index 0 | 1,498 | 4,404 | 7,489 | 7,885 |
| the same, a range of octets | 1,170 | 4,030 | 6,892 | 7,948 |
| `BASE64.parse`, a range of octets | 972 | 4,488 | 6,756 | 9,526 |
| `BASE64.isValid`, a range of octets | 1,548 | 3,402 | 4,004 | 4,024 |
| `BASE16.parse` into the caller's array, a range of octets | 1,048 | 1,536 | 2,228 | 2,156 |
| `BASE32.parse` into the caller's array, a range of octets | 616 | 747 | 730 | 753 |
| `BASE64.text` | 1,210 | 6,438 | 7,792 | 10,450 |
| `BASE16.text` | 1,464 | 3,284 | 3,900 | 3,924 |
| `BASE32.text` | 318 | 472 | 553 | 552 |
| `BASE64.writeText`, all of an array from index 0 | 1,285 | 10,414 | 17,599 | 19,545 |
| the same, from offset 3 | 1,280 | 7,538 | 10,196 | 11,392 |
| `BASE16.writeText` / `BASE32.writeText` | 1,288 / 420 | 1,738 / 500 | 2,204 / 546 | 2,147 / 522 |
| the JDK: `Base64.getDecoder().decode(String)` | 432 | 4,022 | 6,130 | 7,410 |
| the JDK: `decode(byte[], byte[])` | 1,324 | 5,464 | 9,422 | 10,557 |
| the JDK: `Base64.getEncoder().encode(byte[], byte[])` | 1,774 | 10,533 | 17,552 | 19,810 |
| the JDK: `HexFormat.of().formatHex(byte[])` | 758 | 2,634 | 2,802 | 3,280 |

At 16 octets (24 characters) the figures move by a third between JVMs.

A refused text costs a `parse` a second read, where the JDK refused it, and costs `tryParse` and `isValid` nothing
more. Microseconds a call for base64 of 64 KiB and of 12 MiB, the `$` that refuses it six characters before its end
or as its first. Each call was measured in a JVM of its own, so that no other holder shaped what the JIT compiled:
2 s of warm-up, then the median of 9 runs of 250 ms, in two JVMs, JDK 25.0.2, Apple M3 Max. The text accepted is
there to compare:

| | 64 KiB, `String` | `StringBuilder` | octets | 12 MiB, `String` | `StringBuilder` | octets |
|---|---|---|---|---|---|---|
| `parse`, accepted | 9.2-9.7 | 11.5-11.7 | 7.0-7.1 | 8,172-8,315 | 8,519-8,722 | 7,432-7,706 |
| `parse`, refused at the end | 40-42 | 42-43 | 39-40 | 17,719-18,153 | 18,306-18,508 | 17,873-18,608 |
| `parse`, refused at the start | 3.3-3.4 | 6.2 | 3.2-3.5 | 376-396 | 809-845 | 399-413 |
| `tryParse`, refused at the end | 9.9-10.1 | 12.0 | 7.5 | 7,194-7,370 | 7,799-8,038 | 6,784-7,076 |
| `isValid`, refused at the end | 29.7-30.1 | 29.5-29.8 | 16.3-16.4 | 10,182-10,375 | 10,230-10,574 | 4,416-4,577 |

A `parse` refused at the end costs about 31 µs more for 64 KiB, and about 10 ms more for 12 MiB, than the JDK's
refusal alone: about one more read of the text, by the scan an `isValid` makes. A parser that allows missing padding
reads an unpadded text the JDK decodes at the speed of the padded one (9.4 µs at 64 KiB, 8,076-8,503 µs at 12 MiB).

## Building

```
scripts/fetch-suite.sh           # fetches the project's conformance suite, which the tests read
./gradlew build                  # compiles, generates the Javadoc and runs the tests
./gradlew publishToMavenLocal    # installs io.ltr8:ltr8-bytes:1.0.1-SNAPSHOT in ~/.m2
```

The build compiles for Java 21 on whichever JDK runs it, 21 or later, and the tests run on that JDK. To test on
another, run the build with `JAVA_HOME` set to it.

The tests include the project's conformance suite, which `scripts/fetch-suite.sh` copies into `.suite/` at the hub
commit the file `SUITE_PIN` names: from a clone of the hub beside this repository, `../ltr8-bytes`, when it holds that
commit, and otherwise from GitHub. Without it the tests fail, saying to run the script.

## Issues and contributions

Every port of the project answers the same questions, and the ports agree on a version's `MAJOR.MINOR`, which means the
same answers in each, but for the
[differences the hub lists](https://github.com/ltr8-io/ltr8-bytes/blob/main/docs/differences.md). The patch is each
port's own: a fix to that port alone, which changes no answer the suite asks for and moves no other port's number. The
hub keeps the project's conformance suite, texts and the answers every port must give, and this library passes every
case of it at the hub commit its file `SUITE_PIN` names. The suite at version `MAJOR.MINOR` is the hub at the tag
`vMAJOR.MINOR.0`.

A problem with this library, or with the project, is reported at the hub's
[issues](https://github.com/ltr8-io/ltr8-bytes/issues), whichever port it concerns. Pull requests are not accepted
here: the ports must answer alike, so a change is made by the project across every port at once, from an issue at the
hub, which a pull request to one port cannot do. The hub's
[CONTRIBUTING.md](https://github.com/ltr8-io/ltr8-bytes/blob/main/CONTRIBUTING.md) gives the policy in full.

## Origin

ltr8-bytes is written for [TSON](https://tson.io) (Typed Schema Object Notation), whose values include octets. It
knows nothing of TSON and is useful without it.

## Licence

Copyright (c) 2026, [Litterat Pty Ltd](https://litterat.io).

Apache License 2.0; see [LICENSE](LICENSE).

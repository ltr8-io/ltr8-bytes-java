# ltr8-bytes

ltr8-bytes reads and writes the base encodings of [RFC 4648](https://www.rfc-editor.org/rfc/rfc4648): base64 (§4),
base64url (§5), base32 (§6) and base16 (§8). The value is the octets, a `byte[]`, and the library defines no type
for it. `BytesEncoding` names the four encodings, and `BytesFormat` reads text to octets and writes octets to text,
under its options: the encoding, and a length, a minimum and a maximum for the number of octets. Every host library
decides padding, case, whitespace and trailing bits differently, and `java.util.Base64` takes text whose padding is
missing; this library decides each once, as stated below, and refuses with a reason code and an index. A format of
base64 or base64url may allow its padding to be left off, as RFC 9651 and RFC 7515 write it
([Padding left off](#padding-left-off)).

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
  character beyond the last whole octet are ignored, so `TR==` reads as the one octet `TQ==` names, and a write gives
  it back as `TQ==`. Base16 has no such bits.
- **Writing** pads always, writes base32 in upper case and base16 in lower case, and reads back to the same octets
  ([A write](#a-write)).

A refusal is a `BytesSyntaxException` with a reason and an index into the caller's sequence:

| Reason | What is wrong | Index |
|---|---|---|
| `LENGTH` | the length is not a whole number of quanta | -1 |
| `CHARACTER` | a character outside the alphabet where one of it belongs | that character |
| `PADDING` | padding that cannot end the text: in base64, misplaced within its quantum; in base32, a run of a length §6 has no quantum for | the quantum's first `=`; in base32 the run's first `=` |
| `TRAILING` | a character after the padding, in base64 and base64url | the first character after it |

A minor version may add a reason; a caller that matches every reason keeps a default arm. A new kind of
refusal, a new subclass of `BytesParserException`, is a change a caller sees: it breaks a switch over that base with no
`default`.

A base64 or base64url text of 24 characters or more held in a `String` or a `StringBuilder`, or of 64 or more held as
octets, is decoded by `java.util.Base64` (see [Speed](#speed)) once its length is judged and the options of its format
admit its count of octets. The JDK names no reason and no index where it refuses, so a read that refuses reads the text
again with this library's scan, and refuses it with the reason and the index the scan gives. A refusal is the same
whatever holds the text: a `String`, a `StringBuilder`, any other `CharSequence`, a range or octets. That second read
runs only where a caller asks for the reason and the index: the `tryRead` forms and `isValid`, which answer neither, do
not run it, and a text the JDK accepts is read once. A character is a code point here: a text whose length in them is
wrong is refused for its length however many `char`s hold it.

**A refusal holds nothing of the text, and is safe to log**: base64 is how API keys, tokens and key material travel. Its
message states the reason, the index, and the text's length or count of octets, and quotes none of it. It has no cause:
`java.util.Base64`'s exception, whose message names a character of the text, is dropped. A caller that wants to show the
text it refused quotes it itself, with ltr8-unicode-units' `io.ltr8.unicode.units.Quote`. Refusals are not meant to be
serialized; no serialized form is kept between versions.

## Use

A `BytesFormat` is made by its builder, and is immutable. Its encoding is an option, `BASE64` until given, and
`BytesFormat.STANDARD` is base64 with no option set.

```java
BytesFormat hex = BytesFormat.builder().encoding(BytesEncoding.BASE16).build();
byte[] digest = hex.readBytes("e3b0c44298fc1c149afbf4c8996fb924");          // BytesSyntaxException if not
Optional<byte[]> maybe = BytesFormat.STANDARD.tryReadBytes(text);             // empty in place of a refusal
boolean isOne = BytesFormat.STANDARD.isValid(buffer, from, to);               // a range of a larger CharSequence

StringBuilder out = new StringBuilder();
BytesFormat.builder().encoding(BytesEncoding.BASE32).build().write(out, octets);  // "MZXW6YTBOI======" for "foobar"
```

A format with a length option admits only some numbers of octets, and refuses the rest with a
`BytesConstraintException`, which names the option and the count. The count is known from the text's size and
padding, so the refusal decodes nothing.

```java
BytesFormat sha256 = BytesFormat.builder().length(32).build();
sha256.readBytes("47DEQpj8HBSa+/TImW+5JCeuQeRkm5NMpJWZG3hSuFU=");          // 32 octets
sha256.tryReadBytes("TWFu");                                               // Optional.empty(): 3 octets
```

A format is safe to share between threads where its refusals are, as the library's are. The options are judged in the
order `MIN_LENGTH`, `MAX_LENGTH`, `LENGTH`, and `build()` refuses options that admit nothing: a minimum above the
maximum, set or not, and a length outside them. It refuses a negative option and one above 134,217,728 too.

Each read is named for what it answers, and each takes a whole `CharSequence`, a range of one, and a range of a
`byte[]` of ASCII:

```java
byte[] digest = sha256.readBytes(text);                      // a new array of the octets
String kept = sha256.readString(text);                       // judged by every option, and answered as given
Key key = sha256.readValue(text, (array, start, stop) -> new Key(array));
int end = sha256.read(destination, offset, in, from, to);    // into the caller's array: the index after the octets
Optional<byte[]> maybe = sha256.tryReadBytes(text);          // tryReadString, tryReadValue, and tryRead's OptionalInt
boolean valid = sha256.isValid(text);
```

### A write

```java
StringBuilder out = new StringBuilder();
sha256.write(out, digest);                                   // 44 characters, padded
sha256.write(out, digest, 0, 32);                            // the array and the range a value function is handed
sha256.write(out, kept);                                     // a String, appended as given where readString reads it
int written = sha256.write(buffer, offset, digest, 0, 32);   // into the caller's array: the index after the text
```

A write appends the text that the same format's read gives back as the same octets, and refuses where that read would
refuse its text: octets whose number an option refuses, the 16 MiB bound among them, and a `String` the read refuses. A
refused write appends nothing. `isWritable(octets)` and `isWritable(text)` say whether a write would succeed, calling no
refusal and allocating nothing; `isWritable(text)` answers as `isValid(text)` does. A write chooses one spelling where a
read admits several: it pads always, under `allowMissingPadding` too, writes base32 in upper case and base16 in lower
case, writes the bits after the last octet as zero, and breaks no line. `readString` and the write of a `String` keep
the spelling the text was given in. A write answers no `String`: a caller that wants one appends to a `StringBuilder`
and takes its `toString()`.

### Padding left off

RFC 4648 §3.2 requires the padding "unless the specification referring to this document explicitly states
otherwise". RFC 9651's Byte Sequence and RFC 7515's base64url, which JWS and JWT write, state otherwise. A format of
base64 or base64url built with `allowMissingPadding(true)` reads a last quantum short of its padding as the padded
quantum it stands for: two characters and one `=` or none, or three and none.

```java
BytesFormat jws = BytesFormat.builder().encoding(BytesEncoding.BASE64URL).allowMissingPadding(true).build();
jws.readBytes("eyJhbGciOiJIUzI1NiJ9");              // {"alg":"HS256"}, padded or not
jws.readBytes("TQ");                                // the octet 4d, as TQ== is
String field = ":TWE:";
byte[] octets = new byte[jws.count(field, 1, field.length() - 1)];  // 2, counted under the option
jws.read(octets, 0, field, 1, field.length() - 1);
```

| Text | Without the option | With it |
|---|---|---|
| `TWE` | `LENGTH` | `4d61`, as `TWE=`, and written `TWE=` |
| `TQ`, `TQ=` | `LENGTH` | `4d`, as `TQ==` |
| `T`, `TWFuT` | `LENGTH` | `LENGTH`: a quantum of one character holds no octet |
| `TWFuT=` | `LENGTH` | `PADDING` at 5, the `=` after the quantum's first character |
| `TQ===`, `TWE==` | `LENGTH` | `TRAILING` at 4, the first `=` too many |

The option is off unless it is set, and off is RFC 4648's reading: a format without it refuses a text the option
would admit, for the same reason at the same index as RFC 4648's padded text is refused. A text of whole quanta is read the
same with it or without it. Under it, the length is judged first, and refuses a text of 4n + 1 characters that ends
in no `=`; a text that ends in `=` is then judged from the left as without the option, where a `=` that ends the text
after two characters of a quantum stands for `==`. The length options count the octets as without it, from the text's
code points less the `=` that end it, up to two. `count` of a format counts under its option, where
`BytesEncoding.count` counts RFC 4648's padded text alone. A write pads always. `build()` refuses the option set for
base32 or base16.

### The bound on the number of octets

Every read refuses a text of more octets than a bound, before it judges the text's form or makes an array, and every
write refuses as many octets, so that what a format writes it reads back. The bound protects the memory and the time
of a program that reads text it did not write. It is this library's own: RFC 4648 bounds no text.

| Option | Not set | Set | Refuses |
|---|---|---|---|
| `maxLength` | 16 MiB, 16,777,216 octets; 128 MiB, the most, where `length` is set | 0 to 128 MiB, 134,217,728 | more octets |
| `minLength` | none | 0 to 128 MiB, and above 16 MiB only with a `maxLength` beside it | fewer octets |
| `length` | none | 0 to 128 MiB | any other number of octets |

16 MiB of octets is 22,369,624 characters of base64 and 33,554,432 of base16. A caller that reads more sets
`maxLength`, up to 128 MiB, or `length` where the size is known:

```java
BytesFormat upload = BytesFormat.builder().maxLength(64 << 20).build();   // up to 64 MiB
byte[] octets = upload.readBytes(text);
```

A text of more than 128 MiB of octets is a stream's, and no format here reads or writes it.

**It is told from a malformed text by its type.** A text too long is refused with a `BytesConstraintException` whose
`constraint()` is `MAX_LENGTH`, whatever else is wrong with it, and a text not of the encoding with a
`BytesSyntaxException`. The `tryRead` forms and `isValid` answer the same for both. A caller that must tell them apart
uses a read that throws, or a format built with a `ReadRefusal` of its own, whose `length` is called for the one
and `syntax` for the other.

Both are a `BytesParserException`, a sealed class that permits these two alone, so one `catch` takes either, and a switch
over it needs no `default`. It extends `IllegalArgumentException`, which a caller may catch instead.

```java
try {
    octets = format.readBytes(text);
} catch (BytesParserException refused) {
    String why = switch (refused) {
        case BytesSyntaxException e -> "not " + format.encoding() + ": " + e.reason();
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
without the message. `maxLengthCeiling()` answers 134,217,728, the largest `maxLength` the builder takes. A
`MAX_LENGTH` refusal whose `bound()` is the format's `maxLengthCeiling()` cannot be moved by raising the option.

An accepted text is not read for this: it is ASCII, so its length is its code points. The `tryRead` forms and `isValid`
refuse a text past the bound from its length and its last characters. A read that throws refuses it as soon, and then
reads through it once, octets as well, for the number it reports, and copies none of it. A text refused for its form is
not read for the options where its length in its own units settles them: n units hold n code points at most, and n
UTF-16 units n/2 at least, n octets n/4. Any other is counted once, and where no option refuses it, it holds no more
code points than the options admit, m of them, so the count reads at most 4m octets of it, or 2m UTF-16 units.

### What a read answers, and how it refuses

A refused read throws what the format's `ReadRefusal` answers, and a refused write what its `WriteRefusal` answers. Both
are nested in the format, `BytesFormat.ReadRefusal` and `BytesFormat.WriteRefusal`, so that a class that implements the
refusals of several ltr8 formats can import each by its format's name. Each is given on the builder, `readRefusal` and
`writeRefusal`, and answers the exception to throw, never a value: the library's own exceptions,
`ReadRefusal.throwing()` and `WriteRefusal.throwing()`, until another is given. Each method is handed what was read or
written, then the `BytesFormat` that refused, from which a caller reads its encoding and options back, then why. Every
option but the encoding is a bound on the number of octets, so a refusal of that number is `length`, handed the
constraint that names the bound, the count and the bound, both `long`; a text not of the encoding is `syntax`, handed
the reason and the index, which is into the text as it was given, counted from its start and not from the range.

```java
RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason, int index);
RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint, long count,
        long bound);                                                     // ReadRefusal
RuntimeException syntax(CharSequence text, BytesFormat format, Reason reason, int index);
RuntimeException length(BytesFormat format, Constraint constraint, long count, long bound);   // WriteRefusal
```

A read's refusal is handed the very sequence the read was given, the same reference, with the range, so that a caller
may know its call by it. A read of octets hands a `CharSequence` view of the caller's whole array, made only when the
read is refused, whose every character is the octet of its value. A write's `syntax` is reached by a write of a `String`
alone, and is handed the caller's own text. A write's `length` is reached by every write, and is handed the format, the
constraint, the count and the bound, and nothing of what was written: octets and their text may be 128 MiB, and the
caller has them at its call. A write of octets is refused for nothing else, since every octet has a text; a destination
without room is an `IndexOutOfBoundsException`. A refused write spells nothing, and through a held exception allocates
nothing. The library's own exceptions hold nothing of what they are handed. Neither interface has a default, since every
format has a bound. The `tryRead` forms, `isValid` and `isWritable` call neither, and make no exception.

An accessor answers each option as it holds in the format, and the accessor a constraint names is the bound its refusal
is handed. `minLength()` is a `long`, what the builder was given, else 0. `maxLength()` is a `long`, what the builder
was given, else the default bound of 16,777,216, or 134,217,728, the most any option admits, where an exact `length` is
set, since then there is no default; a text of more octets under that `length` is refused for `MAX_LENGTH`, by the hub's
rule (ltr8-io/ltr8-bytes#58). `length()` is an `OptionalLong`, empty where no exact number was set, since then none is
required. An exact length changes neither bound, so a caller who wants the tightest bounds reads `length()` first.
`maxLengthCeiling()` is a `long`, the largest `maxLength` the builder takes, 134,217,728 in every encoding.
`encoding()` is `BASE64` and `allowMissingPadding()` false where they were not set. A format built again from its
accessors reads and writes as it does.

`readValue` takes a `BytesValue`, which makes the value of the octets a read admits, at the read: the value is the one
thing that varies between reads of one format, and the format describes what is valid and how it is refused. It is
handed a new array of exactly the octets, from 0, and called once a read, after the options and the text are judged,
never for a text refused. `tryReadValue` makes its value with it and answers a refusal empty. A value function may
not answer null: every read through one that does, `readValue` and `tryReadValue` alike, throws a
`NullPointerException`, so a read never answers null and an empty `tryReadValue` is always a refusal. Its message is
"the value function answered null".

A format that validates, and says why where it refuses, keeps why in a holder of the caller's and answers an exception
it holds, made once without a stack trace, so that a refusal allocates nothing; what each read of it allocates is in
[What a read allocates](#what-a-read-allocates). Its refusal writes one `Why`, so the format belongs to one thread:

```java
final class Why { Enum<?> code; long at; }                   // the caller's, kept by the refusal
RuntimeException refused = new RuntimeException("refused", null, false, false) {};   // made once, held
Why why = new Why();
BytesFormat digests = BytesFormat.builder().length(32).readRefusal(new ReadRefusal() {
    public RuntimeException syntax(CharSequence text, int from, int to, BytesFormat format, Reason reason,
            int index) {                                     // not of the encoding
        why.code = reason;
        why.at = index;
        return refused;
    }

    public RuntimeException length(CharSequence text, int from, int to, BytesFormat format, Constraint constraint,
            long count, long bound) {                        // a number of octets the options refuse
        why.code = constraint;
        why.at = bound;
        return refused;
    }
}).build();
```

### Into the caller's array, and from octets

A serializer holds encoded text as ASCII octets in a buffer of its own, and writes octets into one. Every read also
takes a range of a `byte[]`, read in place. It gives the verdict of the same text as characters, and the reason, since
the length is counted in the characters UTF-8 decodes the octets to. Octets that are no UTF-8 are counted as
ltr8-unicode-units counts them, each maximal subpart of an ill-formed sequence (Unicode §3.9) one character, the one
U+FFFD a decoder puts in its place: the octet BF alone is one character, and `E2 82`, a character cut short, is one.
An index counts octets. It is the same as in characters, but for base32's `PADDING` after a character beyond ASCII.
Both sides take the caller's array at an offset, its length known first, the array and offset before the text:

```java
int count = sha256.count(in, from, to);                            // -1 where the length already refuses it
int end = sha256.read(octets, at, in, from, to);                   // the octets at [at, end), end = at + count
OptionalInt read = sha256.tryRead(octets, at, in, from, to);       // empty where refused
int length = (int) BytesEncoding.BASE64.textLength(octets.length); // 44 for 32 octets
int written = sha256.write(out, offset, octets, 0, octets.length); // offset + length
```

A read into the caller's array takes no value function, and answers the index after the octets. It judges the
options, then the text's length, then the room in the array, and only then writes: an array too short is an
`IndexOutOfBoundsException` before anything is written, and a text refused after that may leave some octets written.
Over octets, a refusal is handed them as a `CharSequence` whose every character is the octet of its value, made only
for it. `count` of a format counts under its `allowMissingPadding`; `BytesEncoding.count` and `textLength` count
RFC 4648's padded text.

Every array a read makes is new and the caller's: a later read never returns it again. No array given is kept, and an
array given to be written into is written from the offset given and no further than what is written.

## What a read allocates

Bytes allocated per call, for the 32 octets of a SHA-256 digest: 44 characters of base64 or base64url, 56 of base32,
64 of base16. **Beyond the value** is what a successful call allocates and drops: its bytes less those of
`new byte[32]` (48). A `tryReadBytes`'s `Optional` (16 bytes) is counted beyond the value. For a form that returns a
`boolean` or an `int`, the figure is everything it allocates. A thrown refusal is the exception, its message and its
stack trace, most of it the stack trace, which grows with the caller's stack, as does that of the JDK's exception a
`tryReadBytes` catches: these were measured with the call made from a frame 200 deep. The figures are the same in
every encoding but where the row says otherwise. "A format" is one with no option set. The validating format is the
one [What a read answers](#what-a-read-answers-and-how-it-refuses) builds, read with `readValue` of a value function
that answers a held `Boolean`, so the array a read of its own reads into is beyond the value; its refusal answers an
exception it holds, which the caller catches, and allocates nothing for itself at a call.

A text that `java.util.Base64` decodes, base64 or base64url of 24 characters or more held in a `String` or a
`StringBuilder`, is copied to octets for it, because it reads octets and not characters: a whole `String` once
(`getBytes`), a range of one or a `StringBuilder` twice (a `String` of the range, then its octets). The copy grows
with the text and is dropped when the call returns, and a refusal adds the JDK's exception, which a `tryReadBytes`
catches. Octets it decodes, 64 characters or more, are read in place, but the JDK reads all of an array only: a range
is decoded through two `ByteBuffer`s into an array of the JDK's, which a `readBytes` returns and a read into the
caller's array copies across. Any other text is decoded straight into the caller's array only where its octets are
all of that array. With an offset, or room after the octets, it too is decoded into an array of the JDK's and copied
across: the JDK writes from index 0, and may write over the room after the octets. Every other text is read in place,
by index, so a whole text, a range `[from, to)`, any other `CharSequence` and octets cost the same; `isValid` always
reads in place. Each is measured.

| Entry point | Returns | Beyond the value, on success | Refusal, throwing | Refusal, not throwing |
|---|---|---|---|---|
| a format's `readBytes`: base32, base16, and any text read in place | `byte[]` (48) | 0 | 4,992 for a character, 4,960 for the length | |
| the same, base64 and base64url, a whole `String` | `byte[]` (48) | 64: the copy (1,384 for 1,024 octets) | 10,200 for a character (base64url 8 more): the copy, the JDK's exception and the library's, whose reason and index a second read of the text finds, which allocates nothing (12,520 for 1,024 octets, either encoding); 4,960 for the length (base64url 8 more) | |
| the same, a range of a `String`, or a `StringBuilder` | `byte[]` (48) | 152: the range as a `String`, and its copy (2,792 for 1,024 octets) | 10,288 for a character (base64url 8 more): as above, and the `String` of the range | |
| `tryReadBytes`: base32, base16, and any text read in place | `Optional<byte[]>` | 16: the `Optional` | | 0 for the length; 48 for a character: the array, sized before the scan finds it |
| the same, base64 and base64url, a whole `String` | `Optional<byte[]>` | 80: the copy and the `Optional` (1,400 for 1,024 octets) | | 0 for the length; 5,256 for a character: the copy and the JDK's exception, caught, and the text is not read again (7,568 for 1,024 octets) |
| the same, a range of a `String` | `Optional<byte[]>` | 168 | | |
| `isValid` | `boolean` | 0 | | 0 |
| `readString` of a whole `String` | the `String` given | 0 | | 0 with a held refusal |
| the same, of a range or of octets | `String` | 0 beyond the `String` of the range | | |
| a `length(16)` format, `readBytes` of 32 octets | | | 5,032 | 0 with a held refusal |
| the same format, `tryReadBytes` and `isValid` | | | | 0: the count is refused before anything is copied or made |
| the same format, `isWritable` | `boolean` | 0 | | 0 |
| the same format, `isWritable` of a text | `boolean` | 0 | | 0 |
| `write(StringBuilder, octets)` | | at most 152 for base64 and base64url (88 on JDK 27), 192 for base32, 104 for base16: the text built, before it is appended to a builder with room | 0 with a held refusal | |
| `write(StringBuilder, String)` | | 0, appended to a builder with room | 0 with a held refusal | |
| `count`, of characters or of octets | `int` | 0 | | |
| a format's `read` into the caller's array: base32, base16, and any text read in place | the end, an `int` | 0 | 4,944 for a character | 0 with a held refusal |
| the same, base64 and base64url, a whole `String`, into an array its octets fill | the end | 64: the copy | 10,152 for a character (base64url 8 more) | 5,208: the copy and the JDK's exception |
| the same, into an array with room after the octets, or from an offset | the end | 112: the copy and the JDK's array (2,424 for 1,024 octets) | | 5,256 |
| the same, a range of a `String` into the array from offset 3 | the end | 200: the range, its copy and the JDK's array | | |
| the same, a `StringBuilder` into an array its octets fill | the end | 152 | | |
| `tryRead` into the caller's array | `OptionalInt` | 24: the `OptionalInt` | | 0 for the length, and for a character in a `CharBuffer` |
| the `length(16)` format, validating, into the caller's array | | | | 0 |
| the validating format's `readValue`, whole or ranged: base32, base16, and any text read in place | `Boolean`, held | 48 | | 0 for the length; 48 for a character |
| the same, base64 and base64url, a whole `String` | `Boolean`, held | 112 (200 for a range) | | 5,256 for a character |
| the same, `tryReadValue` | `Optional<Boolean>` | 64 (128 for base64 and base64url) | | 48 for a character (5,256 for base64 and base64url) |
| the same, `isValid` | `boolean` | 0 | | |
| `readBytes(byte[], from, to)`, whole or ranged, below 64 characters | `byte[]` (48) | 0 | 5,008 for a character (base64url 8 more) | |
| the same, octets the JDK decodes: 1,024, whole | `byte[]` (1,040) | 0 | 11,152 for a character at the end | |
| the same, ranged | `byte[]` (1,040) | 112: the JDK's two `ByteBuffer`s; the array they wrap is the value | 11,208 for a character at the end | |
| `tryReadBytes(byte[], from, to)` | `Optional<byte[]>` | 16 | | 0 for the length; 48 for a character; of 1,024 octets the JDK decodes, 6,184 for a character at the end, 6,240 ranged |
| `isValid(byte[], from, to)` | `boolean` | 0 | | 0 |
| a format that allows missing padding, `readBytes` of a whole `String` with its `=` left off, which the JDK decodes | `byte[]` (48) | 64: the copy, as of the padded text | | |
| the same, `tryReadBytes`, and `isValid` | `Optional<byte[]>`, `boolean` | 80, and 0 | | 5,256 for a character, and 0 |
| the same, `read` into an array the octets fill | the end | 64 | | |
| the same, `readBytes` of a text with one `=` of two, which the JDK refuses and the library scans | `byte[]` (47 for 31 octets) | 0 | | |
| the same, `count` | `int` | 0 | | |
| the validating format's `readValue(byte[], from, to, value)`, of 1,024 octets the JDK decodes | `Boolean`, held | | | 6,200 for a character at the end, 6,256 ranged |
| a format's `read` of octets into the caller's array, below 64 characters | the end | 0 | | 16: the `CharSequence` the refusal is handed |
| the same, octets the JDK decodes: 1,024, whole, into an array they fill | the end | 0 | | 5,160 for a character: the JDK's exception and the `CharSequence` |
| the same, into an array with room after the octets, or from an offset | the end | 1,040: the JDK's array | | |
| the same, ranged | the end | 1,152: the JDK's array and its two `ByteBuffer`s | | 6,256 for a character at the end |
| `write` into the caller's array: base32, base16, base64 of fewer than 24 octets, and all of an array written from index 0 | the end | 0 | | |
| the same, base64 and base64url of part of an array or from an offset | the end | 168 for 30 octets, 1,496 for 1,024: the JDK's array and its two `ByteBuffer`s | | |

Measured **in the interpreter** (`-Xint`), with compressed oops and class pointers and without compact object
headers, the same on JDK 21 to 26 (and on 27, where `parseAllocation` turns compact headers off). The interpreter
allocates exactly what the bytecode does, the same on every run; compiled code only allocates less. So each figure is
the most a call allocates. A refusal that is thrown, or that the JDK throws and the library catches, is measured with
its caller 200 frames deep, since its stack trace grows with the stack.

`BytesParseAllocationTest` and `FormatParseAllocationTest` assert every figure as a ceiling, and a figure of zero as
zero: a call fails them only by allocating more, since a figure guards against a regression and a JDK that allocates
less has made none.
`./gradlew parseAllocation` runs it, and `test` runs it.

## Speed

`java.util.Base64`'s decoder and encoder are compiled by HotSpot to vector instructions, so each entry point takes
the JDK where it is faster, and this library's own scanner and writer elsewhere:

- **`readBytes`, `readValue` and their `tryRead` forms, of base64 and base64url**: the length is judged here, which is
  where the JDK is lenient (it takes text with its padding left off), and then a `String` or a `StringBuilder` of 24
  characters or more, or octets of 64 or more, are decoded by the JDK, which accepts exactly what the scanner does.
  Below those lengths the copy the JDK needs costs what it saves, and any other `CharSequence` would be copied one
  `charAt` at a time, which costs what the scan does; those are scanned. The JDK names no reason and no index where it
  refuses, so a read that throws, of a text it refuses, reads the text again with the scanner, and a `tryRead` form
  answers empty without that read (see the table of refusals below). Under `allowMissingPadding` the JDK is handed a
  text whose last quantum is short and has no `=`, which it reads as the scanner does; one that ends in one `=` of two,
  which it refuses, is scanned. A `readBytes` returns the array the JDK decodes into; a read into the caller's array is
  decoded into it where the octets are all of it, unless the text is a range of octets, and is otherwise copied across,
  so an array of exactly `count` octets is the fastest to give. With room after the octets, a whole `String` of 24 to 44
  characters is slower than its scan would be.
- **`isValid`** always scans: it builds no array and no exception, so it allocates nothing. `readString` and the write
  of a `String` judge their text as `isValid` does, and read a refused one again for its reason and index. Octets are
  scanned a quantum at a time.
- **Base32 and base16 are always scanned**: the JDK has no base32, and `HexFormat.parseHex` is a `charAt` loop like
  the scanner, no faster, which copies a range before reading it and names no index.
- **A write to a `StringBuilder`**: the text is built, base64 and base64url by the JDK's encoder, base16 by
  `HexFormat`, base32 by this library, and appended. One character at a time is slower than building the text and
  appending it, at every length measured for 1.0.0, from 256 octets by eight times or more for base64, and
  `HexFormat.formatHex` builds a `String` to append too.
- **A write into the caller's array**: base64 and base64url of 24 octets or more by the JDK's encoder, into the
  caller's array where it is all of an array written from index 0, and otherwise copied across; fewer octets, base32
  and base16 by this library, since `HexFormat` writes into no array of octets.

The figures below were measured of 1.0.0's methods, before the format. A format reads and writes through the same
scanner, writer and JDK paths, and its figures have not been measured again: `parse` below is now `readBytes`,
`tryParse` `tryReadBytes`, a parse into an array `read`, `text` a write to a `StringBuilder`, which adds the append,
and `writeText` a write into the caller's array.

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

A refused text costs a read that throws a second read, where the JDK refused it, and costs the `tryRead` forms and
`isValid` nothing more. Microseconds a call for base64 of 64 KiB and of 12 MiB, the `$` that refuses it six characters
before its end or as its first. Each call was measured in a JVM of its own, so that no other holder shaped what the JIT
compiled: 2 s of warm-up, then the median of 9 runs of 250 ms, in two JVMs, JDK 25.0.2, Apple M3 Max. The text accepted
is there to compare:

| | 64 KiB, `String` | `StringBuilder` | octets | 12 MiB, `String` | `StringBuilder` | octets |
|---|---|---|---|---|---|---|
| `parse`, accepted | 9.2-9.7 | 11.5-11.7 | 7.0-7.1 | 8,172-8,315 | 8,519-8,722 | 7,432-7,706 |
| `parse`, refused at the end | 40-42 | 42-43 | 39-40 | 17,719-18,153 | 18,306-18,508 | 17,873-18,608 |
| `parse`, refused at the start | 3.3-3.4 | 6.2 | 3.2-3.5 | 376-396 | 809-845 | 399-413 |
| `tryParse`, refused at the end | 9.9-10.1 | 12.0 | 7.5 | 7,194-7,370 | 7,799-8,038 | 6,784-7,076 |
| `isValid`, refused at the end | 29.7-30.1 | 29.5-29.8 | 16.3-16.4 | 10,182-10,375 | 10,230-10,574 | 4,416-4,577 |

A `parse` refused at the end costs about 31 µs more for 64 KiB, and about 10 ms more for 12 MiB, than the JDK's
refusal alone: about one more read of the text, by the scan an `isValid` makes. A format that allows missing padding
reads an unpadded text the JDK decodes at the speed of the padded one (9.4 µs at 64 KiB, 8,076-8,503 µs at 12 MiB).

## What 1.0.0's methods became

The format replaces the parser, and removes the methods it duplicates. Each removed method is a call on a format:

| 1.0.0 | Now |
|---|---|
| `BytesEncoding.BASE64.parse(text)`, and of each encoding | `BytesFormat.STANDARD.readBytes(text)`; another encoding's format is `BytesFormat.builder().encoding(e).build()` |
| `BytesEncoding.parse(text, from, to)`, `parse(byte[], from, to)` | `readBytes` of the same arguments |
| `BytesEncoding.tryParse` ×3 | `tryReadBytes` of the same arguments |
| `BytesEncoding.isValid` ×3 | `isValid` of the same arguments, on a format |
| `BytesEncoding.text(octets)`, `text(octets, from, to)` | `write(sink, octets)`, `write(sink, octets, from, to)`, to a `StringBuilder` |
| `BytesEncoding.writeText(octets, from, to, destination, offset)` | `write(destination, offset, octets, from, to)` |
| `BytesEncoding.parser()` | `BytesFormat.builder().encoding(encoding)` |
| `BytesParser.BASE64`, `BASE64URL`, `BASE32`, `BASE16` | `BytesFormat.STANDARD`, and a format built of each encoding |
| `BytesParser.parse(text)`, `parse(text, from, to)`, `parse(byte[], from, to)` | `readBytes`, or `readValue` with the value function |
| `BytesParser.tryParse` ×3 | `tryReadBytes`, or `tryReadValue` |
| `BytesParser.parse(text, from, to, destination, offset)`, and of octets | `read(destination, offset, text, from, to)`, which answers the end |
| `BytesParser.isValid` ×3, `encoding()`, `length()` | the same, on a format |
| `BytesParser.minLength()`, an `OptionalLong` | `minLength()`, a `long`: what the builder was given, else 0 |
| `BytesParser.maxLength()`, an `OptionalLong`, empty where `length` was set | `maxLength()`, a `long`: what the builder was given, else 16,777,216, or 134,217,728 where `length` is set |
| `BytesParser.violation(octets)`, which answered the constraint a write would break | `isWritable(octets)`, which answers whether a write succeeds; the constraint is what a write's `length` is handed |
| `BytesRefusal.constraint(text, from, to, constraint, int count, long bound)` | `BytesFormat.ReadRefusal.length(text, from, to, format, constraint, long count, long bound)` |
| `BytesRefusal.syntax(text, from, to, encoding, reason, index)` | `BytesFormat.ReadRefusal.syntax(text, from, to, format, reason, index)`; the encoding is `format.encoding()` |
| `BytesRefusal.decoder(text, from, to, encoding)`, for a text `java.util.Base64` refused | none: such a text reaches `syntax`, with a reason and an index |
| `BytesConstraintException.count()`, an `int` | `count()`, a `long` |
| `BytesSyntaxException.Reason.DECODER`, at -1, for a base64 or base64url text `java.util.Base64` refused: in a `String` or a `StringBuilder`, whole or a range, of 24 UTF-16 units or more, or of 64 octets or more, whose length in its own units, UTF-16 units or octets, is a whole number of quanta; 1.0.0 never gave it for a text in a `CharBuffer` | removed: the same text is refused for `CHARACTER`, `PADDING` or `TRAILING`, at an index |
| `BytesParser.Builder.reading(value, refusal)` | `readRefusal(refusal)` on the builder, and the value given at `readValue` |
| `BytesParser.Builder.length(n)`, `minLength(n)`, `maxLength(n)`, `build()` | the same, on `BytesFormat.Builder` |
| `BytesRefusal`, `BytesRefusal.of`, `SyntaxFunction`, `ConstraintFunction` | `BytesFormat.ReadRefusal`, which answers an exception; it has no `decoder` |
| `BytesRefusal.throwing()` | `BytesFormat.ReadRefusal.throwing()` |
| `BytesValue.octets()` | `readBytes` |

`BytesEncoding` keeps its constants, `count` and `textLength`, which count RFC 4648's padded text and neither read nor
write it. A write was not bounded in 1.0.0, and is bounded now as a read is.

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
commit, and otherwise from GitHub. Without it the tests fail, saying to run the script. The suite at the pin is written
to version 3 of the hub's case format, and holds 6,790 cases, each of which the tests ask through every read and, for
a value, every write; the text an accepted case states written is read back by the format that wrote it. The tests
of 16 MiB and 128 MiB run on a task of their own, `maximumLength`, which `test` runs, with a heap of 1,536 MiB.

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

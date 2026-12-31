# Changelog

What each version of `ltr8-bytes` changed. Its `MAJOR.MINOR` is the project's, the same in every port; its patch
is this port's own.

## 1.1.0 - YYYY-MM-DD

What a caller of 1.0.0 gains, loses and must change. The table after Removed gives the call on a format for each
removed method.

Changed:

- A base64 or base64url text that `java.util.Base64` refuses is refused for `CHARACTER`, `PADDING` or `TRAILING` at an
  index, whatever holds it. 1.0.0 refused it for `DECODER` at -1 where it was in a `String` or a `StringBuilder`, whole
  or a range, of 24 UTF-16 units or more, or of 64 octets or more, and its length in its own units, UTF-16 units or
  octets, was a whole number of quanta; 1.0.0 never gave it for a text in a `CharBuffer`. Where the length in its own
  units was not, 1.0.0 gave the scan's reason and index, as `"A"` × 23 + `"😀"`, refused for `CHARACTER` at 23. The
  second read that finds the reason runs only where a read calls its refusal, never for a `tryRead` form or `isValid`;
  for 64 KiB it costs about 41 µs where the JDK's refusal alone was 10 µs, on JDK 25 (ltr8-io/ltr8-bytes#54).
- A write is bounded as a read is, 16 MiB of octets by default and up to 128 MiB by `maxLength`. 1.0.0's `text` and
  `writeText` were not bounded.
- `BytesConstraintException.count()` is a `long`; it was an `int`.
- `minLength()` and `maxLength()` answer a `long`, each the option as it holds: what the builder was given, else 0 and
  16,777,216, or 134,217,728 for `maxLength()` where an exact `length` is set. 1.0.0's answered an `OptionalLong`, and
  its `maxLength()` was empty where `length` was set.
- Under an exact `length` and no `maxLength`, a text of more than 134,217,728 octets is refused for `MAX_LENGTH` with
  that bound, by the hub's rule (ltr8-io/ltr8-bytes#58). 1.0.0 refused it for `LENGTH`.
- A `BytesValue` that answers null makes `readValue` and `tryReadValue` alike throw a `NullPointerException`, "the
  value function answered null", so a read never answers null and an empty `tryReadValue` is always a refusal. 1.0.0's
  `parse` answered the null, and its `tryParse` answered it empty, as it answered a refusal
  (ltr8-io/ltr8-io-standards#118).

Removed:

- `BytesParser`, its constants, its builder and `reading(value, refusal)`; `BytesRefusal`, with `syntax`, `decoder`,
  `constraint`, `of`, `throwing`, `SyntaxFunction` and `ConstraintFunction`; and `BytesValue.octets()`.
- `BytesEncoding`'s `parse`, `tryParse`, `isValid`, `text`, `writeText` and `parser()`. It keeps its constants, `count`
  and `textLength`.
- `BytesSyntaxException.Reason.DECODER`, which no read now gives: a switch that names it no longer compiles.

Each removed method is a call on a format:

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

Added:

- `BytesFormat`, which reads and writes the octets of one encoding under one set of options, made by
  `BytesFormat.builder()`: `encoding`, `BASE64` until given; `length`, `minLength` and `maxLength`, 1.0.0's options;
  `allowMissingPadding`; and `readRefusal` and `writeRefusal`. `BytesFormat.STANDARD` is base64 with no option set
  (ltr8-io/ltr8-io-standards#99). A format answers its options by `encoding()`, `length()`, `minLength()`,
  `maxLength()` and `allowMissingPadding()`; the first two answer as 1.0.0's parser did, and `minLength()` and
  `maxLength()` are under Changed.
- Its reads, each of a `CharSequence`, a range of one, or a range of ASCII octets: `readBytes`, `readValue` with a
  `BytesValue` given at the read, `readString`, which answers the text as given, and `read` into the caller's array,
  which answers the index after the octets; beside each a `tryRead` form, and `isValid`.
- Its writes: `write(StringBuilder, byte[])`, by parts `write(StringBuilder, byte[], int, int)`,
  `write(StringBuilder, String)`, which appends the text as given where the read admits it, and
  `write(byte[], int, byte[], int, int)` into the caller's array. `isWritable(byte[])`, `isWritable(byte[], int, int)`
  and `isWritable(CharSequence)` say whether a write would succeed. `count` counts a text's octets under the format's
  `allowMissingPadding`.
- `BytesFormat.ReadRefusal` and `BytesFormat.WriteRefusal`, each method of which answers the exception a refused read or
  write throws, and `throwing()`, the library's own. Each is handed the `BytesFormat` that refused. A read's `syntax`
  and `length` are handed the very sequence the read was given, with the range. A write's `syntax` is handed the
  caller's `String`, and its `length` the constraint, the count and the bound, and nothing of the octets or the text.
  The library's own refusal of a write of octets has a message of its own, "N octets to write are fewer than minLength
  B" and the like; of a write of a `String`, whose count is of its code points, it is a read's, "N octets by the text's
  code points …". A caller's refusal that answers `WriteRefusal.throwing().length(...)` gets a write of octets' message
  for both, since `length` is not told which write called it.
- `allowMissingPadding(boolean)`, off unless it is set: base64 or base64url whose last quantum is short of its padding
  is read as its padded quantum, `TQ` and `TQ=` as `TQ==`, as RFC 9651 and RFC 7515 write it. A quantum of one
  character is still refused, for `LENGTH` with no `=` and for `PADDING` with one, and more `=` than complete the
  quantum for `TRAILING`. `build()` refuses it set for base32 or base16 (ltr8-io/ltr8-bytes#55).
- `maxLengthCeiling()`, a `long`: the largest `maxLength` the builder takes, 134,217,728 in every encoding. A
  `MAX_LENGTH` refusal whose `bound()` is the format's `maxLengthCeiling()` cannot be moved by raising the option
  (ltr8-io/ltr8-io-standards#118).

## 1.0.0 - 2026-12-17

The first release. It reads and writes the base encodings of RFC 4648: base64, base64url, base32 and base16. The value
is the octets, a `byte[]`, and the library defines no type for it.

- `BytesEncoding` names the four encodings. It reads a text, a `CharSequence`, a range of one or a range of ASCII
  octets, with `parse`, `tryParse` and `isValid`, and writes octets with `text` and `writeText`. `count` and
  `textLength` give the octets a text holds and the characters octets are written in.
- A read is strict: the alphabet and the padding and nothing else, as RFC 4648 section 3.3 requires. Bits beyond the
  last octet are read, and written as zeros.
- `BytesParser<T>` holds a text to a `length`, a `minLength` and a `maxLength`, in octets counted from the text's code
  points before it is read. Every read has a bound of 16 MiB of octets, which `maxLength` raises to 128 MiB at most.
  Its builder binds a `BytesValue`, which makes the value of the octets, and a `BytesRefusal`, which answers a refusal
  in place of throwing (`reading`). A parser also reads into the caller's array.
- A refusal is a `BytesParserException`, a sealed `IllegalArgumentException`: a `BytesSyntaxException`, with a reason
  and an index, or a `BytesConstraintException`, with the constraint, the count of octets and the `bound` it was held
  to. A refusal holds nothing of the text, and is safe to log. Refusals are not meant to be serialized; no serialized
  form is kept between versions.
- A base64 or base64url text of 24 characters or more held in a `String` or a `StringBuilder`, or of 64 octets or
  more, whose length is right, is decoded by `java.util.Base64`. A text it refuses is refused for `DECODER`, with no
  index, as the hub's `docs/differences.md` lists.
- It depends on ltr8-unicode-units 1.0.0, by which it counts a refused text's characters, those of octets that are no
  UTF-8 one a maximal subpart.

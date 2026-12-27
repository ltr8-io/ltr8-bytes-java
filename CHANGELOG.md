# Changelog

What each version of `ltr8-bytes` changed. Its `MAJOR.MINOR` is the project's, the same in every port; its patch
is this port's own.

## Unreleased

- `BytesFormat`, which reads and writes the octets of one encoding under one set of options, made by its builder: the
  encoding, `BASE64` until given, 1.0.0's parser options under their names, and `readRefusal` and `writeRefusal`, which
  answer the exception a refused read or write throws (`BytesFormat.ReadRefusal`, `BytesFormat.WriteRefusal`, nested in
  the format). A write's `syntax` is handed the caller's `String`, and its `length` the format, the constraint, the
  count and the bound, and nothing of the octets or the text; the library's own exceptions hold nothing of them. A
  read's refusal is handed the very sequence the read was given. `BytesFormat.STANDARD` is base64 with no option set. It
  reads `readBytes`, `readValue` with a `BytesValue` given at the read, `readString`, the text as given, and into the
  caller's array, each of a text, a range of one or octets, with `tryRead` forms and `isValid`. It writes octets, a
  range of them or a `String` to a `StringBuilder`, and octets into the caller's array, each held to the options as its
  read is, and `isWritable`, of octets and of a text, says whether a write would succeed (ltr8-io/ltr8-io-standards#99).
- The alignment of the formats (ltr8-io/ltr8-io-standards#99). Every method of `ReadRefusal` and `WriteRefusal` is
  handed the `BytesFormat` that refused, after what was read or written and before why, in place of the encoding, which
  is `format.encoding()`. A refusal of the number of octets is `length`, handed the constraint, the count and the bound
  as `long`; there is no `constraint` method. Every index is into the text as it was given. `violation` is removed, and
  `isWritable` answers whether a write would succeed. `minLength()` and `maxLength()` answer a `long`, the option as it
  holds: what the builder was given, else 0, and else the default of 16,777,216 or, where an exact length is set,
  134,217,728, the most any option admits; `maxLength()` was empty where `length` was set. So a text of more than
  134,217,728 octets read by a format with an exact length and no `maxLength` is refused for `MAX_LENGTH`, where it was
  refused for `LENGTH`. `BytesConstraintException.count()` is a `long`. `BytesSyntaxException.Reason.DECODER`, which no
  read gave, is removed: a switch that named it no longer compiles.
- Removed, as the format replaces them: `BytesParser` and its builder, `BytesRefusal` and its two functions,
  `BytesValue.octets()`, and `BytesEncoding`'s `parse`, `tryParse`, `isValid`, `text`, `writeText` and `parser()`.
  `BytesEncoding` keeps its constants, `count` and `textLength`. The README's "What 1.0.0's methods became" gives the
  call on a format for each. A refusal of the caller's answers the exception to throw, and has no `decoder`. A write
  is bounded as a read is, 16 MiB of octets by default, where 1.0.0's was not bounded.
- A base64 or base64url text that `java.util.Base64` refuses is read again by the library's own scan, and a read refuses
  it with the reason and the index the scan gives, whatever holds the text: a `String`, a `StringBuilder`, a range or
  octets, as a `CharBuffer` already was. The second read runs only where a caller asks for the reason and the index: the
  `tryRead` forms and `isValid` do not run it, and a text the JDK accepts is read once. It costs a refused read about
  one more read of the text: for 64 KiB, about 41 µs where the JDK's refusal alone was 10 µs, on JDK 25, measured of
  `parse` (ltr8-io/ltr8-bytes#54).
- `allowMissingPadding(boolean)` on the builder, off unless it is set: a format of base64 or base64url that
  allows missing padding reads a last quantum short of its padding as its padded quantum, `TQ` and `TQ=` as `TQ==`
  and `TWE` as `TWE=`, as RFC 9651 and RFC 7515 write it. A quantum of one character is still refused, for `LENGTH`
  with no `=` and for `PADDING` with one, and more `=` than complete the quantum for `TRAILING`. Off, every text is
  read as before. `build()` refuses it set for base32 or base16. `allowMissingPadding()` says whether it is set, and
  `count`, of a text and of octets, counts the octets under it (ltr8-io/ltr8-bytes#55).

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

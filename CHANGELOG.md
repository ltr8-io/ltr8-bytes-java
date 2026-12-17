# Changelog

What each version of `ltr8-bytes` changed. Its `MAJOR.MINOR` is the project's, the same in every port; its patch
is this port's own.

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

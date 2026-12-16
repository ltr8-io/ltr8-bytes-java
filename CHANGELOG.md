# Changelog

What each version of `ltr8-bytes` changed. Its `MAJOR.MINOR` is the project's, the same in every port; its patch
is this port's own.

## Unreleased

- Added (ltr8-io/ltr8-bytes#44): `BytesParserException`, a sealed base over `BytesSyntaxException` and
  `BytesConstraintException`, which a caller catches and switches over with no `default`. Both extend it, and through it
  `IllegalArgumentException`; no source or binary breaks.
- Added (ltr8-io/ltr8-bytes#44): `BytesConstraintException.bound()`, the value of the option that refused the octets,
  which was in the message alone.
- Changed (ltr8-io/ltr8-io-standards#77): no refusal declares a `serialVersionUID`. Refusals are not meant to be
  serialized; no serialized form is kept between versions.

**What breaks** (ltr8-io/ltr8-bytes#40): a parser's builder binds the value function and the refusal, and a parser
takes them nowhere else. `BytesParser<T>` is generic in what it returns; `BytesEncoding.parser()` is a
`BytesParser.Builder<byte[]>`, and `reading(value, refusal)` makes a `Builder<U>`. A caller that passed a refusal
to a parse into its array builds a parser with it once, and gives the array and the offset to the parse. That parse
answers what the value function makes of the octets written, where it answered the index after them, which is
`offset + count` of the count the array was sized by; a parser with no `reading` answers the array:

```java
int end = parser.parse(text, from, to, destination, offset, refusal);               // or encoding.parse(…)
T t = encoding.parser().reading(value, refusal).build().parse(text, from, to, destination, offset);
```

- Removed: `BytesParser.parse(CharSequence, int, int, byte[], int, BytesRefusal)` and
  `parse(byte[], int, int, byte[], int, BytesRefusal)`, and the same two on `BytesEncoding`, which reads into a new
  array only.
- Added: `BytesValue<T>`, which makes the value of the octets a parse admits from the array they are in and their
  range, and `BytesValue.octets()`, the value of a parser built without `reading`: that array.
- Added: `BytesParser.Builder.reading(BytesValue, BytesRefusal)`, and `BytesParser.parse(CharSequence, int, int,
  byte[], int)` and `parse(byte[], int, int, byte[], int)`, which answer through the parser's functions.
- Changed: `BytesRefusal<T>`, `BytesRefusal.SyntaxFunction<T>` and `ConstraintFunction<T>` are generic in the value
  they answer, where they answered an `int`; `BytesRefusal.decoder` is required, as `syntax` and `constraint` are, and
  `BytesRefusal.of` answers it with `syntax` of `DECODER` at -1.
- Changed: every `parse` of a parser returns `T` through its functions, and its `tryParse` an `Optional<T>`, made with
  its value function, which answers a refusal empty without calling its refusal, and a null value empty.
  `BytesEncoding.parse`, `tryParse` and `isValid` are unchanged.

**What breaks** (ltr8-io/ltr8-bytes#34): every method of a refusal is required. `BytesRefusal.constraint` has no
default, and `BytesRefusal` is no longer a functional interface, since a lambda of `syntax` alone threw
`BytesConstraintException` for a text past the bound every parser has. Compile again, and where a lambda was given
as a `BytesRefusal`, give `BytesRefusal.of(syntax, constraint)`, which takes one function for each; a class that
implements `BytesRefusal` implements `constraint`. `BytesRefusal.of`, `BytesRefusal.SyntaxFunction` and
`BytesRefusal.ConstraintFunction` are added. No public member is removed: a refusal already held nothing of the
text.

The first release. It reads and writes the base encodings of RFC 4648: base64, base64url, base32 and
base16. It depends on ltr8-unicode-units 1.0.0, by which it counts a refused text's characters, those of
octets that are no UTF-8 one a maximal subpart. A refusal holds nothing of the text, and is safe to
log. The options count the octets a text's code points say it holds.

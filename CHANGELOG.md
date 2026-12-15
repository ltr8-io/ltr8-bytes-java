# Changelog

What each version of `ltr8-bytes` changed. The versions are the project's, the same in every port.

## Unreleased

**What breaks** (ltr8-io/ltr8-bytes#34): every method of a refusal is required. `BytesRefusal.constraint` has no
default, and `BytesRefusal` is no longer a functional interface, since a lambda of `syntax` alone threw
`BytesConstraintException` for a text past the limit every parser has. Compile again, and where a lambda was given
as a `BytesRefusal`, give `BytesRefusal.of(syntax, constraint)`, which takes one function for each; a class that
implements `BytesRefusal` implements `constraint`. `BytesRefusal.of`, `BytesRefusal.SyntaxFunction` and
`BytesRefusal.ConstraintFunction` are added. No public member is removed: a refusal already held nothing of the
text.

The first release. It reads and writes the base encodings of RFC 4648: base64, base64url, base32 and
base16. It depends on ltr8-unicode-units 1.0.0, by which it counts a refused text's characters, those of
octets that are no UTF-8 one a maximal subpart. A refusal holds nothing of the text, and is safe to
log. The options count the octets a text's code points say it holds.

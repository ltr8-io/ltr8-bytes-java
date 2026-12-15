# Changelog

What each version of `ltr8-bytes` changed. The versions are the project's, the same in every port.

## Unreleased

The first release. It reads and writes the base encodings of RFC 4648: base64, base64url, base32 and
base16. It depends on ltr8-unicode-units 1.0.0, by which it counts a refused text's characters, those of
octets that are no UTF-8 one a maximal subpart. A refusal holds nothing of the text, and is safe to
log. The options count the octets a text's code points say it holds.

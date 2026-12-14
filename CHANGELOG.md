# Changelog

What each version of `ltr8-bytes` changed. The versions are the project's, the same in every port.

## Unreleased

The first release. It reads and writes the base encodings of RFC 4648: base64, base64url, base32 and
base16.

- A read of octets in base16 refuses an odd number of them that is an even number of characters, as
  `CHARACTER`. It raised an `ArrayIndexOutOfBoundsException` (ltr8-io/ltr8-bytes#26).

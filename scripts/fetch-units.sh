#!/usr/bin/env bash
# Brings ltr8-unicode-units, which is not yet released, into .units/: the source of
# ltr8-io/ltr8-unicode-units-java at the commit UNITS_PIN names, and that commit as .units/PIN.
# settings.gradle.kts includes .units/ as a build, so that the dependency
# io.ltr8:ltr8-unicode-units resolves to it, and refuses one at another commit.
#
# The files come from the sibling checkout ../ltr8-unicode-units-java when it holds the commit,
# read from the commit and never from its working tree, and otherwise from GitHub, with no token.
# A .units/ already at the pin is left alone; any other is replaced whole. On failure the .units/
# there was stays as it was, and nothing half-fetched is left.
#
# Every ltr8 library that depends on ltr8-unicode-units before its release holds this file as it
# is: nothing in it names the library that fetches.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UNITS="$ROOT/.units"
REPO="ltr8-unicode-units-java"
SIBLING="$ROOT/../$REPO"

fail() {
  echo "fetch-units: $*" >&2
  exit 1
}

pin="$(cat "$ROOT/UNITS_PIN")"
[[ "$pin" =~ ^[0-9a-f]{40}$ ]] || fail "UNITS_PIN does not hold one commit: '$pin'"

if [ -f "$UNITS/settings.gradle.kts" ] && [ -f "$UNITS/PIN" ] && [ "$(cat "$UNITS/PIN")" = "$pin" ]; then
  echo "fetch-units: .units/ is already at $pin"
  exit 0
fi

# Staged beside .units/, on the same file system, so that the new source takes its place by a rename.
stage="$(mktemp -d "$ROOT/.units.XXXXXX")"
trap 'rm -rf "$stage"' EXIT
mkdir "$stage/tree"

# The archive is written to a file and unpacked from it. In a pipe, macOS's tar stops reading at the
# end of the archive, and a writer that is not done with its padding is then ended by SIGPIPE.
archive="$stage/archive"

if git -C "$SIBLING" cat-file -e "$pin^{commit}" 2>/dev/null; then
  echo "fetch-units: taking $pin from $SIBLING"
  git -C "$SIBLING" archive --format=tar --output="$archive" "$pin" \
    && tar -xf "$archive" -C "$stage/tree" \
    || fail "could not read $pin from $SIBLING"
  source="$stage/tree"
else
  url="https://codeload.github.com/ltr8-io/$REPO/tar.gz/$pin"
  echo "fetch-units: taking $pin from $url"
  curl --fail --silent --show-error --location --retry 3 --output "$archive" "$url" \
    || fail "could not fetch $pin from GitHub"
  # macOS's tar unpacks an archive that lacks its last few octets, and gzip refuses it. The
  # tarball's one top directory is the repository's name and the commit.
  gzip -t "$archive" \
    && tar -xzf "$archive" -C "$stage/tree" \
    || fail "the archive of $pin from GitHub is cut short"
  source="$stage/tree/$REPO-$pin"
fi

[ -f "$source/settings.gradle.kts" ] && [ -d "$source/src/main/java" ] \
  || fail "$pin holds no Gradle build of $REPO"

printf '%s\n' "$pin" > "$source/PIN"
chmod 755 "$source"

rm -rf "$UNITS"
mv "$source" "$UNITS"
echo "fetch-units: .units/ is at $pin"

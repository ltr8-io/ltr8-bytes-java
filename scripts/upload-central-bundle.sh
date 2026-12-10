#!/usr/bin/env bash
# Uploads a bundle made by `./gradlew centralBundle` to Maven Central, and prints the id of the deployment.
#
#   CENTRAL_TOKEN_USERNAME=... CENTRAL_TOKEN_PASSWORD=... scripts/upload-central-bundle.sh build/central/<bundle>.zip
#
# The two variables hold a user token generated at https://central.sonatype.com/account.
#
# The upload publishes nothing. Maven Central validates the bundle and holds it, and a release, which is permanent,
# happens only when the owner publishes the deployment at https://central.sonatype.com/publishing/deployments.
set -euo pipefail

BUNDLE="${1:?usage: $0 <bundle.zip>}"
: "${CENTRAL_TOKEN_USERNAME:?is not set}"
: "${CENTRAL_TOKEN_PASSWORD:?is not set}"
[[ -f "$BUNDLE" ]] || { echo "$BUNDLE is not a file" >&2; exit 1; }

TOKEN=$(printf '%s:%s' "$CENTRAL_TOKEN_USERNAME" "$CENTRAL_TOKEN_PASSWORD" | base64 | tr -d '\n')

# The header is read from a file descriptor: an argument is visible to every process that lists this one.
curl --fail-with-body --silent --show-error --request POST \
  --header @<(printf 'Authorization: Bearer %s\n' "$TOKEN") \
  --form "bundle=@$BUNDLE" \
  'https://central.sonatype.com/api/v1/publisher/upload?publishingType=USER_MANAGED'
echo

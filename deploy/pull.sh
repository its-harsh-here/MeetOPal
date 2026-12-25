#!/usr/bin/env bash
# Fetches official images from the first registry that answers. Each public registry limits anonymous
# downloads, and build machines share addresses, so any one of them can refuse at a busy moment.
# Usage: deploy/pull.sh postgres:18-alpine [more images]
set -euo pipefail
for image in "$@"; do
  docker image inspect "$image" >/dev/null 2>&1 && continue
  for registry in docker.io/library mirror.gcr.io/library public.ecr.aws/docker/library none; do
    if [ "$registry" = none ]; then
      echo "no registry has $image right now" >&2
      exit 1
    fi
    if timeout 180 docker pull -q "$registry/$image"; then
      docker tag "$registry/$image" "$image"
      break
    fi
  done
done

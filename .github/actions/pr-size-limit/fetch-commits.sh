#!/usr/bin/env bash
# Fetches commits of a pull request as data into a new, empty repository.
#
# Usage: fetch-commits.sh <directory> <remote-url> <commit>...
#
# Safe for a fork's commits under pull_request_target: the repository is created without a
# template, so it has no hooks and no configuration from the pull request, and nothing is
# checked out, so no filter or hook of the pull request can run. Depth 1 and blob:none keep
# the download to the named commits and their trees; git fetches the blobs a later diff or
# attribute lookup needs on demand. Credentials, when needed, come from the environment
# (GIT_CONFIG_COUNT and friends), never from a file.
set -euo pipefail

if [ "$#" -lt 3 ]; then
  echo "::error::fetch-commits.sh needs a directory, a remote URL and at least one commit." >&2
  exit 2
fi
DIRECTORY="$1"
REMOTE_URL="$2"
shift 2

export GIT_CONFIG_NOSYSTEM=1
export GIT_CONFIG_GLOBAL=/dev/null

if ! git init -q --template= "$DIRECTORY"; then
  echo "::error::git init of ${DIRECTORY} failed; the error is printed above." >&2
  exit 1
fi
git -C "$DIRECTORY" remote add origin "$REMOTE_URL"
if ! git -C "$DIRECTORY" fetch -q --no-tags --no-recurse-submodules --depth=1 --filter=blob:none origin "$@"; then
  echo "::error::git fetch of the commits $* failed; the error is printed above." >&2
  exit 1
fi

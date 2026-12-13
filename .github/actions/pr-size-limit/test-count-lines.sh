#!/usr/bin/env bash
# Builds a fixture repository with a main branch and a pull request, fetches the commits the
# way the action does and checks what count-lines.sh counts for each changed file.
#
# Usage: .github/actions/pr-size-limit/test-count-lines.sh
# Needs git 2.40 or later and jq. Exits non-zero when any expectation fails.
set -euo pipefail

SCRIPTS="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

export GIT_CONFIG_NOSYSTEM=1
export GIT_CONFIG_GLOBAL=/dev/null
export GIT_AUTHOR_NAME='Fixture' GIT_AUTHOR_EMAIL='fixture@example.invalid'
export GIT_COMMITTER_NAME='Fixture' GIT_COMMITTER_EMAIL='fixture@example.invalid'

ORIGIN="$WORK/origin"
git init -q -b main "$ORIGIN"
# The fixture serves partial and by-commit fetches, as GitHub does.
git -C "$ORIGIN" config uploadpack.allowFilter true
git -C "$ORIGIN" config uploadpack.allowAnySHA1InWant true
cd "$ORIGIN"

lines() { seq -f "$1 line %g" 1 "$2"; }

# The merge base: every file the pull request changes, in its old form.
printf 'def f():\n  a = 1\n  b = 2\n  return a + b\n' > reindent.py
printf 'alpha beta\ngamma delta\n' > inner.txt
printf 'one\ntwo\nthree\n' > crlf.txt
printf 'one\ntwo\nthree\n' > blank.txt
{ lines moved 10; lines kept 5; } > source.txt
lines target 5 > target.txt
lines removed 7 > removed.txt
printf '\x00\x01\x02binary' > image.bin
lines renamed 20 > old-name.txt
mkdir -p app/web sub gen .claude docs/deep notes x
printf '{}\n' > package-lock.json
printf '{}\n' > app/web/package-lock.json
printf 'old\n' > sub/yarn.lock
printf '{}\n' > .claude/settings.json
printf 'old\n' > gen/schema.ts
printf 'old\n' > headgen.txt
git add -A
git commit -q -m 'merge base'
MERGE_BASE="$(git rev-parse HEAD)"

# The pull request.
git checkout -q -b pull-request
printf 'def f():\n    a = 1\n    b = 2\n    return a + b\n' > reindent.py
printf 'alpha   beta\ngamma\tdelta  \n' > inner.txt
printf 'one\r\ntwo\r\nthree\r\n' > crlf.txt
printf '\none\n\n\ntwo\nthree\n\n' > blank.txt
lines kept 5 > source.txt
{ lines target 5; lines moved 10; } > target.txt
git rm -q removed.txt
printf '\x00\x01\x03binary' > image.bin
git mv old-name.txt new-name.txt
lines lock 30 > package-lock.json
lines lock 40 > app/web/package-lock.json
lines yarn 3 > sub/yarn.lock
lines settings 50 > .claude/settings.json
lines generated 60 > gen/schema.ts
lines head-generated 4 > headgen.txt
# A mark the pull request adds to its own .gitattributes must not exclude anything.
printf 'headgen.txt linguist-generated\n' > .gitattributes
lines doc 6 > docs/a.md
lines doc 2 > docs/deep/b.md
lines note 2 > notes/v.txt
lines note 3 > notes/v1.txt
lines note 5 > notes/v12.txt
lines map 2 > x/foomap
lines bar 1 > x/bar.txt
lines bar 1 > x/bartxt
lines space 2 > 'with space.txt'
lines newline 3 > $'new\nline.txt'
# Tests count 0; names that only resemble a test still count.
mkdir -p backend/src/test/java backend/src/testing web/__tests__ App/AppTests tests pkg/testdata
lines test 7 > backend/src/test/java/FooTest.java
lines test 7 > pkg/x_test.go
lines test 7 > pkg/testdata/input.json
lines test 7 > web/a.test.ts
lines test 7 > web/b.spec.tsx
lines test 7 > web/__tests__/c.js
lines test 7 > App/AppTests/D.swift
lines test 7 > App/ETests.swift
lines test 7 > tests/test_f.py
lines test 7 > tests/conftest.py
lines code 1 > backend/src/testing/Helper.java
lines code 1 > pkg/contest.go
lines code 1 > web/latest.ts
git add -A
git commit -q -m 'pull request'
HEAD_COMMIT="$(git rev-parse HEAD)"

# Main moves on after the pull request branched: its .gitattributes is the one that counts.
git checkout -q main
printf 'gen/** linguist-generated\nsub/yarn.lock -linguist-generated\n' > .gitattributes
git add .gitattributes
git commit -q -m 'main marks generated code'
MAIN_TIP="$(git rev-parse HEAD)"
cd "$WORK"

"$SCRIPTS/fetch-commits.sh" "$WORK/measured" "file://$ORIGIN" "$MERGE_BASE" "$HEAD_COMMIT" "$MAIN_TIP"
if [ "$(git -C "$WORK/measured" rev-parse --is-shallow-repository)" != 'true' ]; then
  echo "FAIL: the fetch is expected to be shallow" >&2
  exit 1
fi

# `?` makes the preceding character optional, as in GitHub's `paths:` filter: `v1?` matches
# `v` and `v1` but not `v12`, and `.?` after an escaped dot matches with or without the dot.
EXCLUDE_PATHS=$'  docs/*.md\n\nnotes/v1?.txt\nx/bar.?txt\n' \
  "$SCRIPTS/count-lines.sh" "$WORK/measured" "$MERGE_BASE" "$HEAD_COMMIT" "$MAIN_TIP" > "$WORK/files.json"

FAILURES=0
# expect <path> <lines> <reason or empty>: the file is listed with those counted lines and reason.
expect() {
  local actual
  actual="$(jq -c --arg path "$1" '[.[] | select(.path == $path) | {lines, reason}]' "$WORK/files.json")"
  local wanted
  wanted="$(jq -cn --argjson lines "$2" --arg reason "$3" '[{lines: $lines, reason: (if $reason == "" then null else $reason end)}]')"
  if [ "$actual" != "$wanted" ]; then
    echo "FAIL: $(printf '%q' "$1"): expected ${wanted}, got ${actual}" >&2
    FAILURES=$((FAILURES + 1))
  fi
}
# absent <path>: the diff leaves the file out, so it counts 0.
absent() {
  if jq -e --arg path "$1" 'any(.[]; .path == $path)' "$WORK/files.json" > /dev/null; then
    echo "FAIL: $1 is expected to be absent from the count" >&2
    FAILURES=$((FAILURES + 1))
  fi
}

absent reindent.py
absent inner.txt
absent crlf.txt
absent blank.txt
expect source.txt 10 ''
expect target.txt 10 ''
absent removed.txt
expect image.bin 0 ''
expect new-name.txt 0 ''
expect package-lock.json 0 'built-in: **/package-lock.json'
expect app/web/package-lock.json 0 'built-in: **/package-lock.json'
expect sub/yarn.lock 4 ''
expect .claude/settings.json 0 'built-in: .claude/**'
expect gen/schema.ts 0 'attribute: linguist-generated'
expect headgen.txt 5 ''
expect .gitattributes 1 ''
expect docs/a.md 0 'input: docs/*.md'
expect docs/deep/b.md 2 ''
expect notes/v.txt 0 'input: notes/v1?.txt'
expect notes/v1.txt 0 'input: notes/v1?.txt'
expect notes/v12.txt 5 ''
expect x/foomap 2 ''
expect x/bar.txt 0 'input: x/bar.?txt'
expect x/bartxt 0 'input: x/bar.?txt'
expect 'with space.txt' 2 ''
expect $'new\nline.txt' 3 ''
expect backend/src/test/java/FooTest.java 0 'built-in: **/src/test/**'
expect pkg/x_test.go 0 'built-in: **/*_test.go'
expect pkg/testdata/input.json 0 'built-in: **/testdata/**'
expect web/a.test.ts 0 'built-in: **/*.test.ts'
expect web/b.spec.tsx 0 'built-in: **/*.spec.tsx'
expect web/__tests__/c.js 0 'built-in: **/__tests__/**'
expect App/AppTests/D.swift 0 'built-in: **/*Tests/**'
expect App/ETests.swift 0 'built-in: **/*Tests.swift'
expect tests/test_f.py 0 'built-in: **/test_*.py'
expect tests/conftest.py 0 'built-in: **/tests/**'
expect backend/src/testing/Helper.java 1 ''
expect pkg/contest.go 1 ''
expect web/latest.ts 1 ''

if [ "$(jq '[.[] | select(.path == "image.bin")][0].binary' "$WORK/files.json")" != 'true' ]; then
  echo "FAIL: image.bin is expected to be reported as binary" >&2
  FAILURES=$((FAILURES + 1))
fi

TOTAL="$(jq '[.[].lines] | add' "$WORK/files.json")"
FILES="$(jq 'length' "$WORK/files.json")"
if [ "$TOTAL" != 47 ] || [ "$FILES" != 34 ]; then
  echo "FAIL: expected 47 counted lines over 34 files, got ${TOTAL} over ${FILES}" >&2
  FAILURES=$((FAILURES + 1))
fi

if [ "$FAILURES" -gt 0 ]; then
  echo "${FAILURES} expectation(s) failed. Counted files:" >&2
  jq -c '.[]' "$WORK/files.json" >&2
  exit 1
fi
echo "PASS: ${FILES} files, ${TOTAL} counted lines"

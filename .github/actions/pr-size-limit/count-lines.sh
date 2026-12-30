#!/usr/bin/env bash
# Counts the lines of a pull request a reviewer has to read, per changed file.
#
# Usage: count-lines.sh <repository> <merge-base> <head> <main-tip>
# Environment: EXCLUDE_PATHS, globs one per line that count 0 on top of the built-in list.
# Prints a JSON array to stdout, one object per changed file:
#   {"path", "added", "deleted", "lines", "binary", "reason"}
# `lines` is what the file adds to the total; `reason` names why an excluded file counts 0
# ("attribute: linguist-generated", "built-in: <glob>", "input: <glob>") and is null otherwise.
#
# The repository holds the three commits as data only: nothing is checked out, so no hook,
# filter or diff driver of the pull request runs, and attributes come only from <main-tip>.
# File names are attacker-controlled on a fork, so they travel NUL-separated and are never
# printed to the log, where a crafted name could pass for a workflow command.
set -euo pipefail

if [ "$#" -ne 4 ]; then
  echo "::error::count-lines.sh needs 4 arguments: <repository> <merge-base> <head> <main-tip>." >&2
  exit 2
fi
REPOSITORY="$1"
MERGE_BASE="$2"
HEAD="$3"
MAIN_TIP="$4"

# The runner's own git configuration must not change the count: no global diff driver,
# textconv or attributes file.
export GIT_CONFIG_NOSYSTEM=1
export GIT_CONFIG_GLOBAL=/dev/null

# Files whose diff no person reads line by line: lockfiles, snapshots, minified and map files,
# vendored code, and the agent configuration Skills delivers as a signed release. Tests and their
# fixtures count 0 as well, so that the limit measures the code a change ships and a feature
# keeps its tests in the same pull request. A repository takes a path back out of this list
# with -linguist-generated or -linguist-vendored on main.
BUILT_IN_EXCLUDES=(
  '**/package-lock.json'
  '**/npm-shrinkwrap.json'
  '**/yarn.lock'
  '**/pnpm-lock.yaml'
  '**/bun.lock'
  '**/bun.lockb'
  '**/go.sum'
  '**/Cargo.lock'
  '**/poetry.lock'
  '**/uv.lock'
  '**/Gemfile.lock'
  '**/composer.lock'
  '**/.terraform.lock.hcl'
  '**/__snapshots__/**'
  '**/*.snap'
  '**/*.min.js'
  '**/*.min.css'
  '**/*.map'
  '**/vendor/**'
  '.agents/**'
  '.claude/**'
  '.skills/**'
  # Tests: Maven and Gradle source sets, Go, JavaScript and TypeScript, Swift, Python, and the
  # directories that hold tests, test data and fixtures.
  '**/src/test/**'
  '**/src/androidTest/**'
  '**/*_test.go'
  '**/*.test.ts'
  '**/*.test.tsx'
  '**/*.test.js'
  '**/*.test.jsx'
  '**/*.spec.ts'
  '**/*.spec.tsx'
  '**/*.spec.js'
  '**/*.spec.jsx'
  '**/__tests__/**'
  '**/*Tests.swift'
  '**/*Tests/**'
  '**/test_*.py'
  '**/*_test.py'
  '**/tests/**'
  '**/testdata/**'
  '**/fixtures/**'
)

# Translates a glob in GitHub's `paths:` syntax into an anchored POSIX extended regex:
# `*` stays within a directory, `**` crosses directories, `**/` also matches the root and
# `?` makes the preceding character optional (zero or one of it), as GitHub's filter does.
# A `?` with nothing before it and every other character are literal.
glob_to_ere() {
  local glob="$1" ere='' last='' i=0 c token
  while [ "$i" -lt "${#glob}" ]; do
    c="${glob:i:1}"
    if [ "${glob:i:3}" = '**/' ]; then
      token='(.*/)?'
      i=$((i + 3))
    elif [ "${glob:i:2}" = '**' ]; then
      token='.*'
      i=$((i + 2))
    elif [ "$c" = '*' ]; then
      token='[^/]*'
      i=$((i + 1))
    elif [ "$c" = '?' ] && [ -n "$last" ]; then
      # The quantifier applies to the whole preceding token, so the token stays the last one.
      last="(${last})?"
      i=$((i + 1))
      continue
    else
      case "$c" in
        '.' | '[' | '(' | ')' | '{' | '+' | '?' | '^' | '$' | '|' | "\\") token="\\$c" ;;
        *) token="$c" ;;
      esac
      i=$((i + 1))
    fi
    ere+="$last"
    last="$token"
  done
  printf '^%s%s$' "$ere" "$last"
}

INPUT_EXCLUDES=()
while IFS= read -r line; do
  line="${line#"${line%%[![:space:]]*}"}"
  line="${line%"${line##*[![:space:]]}"}"
  if [ -n "$line" ]; then INPUT_EXCLUDES+=("$line"); fi
done <<< "${EXCLUDE_PATHS:-}"

# Every exclusion glob with its regex and its source, compiled once, so that each file costs
# only the regex matches. The built-in list comes first, so its reason is the one shown.
EXCLUDE_GLOBS=()
EXCLUDE_REGEXES=()
EXCLUDE_SOURCES=()
for glob in "${BUILT_IN_EXCLUDES[@]}"; do
  EXCLUDE_GLOBS+=("$glob"); EXCLUDE_REGEXES+=("$(glob_to_ere "$glob")"); EXCLUDE_SOURCES+=('built-in')
done
for glob in "${INPUT_EXCLUDES[@]}"; do
  EXCLUDE_GLOBS+=("$glob"); EXCLUDE_REGEXES+=("$(glob_to_ere "$glob")"); EXCLUDE_SOURCES+=('input')
done

# Sets MATCHED to "<source>: <glob>" for the first exclusion glob that matches the path and
# returns 1 when none does. With "skip-built-in" as the second argument only the caller's
# globs are tried.
first_exclusion() {
  local path="$1" mode="${2:-}" index
  for index in "${!EXCLUDE_GLOBS[@]}"; do
    if [ "$mode" = 'skip-built-in' ] && [ "${EXCLUDE_SOURCES[$index]}" = 'built-in' ]; then
      continue
    fi
    if [[ "$path" =~ ${EXCLUDE_REGEXES[$index]} ]]; then
      MATCHED="${EXCLUDE_SOURCES[$index]}: ${EXCLUDE_GLOBS[$index]}"
      return 0
    fi
  done
  return 1
}

WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT

# Removed files and files changed only in whitespace or blank lines are absent from the
# output, so they count 0. Renames keep the new path.
if ! git -C "$REPOSITORY" diff --numstat -z -M --diff-filter=d --ignore-all-space --ignore-blank-lines \
    --no-ext-diff --no-textconv "$MERGE_BASE" "$HEAD" > "$WORK/numstat"; then
  echo "::error::git diff between the merge base ${MERGE_BASE} and the head ${HEAD} failed; the error is printed above." >&2
  exit 1
fi

PATHS=()
ADDED=()
DELETED=()
while IFS= read -r -d '' record; do
  added="${record%%$'\t'*}"
  rest="${record#*$'\t'}"
  deleted="${rest%%$'\t'*}"
  path="${rest#*$'\t'}"
  if [ -z "$path" ]; then
    # A rename: the old and the new path follow as two more NUL-terminated fields.
    IFS= read -r -d '' _old_path
    IFS= read -r -d '' path
  fi
  PATHS+=("$path")
  ADDED+=("$added")
  DELETED+=("$deleted")
done < "$WORK/numstat"

declare -A GENERATED=()
declare -A VENDORED=()
if [ "${#PATHS[@]}" -gt 0 ]; then
  if ! printf '%s\0' "${PATHS[@]}" \
      | git -C "$REPOSITORY" check-attr -z --stdin --source="$MAIN_TIP" linguist-generated linguist-vendored \
      > "$WORK/attributes"; then
    echo "::error::git check-attr could not read the .gitattributes of main at ${MAIN_TIP}; the error is printed above." >&2
    exit 1
  fi
  while IFS= read -r -d '' path && IFS= read -r -d '' attribute && IFS= read -r -d '' value; do
    if [ "$attribute" = 'linguist-generated' ]; then
      GENERATED["$path"]="$value"
    else
      VENDORED["$path"]="$value"
    fi
  done < "$WORK/attributes"
fi

# `set` comes from `linguist-generated`, `true` from `linguist-generated=true`; `unset` and
# `false` are the explicit unmark that takes a path out of the built-in list.
is_set() { [ "$1" = 'set' ] || [ "$1" = 'true' ]; }
is_unset() { [ "$1" = 'unset' ] || [ "$1" = 'false' ]; }

: > "$WORK/records"
for index in "${!PATHS[@]}"; do
  path="${PATHS[$index]}"
  generated="${GENERATED[$path]:-unspecified}"
  vendored="${VENDORED[$path]:-unspecified}"
  reason=''
  if is_set "$generated"; then
    reason='attribute: linguist-generated'
  elif is_set "$vendored"; then
    reason='attribute: linguist-vendored'
  elif is_unset "$generated" || is_unset "$vendored"; then
    if first_exclusion "$path" skip-built-in; then reason="$MATCHED"; fi
  elif first_exclusion "$path"; then
    reason="$MATCHED"
  fi
  printf '%s\0%s\0%s\0%s\0' "$path" "${ADDED[$index]}" "${DELETED[$index]}" "$reason" >> "$WORK/records"
done

# A binary file shows `-` for both counts and counts 0, as does a rename without edits.
jq -n --rawfile records "$WORK/records" '
  ($records | split("\u0000") | .[:-1]) as $fields
  | [range(0; $fields | length; 4) as $i
      | ($fields[$i + 1] == "-") as $binary
      | (if $binary then 0 else ($fields[$i + 1] | tonumber) end) as $added
      | (if $binary then 0 else ($fields[$i + 2] | tonumber) end) as $deleted
      | (if $fields[$i + 3] == "" then null else $fields[$i + 3] end) as $reason
      | {
          path: $fields[$i],
          added: $added,
          deleted: $deleted,
          lines: (if $reason == null then $added + $deleted else 0 end),
          binary: $binary,
          reason: $reason
        }]'

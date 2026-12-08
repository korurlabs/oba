import type { KeySequenceKind, KeySequencePrefix } from "../schemas";

/** The prefix in force for `kind`, or an empty string while it is unknown. */
export function prefixOf(prefixes: KeySequencePrefix[] | undefined, kind: KeySequenceKind) {
  return prefixes?.find((entry) => entry.kind === kind)?.prefix ?? "";
}

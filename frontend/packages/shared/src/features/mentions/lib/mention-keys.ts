import { mentionKeySchema, type MentionKey } from "../schemas";

/**
 * The items as they can be sent to the server: each one once, in a fixed order,
 * so that the same set of items always gives the same cache key.
 *
 * An item with an unknown type or a malformed id is dropped, because the server
 * refuses the whole request for one such item. It then stays unresolved, like
 * an item the member cannot read. Ids are compared in lower case, since a UUID
 * is the same in either case.
 */
export function uniqueMentionKeys(items: readonly MentionKey[]): MentionKey[] {
  const unique = new Map<string, MentionKey>();
  for (const item of items) {
    const parsed = mentionKeySchema.safeParse(item);
    if (!parsed.success) {
      continue;
    }
    const key: MentionKey = { type: parsed.data.type, id: parsed.data.id.toLowerCase() };
    unique.set(`${key.type}:${key.id}`, key);
  }
  return [...unique.values()].sort(
    (a, b) => compareText(a.type, b.type) || compareText(a.id, b.id)
  );
}

/** Compares by code unit, so that the order does not depend on the viewer's locale. */
function compareText(a: string, b: string): number {
  if (a === b) {
    return 0;
  }
  return a < b ? -1 : 1;
}

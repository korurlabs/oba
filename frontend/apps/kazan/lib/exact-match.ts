/**
 * The one item a list read through an exact filter (`?key=` of the tickets,
 * `?slug=` of the boards) answered, or null when it answered none: a missing
 * item and one the reader may not see read alike.
 *
 * The filters ignore case, so a list holds two items only when their values
 * differ in case alone. The item spelled as asked then wins; with none such
 * the value is ambiguous and reads as not found rather than as a guess.
 */
export function exactMatch<T>(
  items: readonly T[] | null | undefined,
  value: string,
  valueOf: (item: T) => string,
): T | null {
  if (!items || items.length === 0) return null;
  if (items.length === 1) return items[0] ?? null;
  return items.find((item) => valueOf(item) === value) ?? null;
}

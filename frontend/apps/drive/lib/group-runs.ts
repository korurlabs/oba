/**
 * Splits a sorted list into runs of rows with the same label, keeping its
 * order, so the headings never disagree with the server's sorting.
 */
export function groupRuns<T>(
  items: readonly T[],
  labelOf: (item: T) => string
): { label: string; items: T[] }[] {
  const groups: { label: string; items: T[] }[] = [];
  for (const item of items) {
    const label = labelOf(item);
    const last = groups[groups.length - 1];
    if (last?.label === label) last.items.push(item);
    else groups.push({ label, items: [item] });
  }
  return groups;
}

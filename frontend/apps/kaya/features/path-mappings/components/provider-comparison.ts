import {
  AgentProviderSchema,
  type AgentProvider,
  type SourceKind,
  type ProviderComparisonResponse,
  type ProviderDeliveryMethod,
  type ProviderDeliveryResponse,
} from "../schemas";

/** The providers the page shows when none is chosen: the two whose reads were checked. */
export const DEFAULT_PROVIDERS: readonly AgentProvider[] = ["CLAUDE_CODE", "CODEX"];

/** What narrows the rows; the URL keeps every field. */
export type ComparisonFilters = {
  providers: readonly AgentProvider[];
  kinds: readonly SourceKind[];
  delivery: readonly ProviderDeliveryMethod[];
  /** Keeps only the rows where the shown providers differ. */
  diff: boolean;
  search: string;
};

/** The provider columns in view: the chosen providers, else Claude Code and Codex, always in the server's order. */
export function shownProviders(chosen: readonly AgentProvider[]): AgentProvider[] {
  const wanted = chosen.length > 0 ? chosen : DEFAULT_PROVIDERS;
  return AgentProviderSchema.options.filter((provider: AgentProvider) => wanted.includes(provider));
}

/** How the row's source reaches one provider; undefined only when the server left the provider out. */
export function cellOf(
  row: ProviderComparisonResponse,
  provider: AgentProvider
): ProviderDeliveryResponse | undefined {
  return row.providers.find((cell: ProviderDeliveryResponse) => cell.provider === provider);
}

/** Whether the shown providers get the source differently, by how it reaches them or at which path. */
export function rowDiffers(
  row: ProviderComparisonResponse,
  providers: readonly AgentProvider[]
): boolean {
  const keys = new Set<string>();
  for (const provider of providers) {
    const cell = cellOf(row, provider);
    keys.add(cell ? `${cell.delivery}\u0000${cell.path ?? ""}` : "");
  }
  return keys.size > 1;
}

/** Whether "Only differences" can apply: comparing needs two shown providers at least. */
export function canCompare(providers: readonly AgentProvider[]): boolean {
  return providers.length >= 2;
}

/**
 * The rows the filters keep, in the server's order. A row stays when its kind
 * is chosen (or none is), when a shown provider gets it in a chosen way (or none
 * is chosen), when, with `diff` and two shown providers or more, the shown providers
 * get it differently, and when the search, ignoring case, is in its source
 * or in a shown provider's path. The answer is one unpaged list of about twenty
 * rows, so it is narrowed in the browser.
 */
export function filterComparisonRows(
  rows: readonly ProviderComparisonResponse[],
  filters: ComparisonFilters
): ProviderComparisonResponse[] {
  const providers = shownProviders(filters.providers);
  const needle = filters.search.trim().toLowerCase();
  const diff = filters.diff && canCompare(providers);
  return rows.filter((row: ProviderComparisonResponse) => {
    if (filters.kinds.length > 0 && !filters.kinds.includes(row.kind)) return false;
    const cells: ProviderDeliveryResponse[] = [];
    for (const provider of providers) {
      const cell = cellOf(row, provider);
      if (cell) cells.push(cell);
    }
    if (
      filters.delivery.length > 0 &&
      !cells.some((cell: ProviderDeliveryResponse) => filters.delivery.includes(cell.delivery))
    ) {
      return false;
    }
    if (diff && !rowDiffers(row, providers)) return false;
    if (needle === "") return true;
    if (row.source.toLowerCase().includes(needle)) return true;
    return cells.some((cell: ProviderDeliveryResponse) =>
      (cell.path ?? "").toLowerCase().includes(needle)
    );
  });
}

/** Whether anything narrows the rows, so an empty result offers to clear it. */
export function hasActiveFilter(filters: ComparisonFilters): boolean {
  return (
    filters.providers.length > 0 ||
    filters.kinds.length > 0 ||
    filters.delivery.length > 0 ||
    filters.diff ||
    filters.search.trim() !== ""
  );
}

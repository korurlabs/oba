import {
  AgentToolSchema,
  type AgentTool,
  type SourceKind,
  type ToolComparisonResponse,
  type ToolDelivery,
  type ToolDeliveryResponse,
} from "../schemas";

/** The tools the page shows when none is chosen: the two whose reads were checked. */
export const DEFAULT_TOOLS: readonly AgentTool[] = ["CLAUDE_CODE", "CODEX"];

/** What narrows the rows; the URL keeps every field. */
export type ComparisonFilters = {
  tools: readonly AgentTool[];
  kinds: readonly SourceKind[];
  delivery: readonly ToolDelivery[];
  /** Keeps only the rows where the shown tools differ. */
  diff: boolean;
  search: string;
};

/** The tool columns in view: the chosen tools, else Claude Code and Codex, always in the server's order. */
export function shownTools(chosen: readonly AgentTool[]): AgentTool[] {
  const wanted = chosen.length > 0 ? chosen : DEFAULT_TOOLS;
  return AgentToolSchema.options.filter((tool: AgentTool) => wanted.includes(tool));
}

/** How the row's source reaches one tool; undefined only when the server left the tool out. */
export function cellOf(
  row: ToolComparisonResponse,
  tool: AgentTool
): ToolDeliveryResponse | undefined {
  return row.tools.find((cell: ToolDeliveryResponse) => cell.tool === tool);
}

/** Whether the shown tools get the source differently, by how it reaches them or at which path. */
export function rowDiffers(row: ToolComparisonResponse, tools: readonly AgentTool[]): boolean {
  const keys = new Set<string>();
  for (const tool of tools) {
    const cell = cellOf(row, tool);
    keys.add(cell ? `${cell.delivery}\u0000${cell.path ?? ""}` : "");
  }
  return keys.size > 1;
}

/** Whether "Only differences" can apply: comparing needs two shown tools at least. */
export function canCompare(tools: readonly AgentTool[]): boolean {
  return tools.length >= 2;
}

/**
 * The rows the filters keep, in the server's order. A row stays when its kind
 * is chosen (or none is), when a shown tool gets it in a chosen way (or none
 * is chosen), when, with `diff` and two shown tools or more, the shown tools
 * get it differently, and when the search, ignoring case, is in its source
 * or in a shown tool's path. The answer is one unpaged list of about twenty
 * rows, so it is narrowed in the browser.
 */
export function filterComparisonRows(
  rows: readonly ToolComparisonResponse[],
  filters: ComparisonFilters
): ToolComparisonResponse[] {
  const tools = shownTools(filters.tools);
  const needle = filters.search.trim().toLowerCase();
  const diff = filters.diff && canCompare(tools);
  return rows.filter((row: ToolComparisonResponse) => {
    if (filters.kinds.length > 0 && !filters.kinds.includes(row.kind)) return false;
    const cells: ToolDeliveryResponse[] = [];
    for (const tool of tools) {
      const cell = cellOf(row, tool);
      if (cell) cells.push(cell);
    }
    if (
      filters.delivery.length > 0 &&
      !cells.some((cell: ToolDeliveryResponse) => filters.delivery.includes(cell.delivery))
    ) {
      return false;
    }
    if (diff && !rowDiffers(row, tools)) return false;
    if (needle === "") return true;
    if (row.source.toLowerCase().includes(needle)) return true;
    return cells.some((cell: ToolDeliveryResponse) =>
      (cell.path ?? "").toLowerCase().includes(needle)
    );
  });
}

/** Whether anything narrows the rows, so an empty result offers to clear it. */
export function hasActiveFilter(filters: ComparisonFilters): boolean {
  return (
    filters.tools.length > 0 ||
    filters.kinds.length > 0 ||
    filters.delivery.length > 0 ||
    filters.diff ||
    filters.search.trim() !== ""
  );
}

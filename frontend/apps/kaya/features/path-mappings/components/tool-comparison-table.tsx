import { ArrowRight } from "lucide-react";

import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";

import {
  ToolDeliverySchema,
  type AgentTool,
  type ToolComparisonResponse,
  type ToolDelivery,
  type ToolDeliveryResponse,
} from "../schemas";
import { cellOf } from "./tool-comparison";
import { DELIVERY_LABELS, TOOL_LABELS } from "./tool-labels";

export type ToolComparisonTableProps = {
  rows: readonly ToolComparisonResponse[];
  /** The tool columns, left to right, in the server's order. */
  tools: readonly AgentTool[];
};

/** The column heading of a tool, led by the arrow that reads the row from the source onwards. */
function ToolHead({ tool }: { tool: AgentTool }) {
  return (
    <TableHead>
      <span className="inline-flex items-center gap-2">
        <ArrowRight aria-hidden className="text-muted-foreground size-3.5" />
        {TOOL_LABELS[tool]}
      </span>
    </TableHead>
  );
}

/** The source, and the number of its files in the scope beside it; no number when it is unknown. */
function SourceCell({ row }: { row: ToolComparisonResponse }) {
  const count = row.count ?? null;
  return (
    <TableCell className="whitespace-normal">
      <span className="font-mono text-xs break-all">{row.source}</span>
      {count !== null && (
        <span className="text-muted-foreground ml-1.5 text-xs tabular-nums">
          <span aria-hidden>({count})</span>
          <span className="sr-only">{count === 1 ? "1 file" : `${count} files`}</span>
        </span>
      )}
    </TableCell>
  );
}

/**
 * How the source reaches one tool: the path the tool opens and the word for
 * how it gets there; for a source the tool does not read, "not read" and why.
 */
function DeliveryCell({ cell }: { cell: ToolDeliveryResponse | undefined }) {
  if (!cell) {
    return (
      <TableCell>
        <span className="text-muted-foreground">-</span>
      </TableCell>
    );
  }
  const word = DELIVERY_LABELS[cell.delivery];
  const path = cell.path ?? null;
  const note = cell.note ?? null;
  if (cell.delivery === "NOT_READ" || path === null) {
    return (
      <TableCell className="whitespace-normal">
        <span className="text-muted-foreground text-sm">
          {DELIVERY_LABELS.NOT_READ.label}
          {note !== null && ` (${note})`}
        </span>
      </TableCell>
    );
  }
  return (
    <TableCell className="whitespace-normal">
      <span className="flex flex-col gap-0.5">
        <span>
          <span className="font-mono text-xs break-all">{path}</span>
          <span aria-hidden className="text-muted-foreground mx-1.5">
            ·
          </span>
          <span className="text-sm" title={word.description}>
            {word.label}
          </span>
        </span>
        {note !== null && <span className="text-muted-foreground text-xs">{note}</span>}
      </span>
    </TableCell>
  );
}

/** What each delivery word means, once below the table rather than in every cell. */
export function DeliveryLegend() {
  return (
    <dl className="text-muted-foreground grid grid-cols-[auto_1fr] gap-x-3 gap-y-0.5 text-xs">
      {ToolDeliverySchema.options.map((delivery: ToolDelivery) => (
        <div key={delivery} className="contents">
          <dt className="text-foreground">{DELIVERY_LABELS[delivery].label}</dt>
          <dd>{DELIVERY_LABELS[delivery].description}</dd>
        </div>
      ))}
    </dl>
  );
}

/**
 * One row per source under `.agents/`, read left to right: the source with
 * its file count, then for each shown tool the path it opens and how the
 * source gets there.
 */
export function ToolComparisonTable({ rows, tools }: ToolComparisonTableProps) {
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>In .agents/ (source)</TableHead>
          {tools.map((tool: AgentTool) => (
            <ToolHead key={tool} tool={tool} />
          ))}
        </TableRow>
      </TableHeader>
      <TableBody>
        {rows.map((row: ToolComparisonResponse) => (
          <TableRow key={`${row.kind}:${row.source}`} className="align-top">
            <SourceCell row={row} />
            {tools.map((tool: AgentTool) => (
              <DeliveryCell key={tool} cell={cellOf(row, tool)} />
            ))}
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

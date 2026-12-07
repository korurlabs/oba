import { ArrowRight } from "lucide-react";

import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";

import {
  ProviderDeliveryMethodSchema,
  type AgentProvider,
  type ProviderComparisonResponse,
  type ProviderDeliveryMethod,
  type ProviderDeliveryResponse,
} from "../schemas";
import { cellOf } from "./provider-comparison";
import { DELIVERY_LABELS, PROVIDER_LABELS } from "./provider-labels";

export type ProviderComparisonTableProps = {
  rows: readonly ProviderComparisonResponse[];
  /** The provider columns, left to right, in the server's order. */
  providers: readonly AgentProvider[];
};

/** The column heading of a provider, led by the arrow that reads the row from the source onwards. */
function ProviderHead({ provider }: { provider: AgentProvider }) {
  return (
    <TableHead>
      <span className="inline-flex items-center gap-2">
        <ArrowRight aria-hidden className="text-muted-foreground size-3.5" />
        {PROVIDER_LABELS[provider]}
      </span>
    </TableHead>
  );
}

/** The source, and the number of its files in the scope beside it; no number when it is unknown. */
function SourceCell({ row }: { row: ProviderComparisonResponse }) {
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
 * How the source reaches one provider: the path the provider opens and the word for
 * how it gets there; for a source the provider does not read, "not read" and why.
 */
function DeliveryCell({ cell }: { cell: ProviderDeliveryResponse | undefined }) {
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
      {ProviderDeliveryMethodSchema.options.map((delivery: ProviderDeliveryMethod) => (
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
 * its file count, then for each shown provider the path it opens and how the
 * source gets there.
 */
export function ProviderComparisonTable({ rows, providers }: ProviderComparisonTableProps) {
  return (
    <Table>
      <TableHeader>
        <TableRow>
          <TableHead>In .agents/ (source)</TableHead>
          {providers.map((provider: AgentProvider) => (
            <ProviderHead key={provider} provider={provider} />
          ))}
        </TableRow>
      </TableHeader>
      <TableBody>
        {rows.map((row: ProviderComparisonResponse) => (
          <TableRow key={`${row.kind}:${row.source}`} className="align-top">
            <SourceCell row={row} />
            {providers.map((provider: AgentProvider) => (
              <DeliveryCell key={provider} cell={cellOf(row, provider)} />
            ))}
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

import type { ReactNode } from "react";
import { CheckSquare, Square } from "lucide-react";

import { Badge } from "@oba/ui/sky/badge";
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from "@oba/ui/sky/table";
import { Markdown } from "@/components/common/markdown";
import { showHiddenCharacters } from "@/components/common/markdown-blocks";

import type { PlanHandoffResponse, PlanKind } from "../schemas";
import {
  parsePlanOutline,
  type OutlineStep,
  type OutlineStory,
  type PlanOutline,
  type SessionOutline,
  type SpecOutline,
  type StoryCriterion,
  type UnitRow,
  type UnitTable,
} from "./plan-outline";
import { unitStatus } from "./plan-detail-data";

const STATUS_VARIANTS: Readonly<Record<string, "success" | "warning" | "error">> = {
  DONE: "success",
  PARTIAL: "warning",
  BLOCKED: "error",
};

function OutlineSection({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="flex flex-col gap-2" aria-label={title}>
      <h3 className="text-base font-semibold">{title}</h3>
      {children}
    </section>
  );
}

/** A section of the outline, left out when the plan does not have it. */
function TextSection({ title, text }: { title: string; text: string | null }) {
  if (text === null) return null;
  return (
    <OutlineSection title={title}>
      <Markdown source={text} />
    </OutlineSection>
  );
}

/** A handoff's status as a badge with its word, so it does not rest on colour. */
export function HandoffStatusBadge({ status }: { status: string | null | undefined }) {
  if (!status) return <Badge variant="muted">No status line</Badge>;
  return <Badge variant={STATUS_VARIANTS[status] ?? "muted"}>{status}</Badge>;
}

function SessionOutlineView({ outline }: { outline: SessionOutline }) {
  return (
    <div className="flex flex-col gap-6">
      <TextSection title="Goal" text={outline.goal} />
      {outline.steps !== null && (
        <OutlineSection title="Steps">
          <ol className="flex flex-col gap-3">
            {outline.steps.map((step: OutlineStep) => (
              <li key={step.number} className="flex gap-3">
                <span className="text-muted-foreground w-6 shrink-0 text-right text-sm tabular-nums">
                  {step.number}.
                </span>
                <div className="flex min-w-0 flex-col gap-1">
                  <Markdown source={step.text} />
                  {step.paths.length > 0 && (
                    <ul className="flex flex-wrap gap-1" aria-label="Files">
                      {step.paths.map((path: string) => (
                        <li key={path}>
                          <code className="bg-muted rounded px-1 py-0.5 font-mono text-xs break-all">
                            {path}
                          </code>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              </li>
            ))}
          </ol>
        </OutlineSection>
      )}
      <TextSection title="Verification" text={outline.verification} />
      <TextSection title="Risks" text={outline.risks} />
    </div>
  );
}

function Checkbox({ checked, label }: { checked: boolean; label: string }) {
  const Icon = checked ? CheckSquare : Square;
  return (
    <span className="mt-0.5 shrink-0" role="img" aria-label={label}>
      <Icon className="text-muted-foreground size-4" aria-hidden />
    </span>
  );
}

function Stories({ stories }: { stories: readonly OutlineStory[] }) {
  return (
    <ol className="flex flex-col gap-4">
      {stories.map((story: OutlineStory, index: number) => (
        <li key={story.id ?? index} className="flex flex-col gap-1.5">
          <p className="text-sm">
            {story.id && <span className="mr-1.5 font-semibold">{story.id}.</span>}
            {story.text}
          </p>
          {story.criteria.length > 0 && (
            <ul className="flex flex-col gap-1 pl-1">
              {story.criteria.map((criterion: StoryCriterion, at: number) => (
                <li key={at} className="flex items-start gap-2 text-sm">
                  <Checkbox
                    checked={criterion.checked}
                    label={criterion.checked ? "Met" : "Not checked yet"}
                  />
                  <Markdown source={criterion.text} />
                </li>
              ))}
            </ul>
          )}
        </li>
      ))}
    </ol>
  );
}

function Units({
  units,
  handoffs,
}: {
  units: UnitTable;
  handoffs: readonly PlanHandoffResponse[];
}) {
  return (
    <div className="flex flex-col gap-3">
      <div className="rounded-md border">
        <Table>
          <TableHeader>
            <TableRow>
              {units.headers.map((header: string, index: number) => (
                <TableHead key={index}>{header}</TableHead>
              ))}
              <TableHead>Status</TableHead>
            </TableRow>
          </TableHeader>
          <TableBody>
            {units.rows.map((row: UnitRow, index: number) => {
              const status = unitStatus(handoffs, row.number);
              return (
                <TableRow key={index} className="align-top">
                  {units.headers.map((_header: string, column: number) => (
                    <TableCell key={column} className="max-w-xs break-words whitespace-normal">
                      <Markdown source={row.cells[column] ?? ""} />
                    </TableCell>
                  ))}
                  <TableCell className="whitespace-nowrap">
                    {status.handoff === null ? (
                      <span className="text-muted-foreground text-sm">{status.text}</span>
                    ) : (
                      <HandoffStatusBadge status={status.handoff.status} />
                    )}
                  </TableCell>
                </TableRow>
              );
            })}
          </TableBody>
        </Table>
      </div>
      {units.notes !== "" && <Markdown source={units.notes} />}
    </div>
  );
}

/** The feature's handoffs, left out while there is none. */
function FeatureHandoffs({ handoffs }: { handoffs: readonly PlanHandoffResponse[] }) {
  if (handoffs.length === 0) return null;
  return (
    <OutlineSection title="Handoffs of the feature">
      <ul className="flex flex-col gap-1.5">
        {handoffs.map((handoff: PlanHandoffResponse) => (
          <li key={handoff.path} className="flex flex-wrap items-center gap-2 text-sm">
            <HandoffStatusBadge status={handoff.status} />
            <code className="font-mono text-xs break-all">{handoff.path}</code>
            {handoff.unitNumber != null && (
              <span className="text-muted-foreground text-xs">unit {handoff.unitNumber}</span>
            )}
          </li>
        ))}
      </ul>
    </OutlineSection>
  );
}

function SpecOutlineView({
  outline,
  handoffs,
}: {
  outline: SpecOutline;
  handoffs: readonly PlanHandoffResponse[];
}) {
  return (
    <div className="flex flex-col gap-6">
      <TextSection title="Summary" text={outline.summary} />
      {outline.stories !== null && (
        <OutlineSection title="User stories">
          <Stories stories={outline.stories} />
        </OutlineSection>
      )}
      {outline.units !== null && (
        <OutlineSection title="Implementation units">
          <Units units={outline.units} handoffs={handoffs} />
        </OutlineSection>
      )}
      <FeatureHandoffs handoffs={handoffs} />
      {outline.assumptions !== null && (
        <OutlineSection title="Assumptions to confirm">
          <ul className="flex flex-col gap-1.5">
            {outline.assumptions.map((assumption: string, index: number) => (
              <li key={index} className="flex items-start gap-2 text-sm">
                <Checkbox checked={false} label="To confirm" />
                <Markdown source={assumption} />
              </li>
            ))}
          </ul>
        </OutlineSection>
      )}
    </div>
  );
}

/** Whether the plan has none of the sections its kind's outline reads. */
function hasNoSection(outline: PlanOutline): boolean {
  const sections =
    outline.kind === "SPEC"
      ? [outline.summary, outline.stories, outline.units, outline.assumptions]
      : [outline.goal, outline.steps, outline.verification, outline.risks];
  return sections.every((section) => section === null);
}

export type PlanOutlineViewProps = {
  kind: PlanKind;
  content: string;
  handoffs: readonly PlanHandoffResponse[];
};

/**
 * A version read as its outline: the core plan sections, or a spec's
 * stories, units and assumptions; a section the plan does not have is left
 * out. A plan written in another shape has none of them, so it is shown in
 * full instead of as an empty outline.
 */
export function PlanOutlineView({ kind, content, handoffs }: PlanOutlineViewProps) {
  // Story text, unit headers and paths render outside the Markdown reader, so they get the markers here.
  const outline = parsePlanOutline(kind, showHiddenCharacters(content));
  if (hasNoSection(outline)) {
    return (
      <div className="flex flex-col gap-6">
        <div className="flex flex-col gap-3">
          <p className="text-muted-foreground text-sm">
            {kind === "SPEC"
              ? "This spec does not follow the spec format, so it is shown in full."
              : "This plan does not follow the plan format, so it is shown in full."}
          </p>
          <Markdown source={content} />
        </div>
        {kind === "SPEC" && <FeatureHandoffs handoffs={handoffs} />}
      </div>
    );
  }
  return outline.kind === "SPEC" ? (
    <SpecOutlineView outline={outline} handoffs={handoffs} />
  ) : (
    <SessionOutlineView outline={outline} />
  );
}

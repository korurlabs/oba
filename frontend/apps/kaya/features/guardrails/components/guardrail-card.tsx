"use client";

import Link from "next/link";

import { Badge } from "@oba/ui/sky/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import type { ReadyScope } from "@/features/scope/components";
import { effectiveOf } from "@/features/scope/components/effective-items";
import type { Owner } from "@/features/scope/schemas";
import { useGuardedLink } from "@/features/versions/components/draft-context";
import { OriginBadge } from "@/features/versions/components/file-viewer";
import { ItemStatusBadges } from "@/features/versions/components/override-status";

import type { GuardrailDecision, GuardrailListResponse } from "../schemas";
import {
  DECISION_LABELS,
  GUARD_TYPE_LABELS,
  GUARDRAIL_TYPE_LABELS,
  HOOK_EVENT_LABELS,
  cardPatterns,
  cardTitle,
  type GuardrailCardData,
} from "./guardrail-cards";

const DECISION_VARIANTS: Readonly<Record<GuardrailDecision, "success" | "warning" | "error">> = {
  ALLOW: "success",
  ASK: "warning",
  DENY: "error",
};

/**
 * The pack a card comes from when another pack delivers it: in a pack scope
 * an inherited guardrail, in a repository scope every one. Null for the
 * pack's own.
 */
function fromText(card: GuardrailCardData, ready: ReadyScope): string | null {
  const { file } = card;
  if (ready.scope.kind === "PACK" && file.ownerId === ready.scope.packId) return null;
  const owner = ready.owners.find((entry: Owner) => entry.id === file.ownerId);
  return owner ? `from pack ${owner.name}` : null;
}

/** A PERMISSION's patterns exactly as written, as chips; at most a few, then the count left. */
function PatternChips({ patterns }: { patterns: readonly string[] }) {
  const { shown, more } = cardPatterns(patterns);
  return (
    <ul className="flex flex-wrap items-center gap-1.5" aria-label="Patterns">
      {shown.map((pattern: string) => (
        <li key={pattern}>
          <code className="bg-muted rounded px-1.5 py-0.5 font-mono text-xs break-all">
            {pattern}
          </code>
        </li>
      ))}
      {more > 0 && <li className="text-muted-foreground text-xs">+{more} more</li>}
    </ul>
  );
}

/** A HOOK's event, the tools it runs for and its script. */
function HookFields({ guardrail }: { guardrail: GuardrailListResponse }) {
  return (
    <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
      <dt className="text-muted-foreground">Event</dt>
      <dd className="font-mono">{guardrail.event ? HOOK_EVENT_LABELS[guardrail.event] : null}</dd>
      <dt className="text-muted-foreground">Matcher</dt>
      <dd className="font-mono break-all">{guardrail.matcher || "every tool"}</dd>
      <dt className="text-muted-foreground">Script</dt>
      <dd className="font-mono break-all">{guardrail.script}</dd>
    </dl>
  );
}

function TypeBadges({ guardrail }: { guardrail: GuardrailListResponse }) {
  return (
    <>
      <Badge variant="secondary">{GUARDRAIL_TYPE_LABELS[guardrail.type]}</Badge>
      {guardrail.guardType && (
        <Badge variant="outline">{GUARD_TYPE_LABELS[guardrail.guardType]}</Badge>
      )}
      {guardrail.decision && (
        <Badge variant={DECISION_VARIANTS[guardrail.decision]}>
          {DECISION_LABELS[guardrail.decision]}
        </Badge>
      )}
    </>
  );
}

export type GuardrailCardProps = {
  card: GuardrailCardData;
  ready: ReadyScope;
  href: string;
};

/** One guardrail as a card on the list; the whole card opens its page. */
export function GuardrailCard({ card, ready, href }: GuardrailCardProps) {
  const guard = useGuardedLink();
  const { file, guardrail } = card;
  const origin = ready.origins.get(file.path);
  const from = fromText(card, ready);

  return (
    <Link
      href={href}
      onClick={guard}
      className="focus-visible:ring-ring/50 group block rounded-xl outline-none focus-visible:ring-[3px]"
    >
      <Card className="group-hover:border-primary/60 h-full gap-4 py-5 transition-colors group-hover:shadow-md">
        <CardHeader className="gap-2 px-5">
          <div className="flex min-h-5 flex-wrap items-center gap-1.5">
            {guardrail !== null && <TypeBadges guardrail={guardrail} />}
            {origin && <OriginBadge origin={origin} />}
            <ItemStatusBadges
              item={effectiveOf(ready.effective, file.path)}
              owners={ready.owners}
            />
          </div>
          <CardTitle className="text-lg leading-snug font-semibold break-words">
            {cardTitle(card)}
          </CardTitle>
          <p className="text-muted-foreground font-mono text-xs break-all">{file.path}</p>
          {guardrail?.description && (
            <CardDescription className="line-clamp-2">{guardrail.description}</CardDescription>
          )}
        </CardHeader>
        <CardContent className="mt-auto flex flex-col gap-3 px-5">
          {guardrail === null ? null : guardrail.type === "HOOK" ? (
            <HookFields guardrail={guardrail} />
          ) : (
            <PatternChips patterns={guardrail.patterns} />
          )}
          {from !== null && <p className="text-muted-foreground text-xs">{from}</p>}
        </CardContent>
      </Card>
    </Link>
  );
}

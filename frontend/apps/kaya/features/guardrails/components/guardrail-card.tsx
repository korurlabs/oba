"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import type { ReadyScope } from "@/features/scope/components";
import { effectiveOf } from "@/features/scope/components/effective-items";
import type { Owner } from "@/features/scope/schemas";
import { useGuardedLink } from "@/features/versions/components/draft-context";
import { OriginBadge } from "@/features/versions/components/file-viewer";
import { ItemStatusBadges } from "@/features/versions/components/override-status";

import type { GuardrailDecision, GuardrailListResponse, GuardrailsTranslator } from "../schemas";
import {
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
function fromText(
  t: GuardrailsTranslator,
  card: GuardrailCardData,
  ready: ReadyScope
): string | null {
  const { file } = card;
  if (ready.scope.kind === "PACK" && file.ownerId === ready.scope.packId) return null;
  const owner = ready.owners.find((entry: Owner) => entry.id === file.ownerId);
  return owner ? t("card.fromPack", { name: owner.name }) : null;
}

/** A PERMISSION's patterns exactly as written, as chips; at most a few, then the count left. */
function PatternChips({ patterns }: { patterns: readonly string[] }) {
  const t = useTranslations("guardrails.card");
  const { shown, more } = cardPatterns(patterns);
  return (
    <ul className="flex flex-wrap items-center gap-1.5" aria-label={t("patterns")}>
      {shown.map((pattern: string) => (
        <li key={pattern}>
          <code className="bg-muted rounded px-1.5 py-0.5 font-mono text-xs break-all">
            {pattern}
          </code>
        </li>
      ))}
      {more > 0 && <li className="text-muted-foreground text-xs">{t("morePatterns", { more })}</li>}
    </ul>
  );
}

/** A HOOK's event, the tools it runs for and its script. */
function HookFields({ guardrail }: { guardrail: GuardrailListResponse }) {
  const t = useTranslations("guardrails.card");
  return (
    <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
      <dt className="text-muted-foreground">{t("event")}</dt>
      <dd className="font-mono">{guardrail.event ? HOOK_EVENT_LABELS[guardrail.event] : null}</dd>
      <dt className="text-muted-foreground">{t("matcher")}</dt>
      <dd className="font-mono break-all">{guardrail.matcher || t("everyTool")}</dd>
      <dt className="text-muted-foreground">{t("script")}</dt>
      <dd className="font-mono break-all">{guardrail.script}</dd>
    </dl>
  );
}

function TypeBadges({ guardrail }: { guardrail: GuardrailListResponse }) {
  const t = useTranslations("guardrails.card");
  return (
    <>
      <Badge variant="secondary">{t(`type.${guardrail.type}`)}</Badge>
      {guardrail.guardType && (
        <Badge variant="outline">{t(`guardType.${guardrail.guardType}`)}</Badge>
      )}
      {guardrail.decision && (
        <Badge variant={DECISION_VARIANTS[guardrail.decision]}>
          {t(`decision.${guardrail.decision}`)}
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
  const t = useTranslations("guardrails");
  const guard = useGuardedLink();
  const { file, guardrail } = card;
  const origin = ready.origins.get(file.path);
  const from = fromText(t, card, ready);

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

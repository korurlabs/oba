"use client";

import Link from "next/link";
import { useTranslations } from "next-intl";

import { Badge } from "@oba/ui/sky/badge";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@oba/ui/sky/card";
import type { ReadyScope } from "@/features/scope/components";
import { effectiveOf } from "@/features/scope/components/effective-items";
import { useCurrentQuery } from "@/features/rules/components/file-detail";
import { ruleDetailHref } from "@/features/rules/components/rule-links";
import { useGuardedLink } from "@/features/versions/components/draft-context";
import { OriginBadge } from "@/features/versions/components/file-viewer";
import { ItemStatusBadges } from "@/features/versions/components/override-status";
import { PackLink } from "@/components/common";

import type { GuardrailDecision, GuardrailListResponse } from "../schemas";
import { cardPatterns, cardTitle, type GuardrailCardData } from "./guardrail-cards";
import { HOOK_SCRIPTS_FOLDER } from "./hook-guardrail-rows";
import { hookProviders, hookSentence, hookTechnicalName } from "./hook-labels";

const DECISION_VARIANTS: Readonly<Record<GuardrailDecision, "success" | "warning" | "error">> = {
  ALLOW: "success",
  ASK: "warning",
  DENY: "error",
};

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

/**
 * A HOOK in plain words first ("Before the agent runs a shell command"), then
 * the technical name the providers' settings use, the script it runs (linked
 * to the script's page when the scope holds it) and the providers that run it.
 */
export function HookFields({
  guardrail,
  ready,
}: {
  guardrail: GuardrailListResponse;
  ready: ReadyScope;
}) {
  const t = useTranslations("guardrails");
  const guard = useGuardedLink();
  const current = useCurrentQuery();
  const script = guardrail.script ?? "";
  const scriptPath = `${HOOK_SCRIPTS_FOLDER}${script}`;
  const held = ready.files.some((file) => file.path === scriptPath);
  return (
    <div className="flex flex-col gap-2">
      {guardrail.event && (
        <p className="text-sm">
          {hookSentence(t, guardrail.event, guardrail.matcher)}
          <span className="text-muted-foreground ml-1.5 font-mono text-xs">
            {hookTechnicalName(guardrail.event, guardrail.matcher)}
          </span>
        </p>
      )}
      <dl className="grid grid-cols-[auto_1fr] gap-x-3 gap-y-1 text-xs">
        <dt className="text-muted-foreground">{t("hooks.skillsRuns")}</dt>
        <dd className="font-mono break-all">
          {held ? (
            <Link
              href={ruleDetailHref("hooks", scriptPath, current)}
              onClick={guard}
              className="relative z-10 hover:underline"
            >
              {script}
            </Link>
          ) : (
            script
          )}
        </dd>
        <dt className="text-muted-foreground">{t("hooks.provider")}</dt>
        <dd>{hookProviders(t, guardrail.providers)}</dd>
      </dl>
    </div>
  );
}

/**
 * What a guardrail decides and guards, as badges: the decision first, since
 * it is what an admin looks for, then what the patterns name, the category
 * and the type. A list card and a guardrail's own page show the same badges.
 */
export function GuardrailBadges({
  guardrail,
}: {
  guardrail: Pick<GuardrailListResponse, "type" | "guardType" | "decision" | "category">;
}) {
  const t = useTranslations("guardrails.card");
  return (
    <>
      {guardrail.decision && (
        <Badge variant={DECISION_VARIANTS[guardrail.decision]}>
          {t(`decision.${guardrail.decision}`)}
        </Badge>
      )}
      {guardrail.guardType && (
        <Badge variant="outline">{t(`guardType.${guardrail.guardType}`)}</Badge>
      )}
      <Badge variant="muted" title={t("categoryLabel")}>
        {t(`category.${guardrail.category}`)}
      </Badge>
      <Badge variant="secondary">{t(`type.${guardrail.type}`)}</Badge>
    </>
  );
}

export type GuardrailCardProps = {
  card: GuardrailCardData;
  ready: ReadyScope;
  href: string;
};

/**
 * One guardrail as a card on the list. The title link stretches over the
 * card, so a click anywhere opens the guardrail, while the badges, the pack
 * and the script sit above it and keep their own links and tooltips.
 */
export function GuardrailCard({ card, ready, href }: GuardrailCardProps) {
  const t = useTranslations("guardrails");
  const guard = useGuardedLink();
  const { file, guardrail } = card;
  const origin = ready.origins.get(file.path);
  // A pack's own guardrail needs no pack line: the page already shows that pack.
  const fromOther = !(ready.scope.kind === "PACK" && file.ownerId === ready.scope.packId);
  const ownerName = ready.owners.find((owner) => owner.id === file.ownerId)?.name;

  return (
    <Card className="hover:border-primary/60 relative h-full gap-4 py-5 transition-colors hover:shadow-md">
      <CardHeader className="gap-2 px-5">
        <div className="relative z-10 flex min-h-5 flex-wrap items-center gap-1.5">
          {guardrail !== null && <GuardrailBadges guardrail={guardrail} />}
          {origin && <OriginBadge origin={origin} />}
          <ItemStatusBadges item={effectiveOf(ready.effective, file.path)} owners={ready.owners} />
        </div>
        <CardTitle className="text-lg leading-snug font-semibold break-words">
          <Link
            href={href}
            onClick={guard}
            className="focus-visible:after:ring-ring/50 outline-none after:absolute after:inset-0 after:rounded-xl hover:underline focus-visible:after:ring-[3px]"
          >
            {cardTitle(card)}
          </Link>
        </CardTitle>
        <p className="text-muted-foreground font-mono text-xs break-all">{file.path}</p>
        {guardrail?.description && (
          <CardDescription className="line-clamp-2">{guardrail.description}</CardDescription>
        )}
      </CardHeader>
      <CardContent className="mt-auto flex flex-col gap-3 px-5">
        {guardrail === null ? null : guardrail.type === "HOOK" ? (
          <HookFields guardrail={guardrail} ready={ready} />
        ) : (
          <PatternChips patterns={guardrail.patterns} />
        )}
        {fromOther && (
          <p className="text-muted-foreground relative z-10 text-xs">
            {t.rich("card.fromPack", {
              pack: () => (
                <PackLink packId={file.ownerId} name={ownerName} className="text-foreground" />
              ),
            })}
          </p>
        )}
      </CardContent>
    </Card>
  );
}

"use client";

import { useRouter } from "next/navigation";
import { useTranslations } from "next-intl";

import {
  BackLink,
  FileDetail,
  FilePageHeading,
  useCurrentQuery,
  type FileHeadingParts,
  type Neighbour,
} from "@/features/rules/components/file-detail";
import { RuleSectionDetail } from "@/features/rules/components/rule-detail";
import { ruleTabRows, tabVersionIds, type RuleTabRow } from "@/features/rules/components/rule-rows";
import { useRuleTabKind } from "@/features/rules/hooks/use-rule-kinds";
import type { RuleSection } from "@/features/rules/components/rule-links";
import { ScopePage, type ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import { useGuardrails } from "../hooks/use-guardrails";
import type { GuardrailListResponse, GuardrailType } from "../schemas";
import { GuardrailBadges, HookFields } from "./guardrail-card";
import {
  cardsOfType,
  guardrailCards,
  versionIdsOf,
  type GuardrailCardData,
} from "./guardrail-cards";
import { GuardrailDeliveredTo } from "./guardrail-delivered-to";
import { guardrailsSection } from "./guardrail-links";
import { GuardrailMappingTable } from "./guardrail-mapping-table";

/** The guardrail before or after this one, in list order, as an arrow's target. */
function neighbourOf(section: RuleSection, row: RuleTabRow | undefined): Neighbour | null {
  return row === undefined
    ? null
    : {
        to: (current: URLSearchParams) => section.detailHref(row.file.path, current),
        name: row.file.path,
      };
}

/**
 * One guardrail: the file page of the Rules section, with its decision,
 * category and, for a hook, when it runs in the heading, what Claude Code
 * and Codex get for each pattern over the read view, and the repositories it
 * reaches. The frontmatter is edited as text.
 */
function GuardrailFile({
  section,
  file,
  guardrail,
  rows,
  ready,
}: {
  section: RuleSection;
  file: ScopeFile;
  /** What the server parsed from the file; null while it loads or when it could not. */
  guardrail: GuardrailListResponse | null;
  /** The guardrails in list order, for the arrows. */
  rows: readonly RuleTabRow[];
  ready: ReadyScope;
}) {
  const router = useRouter();
  const current = useCurrentQuery();
  const index = rows.findIndex((row: RuleTabRow) => row.file.path === file.path);

  return (
    <FileDetail
      file={file}
      ready={ready}
      summary={rows[index]?.summary ?? null}
      heading={(parts: FileHeadingParts) => (
        <FilePageHeading
          title={file.path}
          back={{ href: section.listHref(current), label: section.back }}
          previous={neighbourOf(section, rows[index - 1])}
          next={neighbourOf(section, rows[index + 1])}
          showSteps={index !== -1}
          parts={{
            ...parts,
            badges: (
              <>
                {guardrail !== null && <GuardrailBadges guardrail={guardrail} />}
                {parts.badges}
              </>
            ),
          }}
        />
      )}
      onRenamed={(path: string) => router.replace(section.savedHref(path, current))}
      onDeleted={() => router.push(section.listHref(current))}
    >
      {guardrail?.type === "HOOK" && <HookFields guardrail={guardrail} ready={ready} />}
      <GuardrailMappingTable file={file} />
      <GuardrailDeliveredTo ownerId={file.ownerId} ready={ready} />
    </FileDetail>
  );
}

/**
 * The guardrail the URL names, found among the scope's guardrails, else among
 * all its files. The arrows step through the list of the type's page: the
 * guardrails of the type and those whose type is not known yet.
 */
function GuardrailDetailView({
  type,
  path,
  ready,
}: {
  type: GuardrailType;
  path: string;
  ready: ReadyScope;
}) {
  const t = useTranslations("guardrails");
  const tRules = useTranslations("rules");
  const section = guardrailsSection(t, type);
  const files = section.files(ready.files);
  const kind = useRuleTabKind(section.tab, tabVersionIds(files, section.tab));
  const guardrails = useGuardrails(versionIdsOf(files));
  const cards = cardsOfType(guardrailCards(files, guardrails.data?.data ?? []), type);
  const listed = new Set(cards.map((card: GuardrailCardData) => card.file.path));
  const rows = ruleTabRows(tRules, files, section.tab, kind.kind).filter((row: RuleTabRow) =>
    listed.has(row.file.path)
  );
  const file =
    files.find((entry: ScopeFile) => entry.path === path) ??
    ready.files.find((entry: ScopeFile) => entry.path === path);
  if (file === undefined) {
    return (
      <div className="flex flex-col gap-4">
        <BackLink to={section.listHref} label={section.back} />
        <p className="text-muted-foreground text-sm">
          {tRules.rich("notDelivered", {
            path,
            code: (chunks) => <code className="font-mono break-all">{chunks}</code>,
          })}
        </p>
      </div>
    );
  }
  const guardrail =
    cards.find((card: GuardrailCardData) => card.file.path === file.path)?.guardrail ?? null;
  return (
    <GuardrailFile
      key={file.path}
      section={section}
      file={file}
      guardrail={guardrail}
      rows={rows}
      ready={ready}
    />
  );
}

/**
 * A guardrail's own page below its type, or the page that starts a new one,
 * in the scope the URL names.
 */
export function GuardrailDetail({ type, path }: { type: GuardrailType; path: string | null }) {
  const t = useTranslations("guardrails");
  const section = guardrailsSection(t, type);
  if (path === null) return <RuleSectionDetail section={section} path={null} />;
  return (
    <ScopePage title={section.title} description={section.description} variant="detail">
      {(ready: ReadyScope) => <GuardrailDetailView type={type} path={path} ready={ready} />}
    </ScopePage>
  );
}

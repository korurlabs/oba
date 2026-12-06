"use client";

import { useRouter } from "next/navigation";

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
import { ScopePage, type ReadyScope } from "@/features/scope/components";
import type { ScopeFile } from "@/features/scope/components/scope-files";

import { GUARDRAILS_SECTION } from "./guardrail-links";
import { GuardrailMappingTable } from "./guardrail-mapping-table";

const SECTION = GUARDRAILS_SECTION;

/** The guardrail before or after this one, in list order, as an arrow's target. */
function neighbourOf(row: RuleTabRow | undefined): Neighbour | null {
  return row === undefined
    ? null
    : {
        to: (current: URLSearchParams) => SECTION.detailHref(row.file.path, current),
        name: row.file.path,
      };
}

/**
 * One guardrail: the file page of the Rules section, with what Claude Code
 * and Codex get for each pattern over the read view. The frontmatter is
 * edited as text.
 */
function GuardrailFile({
  file,
  rows,
  ready,
}: {
  file: ScopeFile;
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
          back={{ href: SECTION.listHref(current), label: SECTION.back }}
          previous={neighbourOf(rows[index - 1])}
          next={neighbourOf(rows[index + 1])}
          showSteps={index !== -1}
          parts={parts}
        />
      )}
      onRenamed={(path: string) => router.replace(SECTION.savedHref(path, current))}
      onDeleted={() => router.push(SECTION.listHref(current))}
    >
      <GuardrailMappingTable file={file} />
    </FileDetail>
  );
}

/** The guardrail the URL names, found among the scope's guardrails, else among all its files. */
function GuardrailDetailView({ path, ready }: { path: string; ready: ReadyScope }) {
  const files = SECTION.files(ready.files);
  const kind = useRuleTabKind(SECTION.tab, tabVersionIds(files, SECTION.tab));
  const rows = ruleTabRows(files, SECTION.tab, kind.kind);
  const file =
    rows.find((row: RuleTabRow) => row.file.path === path)?.file ??
    ready.files.find((entry: ScopeFile) => entry.path === path);
  if (file === undefined) {
    return (
      <div className="flex flex-col gap-4">
        <BackLink to={SECTION.listHref} label={SECTION.back} />
        <p className="text-muted-foreground text-sm">
          This scope does not deliver <code className="font-mono break-all">{path}</code>.
        </p>
      </div>
    );
  }
  return <GuardrailFile key={file.path} file={file} rows={rows} ready={ready} />;
}

/** A guardrail's own page, or the page that starts a new one, in the scope the URL names. */
export function GuardrailDetail({ path }: { path: string | null }) {
  if (path === null) return <RuleSectionDetail section={SECTION} path={null} />;
  return (
    <ScopePage title={SECTION.title} description={SECTION.description} variant="detail">
      {(ready: ReadyScope) => <GuardrailDetailView path={path} ready={ready} />}
    </ScopePage>
  );
}

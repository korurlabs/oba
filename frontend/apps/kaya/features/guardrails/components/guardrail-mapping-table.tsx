"use client";

import { useTranslations } from "next-intl";
import type { ReactNode } from "react";

import { EmptyState, LoadError } from "@oba/ui/sky/page-states";
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from "@oba/ui/sky/table";
import type { ScopeFile } from "@/features/scope/components/scope-files";
import { describeError } from "@/lib/api/error-text";

import { useGuardrail, useGuardrails } from "../hooks/use-guardrails";
import type {
  GuardrailListResponse,
  GuardrailPatternMapping,
  GuardrailProviderSpelling,
} from "../schemas";
import { guardrailRepositoryPath } from "./guardrail-cards";

const TITLE_ID = "guardrail-mapping-title";

/** Where a provider's entries go, such as `.claude/settings.json` `permissions.deny`. */
function Location({ spelling }: { spelling: GuardrailProviderSpelling }) {
  const t = useTranslations("guardrails.mapping");
  if (!spelling.file) return null;
  const code = (chunks: ReactNode) => <code className="font-mono break-all">{chunks}</code>;
  return (
    <p className="text-muted-foreground text-xs">
      {spelling.section
        ? t.rich("inSection", { file: spelling.file, section: spelling.section, code })
        : t.rich("inFile", { file: spelling.file, code })}
    </p>
  );
}

/** One provider's cell: its exact spelling and where it goes, or "Not mapped" and why. */
function ProviderCell({ spelling }: { spelling: GuardrailProviderSpelling }) {
  const t = useTranslations("guardrails.mapping");
  if (spelling.entries.length === 0) {
    return (
      <div className="flex flex-col gap-1">
        <span className="font-medium">{t("notMapped")}</span>
        {spelling.reason && <p className="text-muted-foreground text-xs">{spelling.reason}</p>}
      </div>
    );
  }
  return (
    <div className="flex flex-col gap-1">
      <ul className="flex flex-col gap-1">
        {spelling.entries.map((entry: string) => (
          <li key={entry}>
            <code className="font-mono text-xs break-all">{entry}</code>
          </li>
        ))}
      </ul>
      <Location spelling={spelling} />
    </div>
  );
}

/** The rows, read left to right: the pattern as written, then what Claude Code and Codex get. */
export function MappingRows({ mappings }: { mappings: readonly GuardrailPatternMapping[] }) {
  const t = useTranslations("guardrails.mapping");
  if (mappings.length === 0) {
    return <EmptyState title={t("emptyTitle")} description={t("emptyDescription")} />;
  }
  return (
    <Table aria-labelledby={TITLE_ID}>
      <TableHeader>
        <TableRow>
          <TableHead>{t("pattern")}</TableHead>
          <TableHead>Claude Code</TableHead>
          <TableHead>Codex</TableHead>
        </TableRow>
      </TableHeader>
      <TableBody>
        {mappings.map((mapping: GuardrailPatternMapping) => (
          <TableRow key={mapping.pattern} className="align-top">
            <TableCell className="max-w-xs whitespace-normal">
              <code className="font-mono text-xs break-all">{mapping.pattern}</code>
            </TableCell>
            <TableCell className="max-w-sm whitespace-normal">
              <ProviderCell spelling={mapping.claudeCode} />
            </TableCell>
            <TableCell className="max-w-sm whitespace-normal">
              <ProviderCell spelling={mapping.codex} />
            </TableCell>
          </TableRow>
        ))}
      </TableBody>
    </Table>
  );
}

function Loading() {
  const t = useTranslations("guardrails.mapping");
  return (
    <div
      className="bg-muted h-24 animate-pulse rounded-md"
      aria-busy="true"
      aria-label={t("loading")}
    />
  );
}

/** The mappings of a parsed guardrail, read from its detail. */
function GuardrailMappings({ id }: { id: string }) {
  const t = useTranslations("guardrails.mapping");
  const tApi = useTranslations("apiErrors");
  const detail = useGuardrail(id);
  if (detail.error !== null) {
    return (
      <LoadError
        title={t("loadFailed")}
        message={describeError(tApi, detail.error)}
        onRetry={() => void detail.refetch()}
      />
    );
  }
  const mappings = detail.data?.data?.mappings;
  if (mappings === undefined) return <Loading />;
  return <MappingRows mappings={mappings} />;
}

/**
 * What each provider enforces for the guardrail, one row per pattern (a hook has
 * one). The id comes from the guardrails of the file's version, since the
 * page is addressed by path; a file the server has not parsed yet, such as a
 * new one in a draft, has none.
 */
export function GuardrailMappingTable({ file }: { file: ScopeFile }) {
  const t = useTranslations("guardrails.mapping");
  const tApi = useTranslations("apiErrors");
  const list = useGuardrails([file.versionId]);
  let body: ReactNode;
  if (list.error !== null) {
    body = (
      <LoadError
        title={t("loadFailed")}
        message={describeError(tApi, list.error)}
        onRetry={() => void list.refetch()}
      />
    );
  } else if (list.data === undefined) {
    body = <Loading />;
  } else {
    const guardrail = (list.data.data ?? []).find(
      (entry: GuardrailListResponse) =>
        entry.versionId === file.versionId && guardrailRepositoryPath(entry) === file.path
    );
    body =
      guardrail === undefined ? (
        <p className="text-muted-foreground text-sm">{t("notSaved")}</p>
      ) : (
        <GuardrailMappings id={guardrail.id} />
      );
  }
  return (
    <section className="flex min-w-0 flex-col gap-2" aria-labelledby={TITLE_ID}>
      <h2 id={TITLE_ID} className="text-base font-semibold">
        {t("title")}
      </h2>
      {body}
    </section>
  );
}

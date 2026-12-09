"use client";

import { useTranslations } from "next-intl";

import { EmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { FileDiff } from "@/features/changes/components/diff-view";
import { useVersionDiff } from "@/features/versions/hooks/use-versions";
import type { FileDiffResponse } from "@/features/versions/schemas";
import { describeError } from "@/lib/api/error-text";

export type CompareViewProps = {
  /** The newer side: the current version or the viewer's draft. */
  versionId: string;
  /** The older version it is compared with. */
  against: string;
  path: string;
  /** What the newer side is, for the texts: the current version or the viewer's change. */
  side: "current" | "change";
};

/** The unified diff of one file between an older version and the current one or a draft. */
export function CompareView({ versionId, against, path, side }: CompareViewProps) {
  const t = useTranslations("editor.compare");
  const tApi = useTranslations("apiErrors");
  const diff = useVersionDiff(versionId, against, path);
  if (diff.error !== null && diff.data === undefined) {
    return (
      <LoadError
        title={t("loadError")}
        message={describeError(tApi, diff.error)}
        onRetry={() => void diff.refetch()}
      />
    );
  }
  if (diff.data === undefined) return <TableLoading label={t("loading")} />;
  const files = diff.data.data ?? [];
  if (files.length === 0) {
    return <EmptyState title={t("emptyTitle")} description={t("emptyDescription", { side })} />;
  }
  return (
    <div className="flex flex-col gap-3">
      <p className="text-muted-foreground text-sm">{t("from", { side })}</p>
      {files.map((file: FileDiffResponse) => (
        <FileDiff key={file.path} file={file} />
      ))}
    </div>
  );
}

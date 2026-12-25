"use client";

import { useTranslations } from "next-intl";
import { CheckCircle2, CircleAlert, Clock, X } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import { Progress } from "@oba/ui/sky/progress";
import type { UploadItem } from "../hooks/use-upload-document-files";
import type { UploadState } from "../lib/upload-queue";

export interface DocumentUploadProgressProps {
  items: readonly UploadItem[];
  isUploading: boolean;
  onClose: () => void;
}

/**
 * The files of the current upload with where each stands: a bar while it is
 * on its way, then stored or refused. It stays until closed, so a refused
 * file is still visible after its toast is gone.
 */
export function DocumentUploadProgress({
  items,
  isUploading,
  onClose,
}: DocumentUploadProgressProps) {
  const t = useTranslations("documents");
  if (items.length === 0) return null;
  const done = items.filter((item) => item.state.status === "done").length;

  return (
    <section
      aria-label={t("upload.progressLabel")}
      className="bg-card mb-4 flex flex-col gap-2 rounded-lg border px-4 py-3"
    >
      <div className="flex items-center justify-between gap-2">
        <p className="text-sm font-medium" role="status">
          {t("upload.summary", { done, total: items.length })}
        </p>
        <Button
          type="button"
          variant="ghost"
          size="icon-sm"
          disabled={isUploading}
          aria-label={t("upload.close")}
          onClick={onClose}
        >
          <X aria-hidden="true" />
        </Button>
      </div>
      <ul className="flex max-h-48 flex-col gap-1.5 overflow-y-auto">
        {items.map((item) => (
          <li key={item.key} className="flex items-center gap-3 text-sm">
            <UploadStateIcon state={item.state} />
            <span className="min-w-0 flex-1 truncate">{item.name}</span>
            <UploadStateText state={item.state} />
          </li>
        ))}
      </ul>
    </section>
  );
}

function UploadStateIcon({ state }: { state: UploadState }) {
  if (state.status === "done") {
    return <CheckCircle2 className="text-primary size-4 shrink-0" aria-hidden="true" />;
  }
  if (state.status === "failed" || state.status === "tooLarge") {
    return <CircleAlert className="text-destructive size-4 shrink-0" aria-hidden="true" />;
  }
  return <Clock className="text-muted-foreground size-4 shrink-0" aria-hidden="true" />;
}

function UploadStateText({ state }: { state: UploadState }) {
  const t = useTranslations("documents");
  if (state.status === "uploading") {
    const percent = Math.round(state.progress * 100);
    return (
      <span className="flex w-40 shrink-0 items-center gap-2">
        <Progress value={percent} aria-label={t("upload.state.uploading", { percent })} />
        <span className="text-muted-foreground w-10 text-right text-xs tabular-nums">
          {percent}%
        </span>
      </span>
    );
  }
  const tone =
    state.status === "failed" || state.status === "tooLarge"
      ? "text-destructive"
      : "text-muted-foreground";
  return <span className={`${tone} shrink-0 text-xs`}>{t(`upload.state.${state.status}`)}</span>;
}

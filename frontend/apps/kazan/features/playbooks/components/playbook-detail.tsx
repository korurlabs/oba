"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, FileX, Pencil, Trash2 } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { Skeleton } from "@/components/ui/skeleton";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import { DetailRow } from "@/features/compliance/components/detail-row";
import { runbookDetailHref } from "@/features/runbooks/lib/runbook-routes";
import { usePlaybook } from "../hooks/use-playbooks";
import { canWritePlaybooks } from "../lib/playbook-access";
import { playbookErrorKey } from "../lib/playbook-errors";
import { playbookEditorName } from "../lib/playbook-form";
import { PLAYBOOKS_PATH } from "../lib/playbook-routes";
import type { Playbook, PlaybookRunbook } from "../schemas";
import { PlaybookDeleteDialog } from "./playbook-delete-dialog";
import { PlaybookDialog } from "./playbook-dialog";

interface PlaybookDetailProps {
  playbookId: string;
}

const PAGE_CLASS = "mx-auto flex w-full max-w-4xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8";

function BackLink() {
  const t = useTranslations("playbooks");
  return (
    <Link
      href={PLAYBOOKS_PATH}
      className="text-muted-foreground hover:text-foreground inline-flex items-center gap-1.5 self-start text-sm"
    >
      <ArrowLeft className="h-4 w-4" aria-hidden="true" />
      {t("backToList")}
    </Link>
  );
}

/** One entry as the agent reads it: the runbook, a link to it, and when to run it. */
function EntryItem({ entry, number }: { entry: PlaybookRunbook; number: number }) {
  const t = useTranslations("playbooks");
  return (
    <li className="kazan-grid-frame bg-card flex flex-col gap-3 p-4">
      <h3 className="text-foreground flex items-baseline gap-2 text-sm font-semibold">
        <span className="text-muted-foreground font-mono text-xs tabular-nums">
          {t("entryNumber", { number })}
        </span>
        <Link
          href={runbookDetailHref(entry.runbookId)}
          className="min-w-0 break-words underline-offset-2 hover:underline"
        >
          <span className="font-mono text-xs">{entry.runbookKey}</span> {entry.runbookTitle}
        </Link>
      </h3>
      <div className="flex flex-col gap-1">
        <span className="kazan-grid-label">{t("fields.condition")}</span>
        <p className="text-foreground text-sm break-words whitespace-pre-wrap">
          {entry.condition}
        </p>
      </div>
    </li>
  );
}

function PlaybookDetailSkeleton() {
  return (
    <div className="flex flex-col gap-4" aria-busy="true">
      <Skeleton className="h-8 w-2/3" />
      <Skeleton className="h-4 w-1/3" />
      <Skeleton className="h-24 w-full" />
      <Skeleton className="h-24 w-full" />
    </div>
  );
}

/**
 * One playbook: its scenario and its runbooks in the order the agent
 * considers them, each with the condition that decides whether it runs. An
 * OWNER or ADMIN of the default organization may edit and delete it, as the
 * server enforces; a delete returns to the list.
 */
export function PlaybookDetail({ playbookId }: PlaybookDetailProps) {
  const t = useTranslations("playbooks");
  const tErrors = useTranslations("errors");
  const dates = useDateFormat();
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const canWrite = canWritePlaybooks(meResponse?.data);
  const { data: response, isPending, isError, error, isFetching, refetch } =
    usePlaybook(playbookId);
  const playbook: Playbook | undefined = response?.data;

  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);

  if (isPending) {
    return (
      <div className={PAGE_CLASS}>
        <BackLink />
        <PlaybookDetailSkeleton />
      </div>
    );
  }

  if (isError || !playbook) {
    return (
      <div className={PAGE_CLASS}>
        <BackLink />
        {playbookErrorKey(error) === "notFound" || !isError ? (
          <EmptyState
            Icon={FileX}
            title={t("notFound.title")}
            description={t("notFound.description")}
          />
        ) : (
          <ComplianceLoadError
            message={tErrors("somethingWentWrong")}
            isRetrying={isFetching}
            onRetry={() => void refetch()}
          />
        )}
      </div>
    );
  }

  const editor = playbookEditorName(playbook);

  return (
    <div className={PAGE_CLASS}>
      <BackLink />
      <PageHeader title={`${playbook.key} ${playbook.title}`}>
        {canWrite && (
          <div className="flex items-center gap-2">
            <Button variant="outline" size="sm" onClick={() => setIsEditOpen(true)}>
              <Pencil className="h-4 w-4" />
              {t("edit")}
            </Button>
            <Button
              variant="outline"
              size="sm"
              className="text-destructive hover:text-destructive hover:[&_svg]:text-destructive"
              onClick={() => setIsDeleteOpen(true)}
            >
              <Trash2 className="h-4 w-4" />
              {t("delete")}
            </Button>
          </div>
        )}
      </PageHeader>

      <dl className="flex flex-col gap-2">
        <DetailRow label={t("detail.updatedAt")}>
          {dates.formatDateTime(playbook.updatedAt)}
        </DetailRow>
        <DetailRow label={t("detail.updatedBy")}>{editor ?? t("editorUnknown")}</DetailRow>
      </dl>

      <section className="flex flex-col gap-2">
        <h2 className="kazan-grid-heading">{t("fields.description")}</h2>
        {playbook.description ? (
          // The Markdown text as written; pre-wrap keeps its list indents.
          <p className="text-foreground text-sm break-words whitespace-pre-wrap">
            {playbook.description}
          </p>
        ) : (
          <p className="text-muted-foreground text-sm">{t("detail.noDescription")}</p>
        )}
      </section>

      <section className="flex flex-col gap-3">
        <h2 className="kazan-grid-heading">
          {t("fields.runbooks")}{" "}
          <span className="text-muted-foreground font-mono text-xs tabular-nums">
            {t("runbookCount", { count: playbook.runbooks.length })}
          </span>
        </h2>
        {playbook.runbooks.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("detail.noRunbooks")}</p>
        ) : (
          <ol className="flex flex-col gap-3">
            {playbook.runbooks.map((entry, index) => (
              <EntryItem key={entry.id} entry={entry} number={index + 1} />
            ))}
          </ol>
        )}
      </section>

      {canWrite && (
        <>
          <PlaybookDialog playbook={playbook} open={isEditOpen} onOpenChange={setIsEditOpen} />
          <PlaybookDeleteDialog
            playbook={playbook}
            open={isDeleteOpen}
            onOpenChange={setIsDeleteOpen}
            onDeleted={() => router.replace(PLAYBOOKS_PATH)}
          />
        </>
      )}
    </div>
  );
}

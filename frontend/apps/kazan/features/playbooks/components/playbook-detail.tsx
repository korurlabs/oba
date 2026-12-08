"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, BookX, Pencil, Trash2 } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@/components/ui/empty-state";
import { PageHeader } from "@/components/ui/page-header";
import { Skeleton } from "@/components/ui/skeleton";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import { DetailRow } from "@/features/compliance/components/detail-row";
import { usePlaybook } from "../hooks/use-playbooks";
import { canWritePlaybooks } from "../lib/playbook-access";
import { playbookErrorKey } from "../lib/playbook-errors";
import { playbookEditorName } from "../lib/playbook-form";
import { PLAYBOOKS_PATH } from "../lib/playbook-routes";
import type { Playbook, PlaybookStep } from "../schemas";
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

/** One step as the agent works it: what to do, the command if any, and what passes it. */
function StepItem({ step, number }: { step: PlaybookStep; number: number }) {
  const t = useTranslations("playbooks");
  return (
    <li className="kazan-grid-frame bg-card flex flex-col gap-3 p-4">
      <h3 className="text-foreground flex items-baseline gap-2 text-sm font-semibold">
        <span className="text-muted-foreground font-mono text-xs tabular-nums">
          {t("stepNumber", { number })}
        </span>
        <span className="min-w-0 break-words">{step.title}</span>
      </h3>
      <div className="flex flex-col gap-1">
        <span className="kazan-grid-label">{t("fields.instructions")}</span>
        {/* The Markdown text as written; pre-wrap keeps its list and code indents. */}
        <p className="text-foreground text-sm break-words whitespace-pre-wrap">
          {step.instructions}
        </p>
      </div>
      {step.command && (
        <div className="flex flex-col gap-1">
          <span className="kazan-grid-label">{t("fields.command")}</span>
          <pre className="bg-muted text-foreground overflow-x-auto p-3 font-mono text-xs whitespace-pre-wrap">
            <code>{step.command}</code>
          </pre>
        </div>
      )}
      <div className="flex flex-col gap-1">
        <span className="kazan-grid-label">{t("fields.expectedOutcome")}</span>
        <p className="text-foreground text-sm break-words whitespace-pre-wrap">
          {step.expectedOutcome}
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
      <Skeleton className="h-32 w-full" />
      <Skeleton className="h-32 w-full" />
    </div>
  );
}

/**
 * One playbook: its description and its steps in the order the agent works
 * them. An OWNER or ADMIN of the default organization may edit and delete
 * it, as the server enforces; a delete returns to the list.
 */
export function PlaybookDetail({ playbookId }: PlaybookDetailProps) {
  const t = useTranslations("playbooks");
  const tErrors = useTranslations("errors");
  const dates = useDateFormat();
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const canWrite = canWritePlaybooks(meResponse?.data);
  const {
    data: response,
    isPending,
    isError,
    error,
    isFetching,
    refetch,
  } = usePlaybook(playbookId);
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
            Icon={BookX}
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
          // The Markdown text as written; pre-wrap keeps its list and code indents.
          <p className="text-foreground text-sm break-words whitespace-pre-wrap">
            {playbook.description}
          </p>
        ) : (
          <p className="text-muted-foreground text-sm">{t("detail.noDescription")}</p>
        )}
      </section>

      <section className="flex flex-col gap-3">
        <h2 className="kazan-grid-heading">
          {t("fields.steps")}{" "}
          <span className="text-muted-foreground font-mono text-xs tabular-nums">
            {t("stepCount", { count: playbook.steps.length })}
          </span>
        </h2>
        <ol className="flex flex-col gap-3">
          {playbook.steps.map((step, index) => (
            <StepItem key={index} step={step} number={index + 1} />
          ))}
        </ol>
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

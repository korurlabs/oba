"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Pencil, Trash2 } from "lucide-react";
import { useDateFormat } from "@oba/shared/i18n/use-date-format";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { EmptyState } from "@oba/ui/sky/page-states";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { Skeleton } from "@/components/ui/skeleton";
import { ComplianceLoadError } from "@/features/compliance/components/compliance-load-error";
import { ControlOutcomeChip } from "@/features/compliance/components/control-outcome-chip";
import {
  LinkedItemList,
  LinkedItemRow,
} from "@/features/compliance/components/detail/compliance-detail-layout";
import { ItemKeyLink } from "@/features/compliance/components/detail/item-link";
import { DetailRow } from "@/features/compliance/components/detail-row";
import { CriticalityChip } from "@/features/compliance/components/register-chips";
import { assetHref, controlHref } from "@/features/compliance/lib/compliance-routes";
import { useRunbook } from "../hooks/use-runbooks";
import { canWriteRunbooks } from "../lib/runbook-access";
import { runbookErrorKey } from "../lib/runbook-errors";
import { runbookEditorName } from "../lib/runbook-form";
import { RUNBOOKS_PATH } from "../lib/runbook-routes";
import type { Runbook, RunbookStep } from "../schemas";
import { RunbookDeleteDialog } from "./runbook-delete-dialog";
import { RunbookDialog } from "./runbook-dialog";
import { CARD_SURFACE_CLASS } from "@/lib/card-surface";
import { cn } from "@/lib/utils";

interface RunbookDetailProps {
  runbookId: string;
}

const PAGE_CLASS = "mx-auto flex w-full max-w-4xl flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8";

function BackLink() {
  const t = useTranslations("runbooks");
  return (
    <Link
      href={RUNBOOKS_PATH}
      className="text-muted-foreground hover:text-foreground inline-flex items-center gap-1.5 self-start text-sm"
    >
      <ArrowLeft className="h-4 w-4" aria-hidden="true" />
      {t("backToList")}
    </Link>
  );
}

/** One step as the agent works it: what to do, the command if any, and what passes it. */
function StepItem({ step, number }: { step: RunbookStep; number: number }) {
  const t = useTranslations("runbooks");
  return (
    <li className={cn(CARD_SURFACE_CLASS, "flex flex-col gap-3 p-4")}>
      <h3 className="text-foreground flex items-baseline gap-2 text-sm font-semibold">
        <span className="text-muted-foreground font-mono text-xs tabular-nums">
          {t("stepNumber", { number })}
        </span>
        <span className="min-w-0 break-words">{step.title}</span>
      </h3>
      <div className="flex flex-col gap-1">
        <span className="text-muted-foreground text-xs font-medium">
          {t("fields.instructions")}
        </span>
        {/* The Markdown text as written; pre-wrap keeps its list and code indents. */}
        <p className="text-foreground text-sm break-words whitespace-pre-wrap">
          {step.instructions}
        </p>
      </div>
      {step.command && (
        <div className="flex flex-col gap-1">
          <span className="text-muted-foreground text-xs font-medium">{t("fields.command")}</span>
          <pre className="bg-muted text-foreground overflow-x-auto p-3 font-mono text-xs whitespace-pre-wrap">
            <code>{step.command}</code>
          </pre>
        </div>
      )}
      <div className="flex flex-col gap-1">
        <span className="text-muted-foreground text-xs font-medium">
          {t("fields.expectedOutcome")}
        </span>
        <p className="text-foreground text-sm break-words whitespace-pre-wrap">
          {step.expectedOutcome}
        </p>
      </div>
    </li>
  );
}

/**
 * The controls the runbook implements and the inventory assets it acts on,
 * each linked to its page, so an auditor follows a procedure to what it
 * protects.
 */
function RunbookLinks({ runbook }: { runbook: Runbook }) {
  const t = useTranslations("runbooks");
  return (
    <>
      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">{t("fields.controls")}</h2>
        {runbook.controls.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("detail.noControls")}</p>
        ) : (
          <LinkedItemList>
            {runbook.controls.map((control) => (
              <LinkedItemRow
                key={control.id}
                link={<ItemKeyLink href={controlHref(control.key)}>{control.key}</ItemKeyLink>}
                name={control.name}
                trailing={<ControlOutcomeChip outcome={control.outcome} />}
              />
            ))}
          </LinkedItemList>
        )}
      </section>

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">{t("fields.assets")}</h2>
        {runbook.assets.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("detail.noAssets")}</p>
        ) : (
          <LinkedItemList>
            {runbook.assets.map((asset) => (
              <LinkedItemRow
                key={asset.id}
                link={<ItemKeyLink href={assetHref(asset.key)}>{asset.key}</ItemKeyLink>}
                name={asset.name}
                trailing={<CriticalityChip criticality={asset.criticality} />}
              />
            ))}
          </LinkedItemList>
        )}
      </section>
    </>
  );
}

function RunbookDetailSkeleton() {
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
 * One runbook: its description, the controls and assets it links, and its
 * steps in the order the agent works them. An OWNER or ADMIN of the default organization may edit and delete
 * it, as the server enforces; a delete returns to the list.
 */
export function RunbookDetail({ runbookId }: RunbookDetailProps) {
  const t = useTranslations("runbooks");
  const tErrors = useTranslations("errors");
  const dates = useDateFormat();
  const router = useRouter();
  const { data: meResponse } = useGetMe();
  const canWrite = canWriteRunbooks(meResponse?.data);
  const { data: response, isPending, isError, error, isFetching, refetch } = useRunbook(runbookId);
  const runbook: Runbook | undefined = response?.data;

  const [isEditOpen, setIsEditOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);

  if (isPending) {
    return (
      <div className={PAGE_CLASS}>
        <BackLink />
        <RunbookDetailSkeleton />
      </div>
    );
  }

  if (isError || !runbook) {
    return (
      <div className={PAGE_CLASS}>
        <BackLink />
        {runbookErrorKey(error) === "notFound" || !isError ? (
          <EmptyState title={t("notFound.title")} description={t("notFound.description")} />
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

  const editor = runbookEditorName(runbook);

  return (
    <div className={PAGE_CLASS}>
      <BackLink />
      <PageHeading
        title={`${runbook.key} ${runbook.title}`}
        actions={
          canWrite && (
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
          )
        }
      />

      <dl className="flex flex-col gap-2">
        <DetailRow label={t("detail.updatedAt")}>
          {dates.formatDateTime(runbook.updatedAt)}
        </DetailRow>
        <DetailRow label={t("detail.updatedBy")}>{editor ?? t("editorUnknown")}</DetailRow>
      </dl>

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">{t("fields.description")}</h2>
        {runbook.description ? (
          // The Markdown text as written; pre-wrap keeps its list and code indents.
          <p className="text-foreground text-sm break-words whitespace-pre-wrap">
            {runbook.description}
          </p>
        ) : (
          <p className="text-muted-foreground text-sm">{t("detail.noDescription")}</p>
        )}
      </section>

      <RunbookLinks runbook={runbook} />

      <section className="flex flex-col gap-3">
        <h2 className="text-sm font-semibold">
          {t("fields.steps")}{" "}
          <span className="text-muted-foreground font-mono text-xs tabular-nums">
            {t("stepCount", { count: runbook.steps.length })}
          </span>
        </h2>
        <ol className="flex flex-col gap-3">
          {runbook.steps.map((step, index) => (
            <StepItem key={index} step={step} number={index + 1} />
          ))}
        </ol>
      </section>

      {canWrite && (
        <>
          <RunbookDialog runbook={runbook} open={isEditOpen} onOpenChange={setIsEditOpen} />
          <RunbookDeleteDialog
            runbook={runbook}
            open={isDeleteOpen}
            onOpenChange={setIsDeleteOpen}
            onDeleted={() => router.replace(RUNBOOKS_PATH)}
          />
        </>
      )}
    </div>
  );
}

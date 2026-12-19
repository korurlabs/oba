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
import { runbookDetailHref } from "@/features/runbooks/lib/runbook-routes";
import { usePlaybook } from "../hooks/use-playbooks";
import { canWritePlaybooks } from "../lib/playbook-access";
import { playbookErrorKey } from "../lib/playbook-errors";
import { playbookEditorName } from "../lib/playbook-form";
import { PLAYBOOKS_PATH } from "../lib/playbook-routes";
import type { Playbook, PlaybookRunbook } from "../schemas";
import { PlaybookDeleteDialog } from "./playbook-delete-dialog";
import { PlaybookDialog } from "./playbook-dialog";
import { CARD_SURFACE_CLASS } from "@/lib/card-surface";
import { cn } from "@/lib/utils";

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

/** One runbook the agent may choose, with a link to it. */
function RunbookItem({ runbook }: { runbook: PlaybookRunbook }) {
  return (
    <li className={cn(CARD_SURFACE_CLASS, "p-4")}>
      <Link
        href={runbookDetailHref(runbook.runbookId)}
        className="text-foreground min-w-0 text-sm font-semibold break-words underline-offset-2 hover:underline"
      >
        <span className="font-mono text-xs">{runbook.runbookKey}</span> {runbook.runbookTitle}
      </Link>
    </li>
  );
}

/**
 * The controls the playbook implements and the inventory assets its runbooks
 * act on, each linked to its page, so an auditor follows an incident response
 * to what it protects. A playbook links no asset itself, so its assets are
 * changed on its runbooks.
 */
function PlaybookLinks({ playbook }: { playbook: Playbook }) {
  const t = useTranslations("playbooks");
  return (
    <>
      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">{t("fields.controls")}</h2>
        {playbook.controls.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("detail.noControls")}</p>
        ) : (
          <LinkedItemList>
            {playbook.controls.map((control) => (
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
        {playbook.assets.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("detail.noAssets")}</p>
        ) : (
          <>
            <p className="text-muted-foreground text-xs">{t("detail.assetsFromRunbooks")}</p>
            <LinkedItemList>
              {playbook.assets.map((asset) => (
                <LinkedItemRow
                  key={asset.id}
                  link={<ItemKeyLink href={assetHref(asset.key)}>{asset.key}</ItemKeyLink>}
                  name={asset.name}
                  trailing={<CriticalityChip criticality={asset.criticality} />}
                />
              ))}
            </LinkedItemList>
          </>
        )}
      </section>
    </>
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
 * One playbook: its scenario with any guidance for the agent, the runbooks
 * the agent may choose from, by runbook number, the controls it implements
 * and the assets of its runbooks. The agent decides
 * which apply and their order, so the list shows no order of its own. An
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

  const editor = playbookEditorName(playbook);

  return (
    <div className={PAGE_CLASS}>
      <BackLink />
      <PageHeading
        title={`${playbook.key} ${playbook.title}`}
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
          {dates.formatDateTime(playbook.updatedAt)}
        </DetailRow>
        <DetailRow label={t("detail.updatedBy")}>{editor ?? t("editorUnknown")}</DetailRow>
      </dl>

      <section className="flex flex-col gap-2">
        <h2 className="text-sm font-semibold">{t("fields.description")}</h2>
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
        <h2 className="text-sm font-semibold">
          {t("fields.runbooks")}{" "}
          <span className="text-muted-foreground font-mono text-xs tabular-nums">
            {t("runbookCount", { count: playbook.runbooks.length })}
          </span>
        </h2>
        {playbook.runbooks.length === 0 ? (
          <p className="text-muted-foreground text-sm">{t("detail.noRunbooks")}</p>
        ) : (
          <ul className="flex flex-col gap-2">
            {playbook.runbooks.map((runbook) => (
              <RunbookItem key={runbook.runbookId} runbook={runbook} />
            ))}
          </ul>
        )}
      </section>

      <PlaybookLinks playbook={playbook} />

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

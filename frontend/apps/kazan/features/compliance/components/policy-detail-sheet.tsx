"use client";

import { useState } from "react";
import { useLocale, useTranslations } from "next-intl";
import { CalendarCheck, Pencil, Trash2 } from "lucide-react";
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from "@oba/ui/components/sheet";
import { formatDateOnly } from "@oba/shared/lib/date-only";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@/components/ui/button";
import { usePolicyDetail, useReviewPolicy } from "../hooks/use-policies";
import { controlKeyHref } from "../lib/compliance-routes";
import { isPolicyReviewDue } from "../lib/policy-review";
import type { PolicyListResponse } from "../schemas";
import { ComplianceLoadError } from "./compliance-load-error";
import { ControlOutcomeChip } from "./control-outcome-chip";
import { DetailRow } from "./detail-row";

interface PolicyDetailSheetProps {
  policy: PolicyListResponse | undefined;
  open: boolean;
  canManage: boolean;
  onOpenChange: (open: boolean) => void;
  onEdit: (policy: PolicyListResponse) => void;
  onDelete: (policy: PolicyListResponse) => void;
}

/**
 * A policy in a panel beside the register: its owner, review interval and
 * dates, the controls it covers (each a link to the control list) and its
 * text. The row carries no text, controls or version, so the panel reads
 * the policy by id. Admins edit, mark it reviewed (both dates move, the text
 * stays) or delete it; members read.
 */
export function PolicyDetailSheet({
  policy: current,
  open,
  canManage,
  onOpenChange,
  onEdit,
  onDelete,
}: PolicyDetailSheetProps) {
  const t = useTranslations("compliance.policies");
  const tRegister = useTranslations("compliance.register");
  const tCommon = useTranslations("common");
  const locale = useLocale();
  // The panel keeps showing the last policy while it slides closed.
  const [policy, setPolicy] = useState(current);
  if (current && current !== policy) setPolicy(current);

  const detailQuery = usePolicyDetail(policy?.id, { enabled: open });
  const detail = detailQuery.data?.data;
  const reviewPolicy = useReviewPolicy();

  return (
    <Sheet open={open} onOpenChange={onOpenChange}>
      <SheetContent className="w-full overflow-y-auto sm:max-w-2xl">
        {policy && (
          <>
            <SheetHeader>
              <SheetTitle className="flex items-center gap-2">
                <span className="font-mono text-sm">{policy.key}</span>
                <span className="min-w-0">{policy.title}</span>
              </SheetTitle>
              <SheetDescription>{t("ownedBy", { role: policy.ownerRole })}</SheetDescription>
            </SheetHeader>
            <div className="flex flex-col gap-6 px-4 pb-6">
              {canManage && (
                <div className="flex flex-wrap gap-2">
                  <Button
                    variant="outline"
                    size="sm"
                    className="gap-1.5"
                    onClick={() => onEdit(policy)}
                  >
                    <Pencil className="size-4" aria-hidden />
                    {t("edit")}
                  </Button>
                  <Button
                    variant="outline"
                    size="sm"
                    className="gap-1.5"
                    disabled={!detail || reviewPolicy.isPending}
                    onClick={() => {
                      if (!detail) return;
                      reviewPolicy.mutate({ policyId: detail.id, version: detail.version });
                    }}
                  >
                    <CalendarCheck className="size-4" aria-hidden />
                    {reviewPolicy.isPending ? tCommon("saving") : t("markReviewed")}
                  </Button>
                  <Button
                    variant="outline"
                    size="sm"
                    className="text-destructive gap-1.5"
                    onClick={() => onDelete(policy)}
                  >
                    <Trash2 className="size-4" aria-hidden />
                    {tCommon("delete")}
                  </Button>
                </div>
              )}

              {detailQuery.isError || (!detailQuery.isPending && !detail) ? (
                <ComplianceLoadError
                  message={tRegister("detailLoadError")}
                  isRetrying={detailQuery.isFetching}
                  onRetry={() => void detailQuery.refetch()}
                />
              ) : !detail ? (
                <p className="text-muted-foreground py-8 text-center text-sm" aria-busy="true">
                  {tCommon("loading")}
                </p>
              ) : (
                <>
                  <dl className="flex flex-col gap-2">
                    <DetailRow label={t("columns.owner")}>{detail.ownerRole}</DetailRow>
                    <DetailRow label={t("columns.interval")}>
                      {t("intervalMonths", { count: detail.reviewIntervalMonths })}
                    </DetailRow>
                    <DetailRow label={t("columns.lastReviewed")}>
                      {formatDateOnly(detail.lastReviewedOn, locale)}
                    </DetailRow>
                    <DetailRow label={t("columns.nextReview")}>
                      <span className="flex items-center gap-2">
                        {formatDateOnly(detail.nextReviewOn, locale)}
                        {isPolicyReviewDue(detail.nextReviewOn) && (
                          <span className="kazan-grid-chip">{t("reviewDue")}</span>
                        )}
                      </span>
                    </DetailRow>
                  </dl>

                  <section className="flex flex-col gap-2">
                    <h3 className="kazan-grid-heading">{t("detail.controls")}</h3>
                    {detail.controls.length === 0 ? (
                      <p className="text-muted-foreground text-sm">{t("detail.noControls")}</p>
                    ) : (
                      <ul className="divide-border flex flex-col divide-y">
                        {detail.controls.map((control) => (
                          <li key={control.id} className="flex items-center gap-3 py-2">
                            <Link
                              href={controlKeyHref(control.key)}
                              className="text-primary font-mono text-xs font-semibold underline-offset-2 hover:underline"
                            >
                              {control.key}
                            </Link>
                            <span className="min-w-0 flex-1 truncate text-sm">{control.name}</span>
                            <ControlOutcomeChip outcome={control.outcome} />
                          </li>
                        ))}
                      </ul>
                    )}
                  </section>

                  <section className="flex flex-col gap-2">
                    <h3 className="kazan-grid-heading">{t("detail.text")}</h3>
                    {/* The Markdown text as written; pre-wrap keeps its list and code indents. */}
                    <p className="text-foreground text-sm break-words whitespace-pre-wrap">
                      {detail.body}
                    </p>
                  </section>
                </>
              )}
            </div>
          </>
        )}
      </SheetContent>
    </Sheet>
  );
}

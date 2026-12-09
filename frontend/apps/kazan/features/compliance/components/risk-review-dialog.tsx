"use client";

import { useMemo } from "react";
import { FormProvider, useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useTranslations } from "next-intl";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";
import {
  SelectField,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useOrganizationUsers } from "@/features/users/hooks/use-users";
import { useReviewRisk, useRiskDetail } from "../hooks/use-risks";
import { riskReviewFormDefaults, riskReviewFormToRequest } from "../lib/risk-review";
import {
  RISK_REVIEW_NOTE_MAX_LENGTH,
  RISK_REVIEW_OUTCOMES,
  createRiskReviewFormSchema,
  type RiskDetailResponse,
  type RiskListResponse,
  type RiskReviewFormInput,
  type RiskReviewFormValues,
} from "../schemas";
import { PickerLoadError } from "./picker-load-error";
import { RegisterDetailLoader } from "./register-detail-loader";

interface RiskReviewDialogProps {
  /** The risk to review, as the page shows it; the dialog reads its current version. */
  risk: RiskListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface RiskReviewFormProps {
  risk: RiskDetailResponse;
  reviewRisk: ReturnType<typeof useReviewRisk>;
  onClose: () => void;
}

/**
 * The form inside the open dialog. It mounts with the dialog's content, so
 * each opening starts from today with the member recording it as reviewer.
 * The review is sent with the version of the risk as last read: after a
 * refusal as stale the risk is read again, and the next try sends the new
 * version with the entered values kept.
 */
function RiskReviewForm({ risk, reviewRisk, onClose }: RiskReviewFormProps) {
  const t = useTranslations("compliance");
  const tReview = useTranslations("compliance.risks.review");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createRiskReviewFormSchema(t), [t]);
  const isPending = reviewRisk.isPending;

  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const usersQuery = useOrganizationUsers();
  const reviewerOptions = useMemo(
    (): SelectOption[] =>
      (usersQuery.data?.data ?? []).map((user) => {
        const name = [user.profile?.firstName, user.profile?.lastName]
          .filter((part): part is string => !!part?.trim())
          .join(" ");
        return { value: user.id, label: name || user.email };
      }),
    [usersQuery.data?.data]
  );
  const outcomeOptions = useMemo(
    (): SelectOption[] =>
      RISK_REVIEW_OUTCOMES.map((value) => ({ value, label: tReview(`outcomes.${value}`) })),
    [tReview]
  );

  const form = useForm<RiskReviewFormInput, unknown, RiskReviewFormValues>({
    resolver: zodResolver(schema),
    defaultValues: riskReviewFormDefaults(me?.id),
    mode: "onChange",
  });

  // A failed request is surfaced by the mutation's toast; the dialog then
  // stays open with the entered values.
  const onSubmit = (values: RiskReviewFormValues) => {
    reviewRisk.mutate(
      { riskId: risk.id, data: riskReviewFormToRequest(values, risk.version) },
      { onSuccess: onClose }
    );
  };

  return (
    <>
      <DialogHeader>
        <DialogTitle>{tReview("title", { key: risk.key })}</DialogTitle>
        <DialogDescription>{tReview("description")}</DialogDescription>
      </DialogHeader>

      <FormProvider {...form}>
        <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              name="reviewedOn"
              type="date"
              label={tReview("fields.reviewedOn")}
              control={form.control}
              required
              disabled={isPending}
            />
            <SelectField
              name="outcome"
              label={tReview("fields.outcome")}
              control={form.control}
              required
              options={outcomeOptions}
              placeholder={tReview("fields.outcomePlaceholder")}
              disabled={isPending}
            />
          </div>
          <p className="text-muted-foreground text-xs">{tReview("fields.outcomeHint")}</p>

          <div className="flex flex-col gap-1">
            <SelectField
              isMulti
              name="reviewerIds"
              label={tReview("fields.reviewers")}
              description={tReview("fields.reviewersHint")}
              control={form.control}
              options={reviewerOptions}
              placeholder={tReview("fields.reviewersPlaceholder")}
              isLoading={usersQuery.isPending}
              disabled={isPending}
            />
            {usersQuery.isError && (
              <PickerLoadError
                isRetrying={usersQuery.isFetching}
                onRetry={() => void usersQuery.refetch()}
              />
            )}
          </div>

          <TextareaField
            name="note"
            label={tReview("fields.note")}
            description={tReview("fields.noteHint")}
            control={form.control}
            required
            rows={4}
            maxLength={RISK_REVIEW_NOTE_MAX_LENGTH}
            disabled={isPending}
          />

          <TextField
            name="nextReviewAt"
            type="date"
            label={tReview("fields.nextReviewAt")}
            description={tReview("fields.nextReviewHint")}
            control={form.control}
            required
            disabled={isPending}
          />

          <DialogFooter>
            <Button type="button" variant="ghost" onClick={onClose} disabled={isPending}>
              {tCommon("cancel")}
            </Button>
            <Button type="submit" disabled={isPending || !form.formState.isValid}>
              {isPending ? tCommon("saving") : tReview("submit")}
            </Button>
          </DialogFooter>
        </form>
      </FormProvider>
    </>
  );
}

/**
 * Records a review of a risk: the day it was held, who took part, what it
 * decided, a note for the record and the day of the next review. An approval
 * or an accepted residual level approves the risk in the reviewers' names.
 * Reviews are never edited; a correction is a new review.
 */
export function RiskReviewDialog({ risk, open, onOpenChange }: RiskReviewDialogProps) {
  const tReview = useTranslations("compliance.risks.review");
  const detailQuery = useRiskDetail(risk.id, { enabled: open });
  const reviewRisk = useReviewRisk();

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (reviewRisk.isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[600px]">
        <RegisterDetailLoader title={tReview("title", { key: risk.key })} query={detailQuery}>
          {(detail) => (
            <RiskReviewForm
              key={detail.id}
              risk={detail}
              reviewRisk={reviewRisk}
              onClose={() => onOpenChange(false)}
            />
          )}
        </RegisterDetailLoader>
      </DialogContent>
    </Dialog>
  );
}

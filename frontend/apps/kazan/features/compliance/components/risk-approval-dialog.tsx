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
import { TextField, TextareaField } from "@oba/shared/features/form";
import { useApproveRisk, useRiskDetail } from "../hooks/use-risks";
import { riskErrorKey } from "../lib/register-errors";
import { riskApprovalFormDefaults, riskApprovalFormToRequest } from "../lib/risk-review";
import {
  RISK_APPROVAL_NOTE_MAX_LENGTH,
  createRiskApprovalFormSchema,
  type RiskApprovalFormInput,
  type RiskApprovalFormValues,
  type RiskDetailResponse,
  type RiskListResponse,
} from "../schemas";
import { RegisterDetailLoader } from "./register-detail-loader";

interface RiskApprovalDialogProps {
  /** The risk to approve, as the page shows it; the dialog reads its current version. */
  risk: RiskListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface RiskApprovalFormProps {
  risk: RiskDetailResponse;
  approveRisk: ReturnType<typeof useApproveRisk>;
  onClose: () => void;
}

/**
 * The form inside the open dialog. The approval is sent with the version of
 * the risk the page shows, so the owner approves the assessment they read.
 */
function RiskApprovalForm({ risk, approveRisk, onClose }: RiskApprovalFormProps) {
  const t = useTranslations("compliance");
  const tApprove = useTranslations("compliance.risks.approve");
  const tReview = useTranslations("compliance.risks.review");
  const tCommon = useTranslations("common");
  const isPending = approveRisk.isPending;
  const schema = useMemo(() => createRiskApprovalFormSchema(t), [t]);

  const form = useForm<RiskApprovalFormInput, unknown, RiskApprovalFormValues>({
    resolver: zodResolver(schema),
    defaultValues: riskApprovalFormDefaults(),
    mode: "onChange",
  });

  // A failed request is surfaced by the mutation's toast. A next review the
  // server refuses is also marked on its field, where the owner corrects it.
  // A risk changed since it was read closes the dialog, so the owner reloads
  // the page and sees the change before approving again.
  const onError = (error: Error) => {
    const key = riskErrorKey(error);
    if (key === "stale") {
      onClose();
      return;
    }
    if (key === "nextReviewOutOfRange") {
      form.setError("nextReviewOn", { message: t(`risks.errors.${key}`) });
    }
  };
  const onSubmit = (values: RiskApprovalFormValues) => {
    approveRisk.mutate(
      { riskId: risk.id, data: riskApprovalFormToRequest(values, risk.version) },
      { onSuccess: onClose, onError }
    );
  };

  return (
    <>
      <DialogHeader>
        <DialogTitle>{tApprove("title", { key: risk.key })}</DialogTitle>
        <DialogDescription>{tApprove("description")}</DialogDescription>
      </DialogHeader>

      <FormProvider {...form}>
        <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
          <TextField
            name="nextReviewOn"
            type="date"
            label={tReview("fields.nextReviewOn")}
            description={tApprove("nextReviewHint")}
            control={form.control}
            required
            disabled={isPending}
          />

          <TextareaField
            name="note"
            label={tReview("fields.note")}
            description={tApprove("noteHint")}
            control={form.control}
            rows={3}
            maxLength={RISK_APPROVAL_NOTE_MAX_LENGTH}
            disabled={isPending}
          />

          <DialogFooter>
            <Button type="button" variant="ghost" onClick={onClose} disabled={isPending}>
              {tCommon("cancel")}
            </Button>
            <Button type="submit" disabled={isPending || !form.formState.isValid}>
              {isPending ? tCommon("saving") : tApprove("submit")}
            </Button>
          </DialogFooter>
        </form>
      </FormProvider>
    </>
  );
}

/**
 * The risk owner's approval of a risk: the owner approves its treatment plan
 * and accepts its residual risk, and plans the next review. The approval is
 * dated today in the owner's name and is added to the review history.
 */
export function RiskApprovalDialog({ risk, open, onOpenChange }: RiskApprovalDialogProps) {
  const tApprove = useTranslations("compliance.risks.approve");
  const detailQuery = useRiskDetail(risk.id, { enabled: open });
  const approveRisk = useApproveRisk();

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (approveRisk.isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[520px]">
        <RegisterDetailLoader title={tApprove("title", { key: risk.key })} query={detailQuery}>
          {(detail) => (
            <RiskApprovalForm
              key={detail.id}
              risk={detail}
              approveRisk={approveRisk}
              onClose={() => onOpenChange(false)}
            />
          )}
        </RegisterDetailLoader>
      </DialogContent>
    </Dialog>
  );
}

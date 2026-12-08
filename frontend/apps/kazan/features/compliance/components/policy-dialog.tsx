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
import { useControls } from "../hooks/use-controls";
import { useCreatePolicy, usePolicyDetail, useUpdatePolicy } from "../hooks/use-policies";
import {
  policyFormDefaults,
  policyFormToRequest,
  policyFormToUpdateRequest,
} from "../lib/register-forms";
import {
  POLICY_BODY_MAX_LENGTH,
  POLICY_OWNER_ROLE_MAX_LENGTH,
  POLICY_REVIEW_INTERVAL_MAX,
  POLICY_REVIEW_INTERVAL_MIN,
  POLICY_TITLE_MAX_LENGTH,
  createPolicyFormSchema,
  type PolicyDetailResponse,
  type PolicyFormInput,
  type PolicyFormValues,
  type PolicyListResponse,
} from "../schemas";
import { PickerLoadError } from "./picker-load-error";
import { RegisterDetailLoader } from "./register-detail-loader";

interface PolicyDialogProps {
  /** The policy to edit; absent when one is added. */
  policy?: PolicyListResponse;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

interface PolicyFormProps {
  policy?: PolicyDetailResponse;
  createPolicy: ReturnType<typeof useCreatePolicy>;
  updatePolicy: ReturnType<typeof useUpdatePolicy>;
  onClose: () => void;
}

/**
 * The form inside the open dialog. It mounts with the dialog's content, so
 * the control picker loads only while the dialog is open and each opening
 * starts from the policy it was opened for.
 */
function PolicyForm({ policy, createPolicy, updatePolicy, onClose }: PolicyFormProps) {
  const t = useTranslations("compliance");
  const tPolicies = useTranslations("compliance.policies");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createPolicyFormSchema(t), [t]);
  const isPending = createPolicy.isPending || updatePolicy.isPending;

  // The linked controls first, so a saved link keeps its label.
  const controlsQuery = useControls();
  const controlOptions = useMemo((): SelectOption[] => {
    const byId = new Map<string, SelectOption>();
    for (const control of policy?.controls ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    for (const control of controlsQuery.data?.data ?? []) {
      byId.set(control.id, { value: control.id, label: `${control.key} · ${control.name}` });
    }
    return [...byId.values()];
  }, [policy?.controls, controlsQuery.data?.data]);

  const form = useForm<PolicyFormInput, unknown, PolicyFormValues>({
    resolver: zodResolver(schema),
    defaultValues: policyFormDefaults(policy),
    mode: "onChange",
  });

  // A failed request is surfaced by the mutation's toast; the dialog then
  // stays open with the entered values, except after a stale save, which
  // refills it with the latest copy.
  const onSubmit = (values: PolicyFormValues) => {
    if (policy) {
      const data = policyFormToUpdateRequest(values, policy.version);
      updatePolicy.mutate({ policyId: policy.id, data }, { onSuccess: onClose });
      return;
    }
    createPolicy.mutate(policyFormToRequest(values), { onSuccess: onClose });
  };

  return (
    <>
      <DialogHeader>
        <DialogTitle>
          {policy ? tPolicies("editTitle", { key: policy.key }) : tPolicies("add")}
        </DialogTitle>
        <DialogDescription>{tPolicies("dialogDescription")}</DialogDescription>
      </DialogHeader>

      <FormProvider {...form}>
        <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
          <TextField
            name="title"
            label={tPolicies("fields.title")}
            control={form.control}
            required
            autoComplete="off"
            maxLength={POLICY_TITLE_MAX_LENGTH}
            disabled={isPending}
          />

          <div className="grid gap-4 sm:grid-cols-2">
            <TextField
              name="ownerRole"
              label={tPolicies("fields.ownerRole")}
              description={tPolicies("fields.ownerRoleHint")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={POLICY_OWNER_ROLE_MAX_LENGTH}
              disabled={isPending}
            />
            <TextField
              name="reviewIntervalMonths"
              type="number"
              inputMode="numeric"
              label={tPolicies("fields.reviewInterval")}
              description={tPolicies("fields.reviewIntervalHint")}
              control={form.control}
              required
              min={POLICY_REVIEW_INTERVAL_MIN}
              max={POLICY_REVIEW_INTERVAL_MAX}
              step={1}
              disabled={isPending}
            />
          </div>

          <TextareaField
            name="body"
            label={tPolicies("fields.body")}
            description={tPolicies("fields.bodyHint")}
            control={form.control}
            required
            rows={14}
            maxLength={POLICY_BODY_MAX_LENGTH}
            className="font-mono text-sm"
            disabled={isPending}
          />

          <div className="flex flex-col gap-1">
            <SelectField
              isMulti
              name="controlIds"
              label={tPolicies("fields.controls")}
              description={tPolicies("fields.controlsHint")}
              control={form.control}
              options={controlOptions}
              placeholder={tPolicies("fields.controlsPlaceholder")}
              isLoading={controlsQuery.isPending}
              disabled={isPending}
            />
            {controlsQuery.isError && (
              <PickerLoadError
                isRetrying={controlsQuery.isFetching}
                onRetry={() => void controlsQuery.refetch()}
              />
            )}
          </div>

          <DialogFooter>
            <Button type="button" variant="ghost" onClick={onClose} disabled={isPending}>
              {tCommon("cancel")}
            </Button>
            <Button type="submit" disabled={isPending || !form.formState.isValid}>
              {isPending ? tCommon("saving") : tCommon("save")}
            </Button>
          </DialogFooter>
        </form>
      </FormProvider>
    </>
  );
}

/**
 * Adds or edits a policy: its title, the role that owns it, how often it is
 * reviewed, its Markdown text and the controls it covers. A new policy counts
 * as reviewed on the day it is created; an edit that changes the interval
 * moves the next review from the last one. An edit reads the policy by id
 * first, since only the detail carries the text and the version.
 */
export function PolicyDialog({ policy, open, onOpenChange }: PolicyDialogProps) {
  const tPolicies = useTranslations("compliance.policies");
  const detailQuery = usePolicyDetail(policy?.id, { enabled: open });
  const createPolicy = useCreatePolicy();
  const updatePolicy = useUpdatePolicy();
  const isPending = createPolicy.isPending || updatePolicy.isPending;

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[760px]">
        {policy ? (
          <RegisterDetailLoader
            title={tPolicies("editTitle", { key: policy.key })}
            query={detailQuery}
          >
            {(detail) => (
              // A new version, such as the one a stale save refetches, refills the form.
              <PolicyForm
                key={`${detail.id}:${detail.version}`}
                policy={detail}
                createPolicy={createPolicy}
                updatePolicy={updatePolicy}
                onClose={() => onOpenChange(false)}
              />
            )}
          </RegisterDetailLoader>
        ) : (
          <PolicyForm
            createPolicy={createPolicy}
            updatePolicy={updatePolicy}
            onClose={() => onOpenChange(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

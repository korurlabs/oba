"use client";

import { useEffect, useMemo, useState } from "react";
import { FormProvider, useForm, useWatch, type Control as FormControlType } from "react-hook-form";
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
import { FormControl, FormField, FormItem, FormLabel, FormMessage } from "@/components/ui/form";
import {
  SelectField,
  SelectFieldStandalone,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { useVulnerabilities } from "@/features/vulnerabilities/hooks/use-vulnerabilities";
import { useAllAssets } from "../hooks/use-assets";
import { useSaveRisk } from "../hooks/use-risks";
import { useRequirements } from "../hooks/use-statement-of-applicability";
import { riskLevelFromScore } from "../lib/risk-register";
import { riskFormDefaults, riskFormToRequest, sameIds } from "../lib/register-forms";
import {
  ISO27001_FRAMEWORK_KEY,
  RISK_APPROVALS,
  RISK_APPROVED_BY_MAX_LENGTH,
  RISK_CATEGORY_MAX_LENGTH,
  RISK_JUSTIFICATION_MAX_LENGTH,
  RISK_LEVELS,
  RISK_OWNER_ROLE_MAX_LENGTH,
  RISK_RATINGS,
  RISK_STATUSES,
  RISK_TEXT_MAX_LENGTH,
  RISK_TITLE_MAX_LENGTH,
  RISK_TREATMENTS,
  RiskApproval,
  RiskLevelSchema,
  RiskTreatment,
  createRiskFormSchema,
  type Risk,
  type RiskFormInput,
  type RiskFormValues,
} from "../schemas";
import { RiskLevelChip } from "./register-chips";

/** Vulnerabilities offered at once by the picker; the search narrows them on the server. */
const VULNERABILITY_PICKER_AMOUNT = 50;

interface RiskDialogProps {
  /** The risk to edit; absent when one is added. */
  risk?: Risk;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/** The score and level of the ratings being chosen, as the list will show them. */
function ScorePreview() {
  const t = useTranslations("compliance.risks");
  const [likelihood, impact] = useWatch<RiskFormInput, ["likelihood", "impact"]>({
    name: ["likelihood", "impact"],
  });
  const score = Number(likelihood) * Number(impact);
  const valid = Number.isInteger(score) && score >= 1 && score <= 25;
  return (
    <div className="flex min-h-8 items-center gap-3" aria-live="polite">
      <span className="kazan-grid-label">{t("fields.score")}</span>
      {valid ? (
        <>
          <span className="font-mono text-sm font-semibold tabular-nums">{score}</span>
          <RiskLevelChip level={riskLevelFromScore(score)} />
          <span className="text-muted-foreground text-xs">{t("fields.inherentHint")}</span>
        </>
      ) : (
        <span className="text-muted-foreground text-sm">–</span>
      )}
    </div>
  );
}

interface MultiSelectFormFieldProps {
  control: FormControlType<RiskFormInput, unknown, RiskFormValues>;
  name: "assetIds" | "requirementIds" | "vulnerabilityIds";
  label: string;
  description?: string;
  required?: boolean;
  options: SelectOption[];
  placeholder: string;
  isLoading: boolean;
  disabled: boolean;
  onSearchChange?: (search: string) => void;
}

/** A multi-select bound to one of the risk's link lists. */
function MultiSelectFormField({
  control,
  name,
  label,
  description,
  required,
  options,
  placeholder,
  isLoading,
  disabled,
  onSearchChange,
}: MultiSelectFormFieldProps) {
  return (
    <FormField
      control={control}
      name={name}
      render={({ field }) => (
        <FormItem>
          <div className="flex items-center gap-1 leading-5">
            <FormLabel>{label}</FormLabel>
            {required && <span className="text-destructive text-sm">*</span>}
          </div>
          <FormControl>
            <SelectFieldStandalone
              isMulti
              value={field.value}
              onValueChange={field.onChange}
              options={options}
              placeholder={placeholder}
              isLoading={isLoading}
              disabled={disabled}
              onSearchChange={onSearchChange}
            />
          </FormControl>
          {description && <p className="text-muted-foreground text-xs">{description}</p>}
          <FormMessage />
        </FormItem>
      )}
    />
  );
}

/**
 * Adds or edits a risk: a scenario on at least one asset, rated for
 * likelihood and impact before the organization's own controls, with its
 * treatment, approval and links to Annex A requirements and vulnerabilities.
 * The score and level preview live; approval date and approvers show only
 * for an approved risk, the justification only for acceptance. The Kazan
 * controls of the risk follow from its requirements and are shown read-only.
 */
export function RiskDialog({ risk, open, onOpenChange }: RiskDialogProps) {
  const t = useTranslations("compliance");
  const tRisks = useTranslations("compliance.risks");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createRiskFormSchema(t), [t]);
  const saveRisk = useSaveRisk();
  const isPending = saveRisk.isPending;

  const assetsQuery = useAllAssets();
  const requirementsQuery = useRequirements({
    frameworkKey: ISO27001_FRAMEWORK_KEY,
    sortBy: "sortOrder",
    sortDirection: "asc",
  });
  const [vulnerabilitySearch, setVulnerabilitySearch] = useState("");
  const vulnerabilitiesQuery = useVulnerabilities({
    page: 1,
    amount: VULNERABILITY_PICKER_AMOUNT,
    sortBy: "key",
    sortDirection: "asc",
    search: vulnerabilitySearch.trim() || undefined,
  });

  const assetOptions = useMemo((): SelectOption[] => {
    const options = new Map<string, SelectOption>();
    for (const asset of risk?.assets ?? []) {
      options.set(asset.id, { value: asset.id, label: `${asset.key} · ${asset.name}` });
    }
    for (const asset of assetsQuery.data?.data ?? []) {
      options.set(asset.id, { value: asset.id, label: `${asset.key} · ${asset.name}` });
    }
    return [...options.values()];
  }, [risk?.assets, assetsQuery.data?.data]);
  const requirementOptions = useMemo((): SelectOption[] => {
    const options = new Map<string, SelectOption>();
    for (const requirement of risk?.requirements ?? []) {
      options.set(requirement.id, {
        value: requirement.id,
        label: `${requirement.code} ${requirement.title}`,
      });
    }
    for (const requirement of requirementsQuery.data?.data ?? []) {
      options.set(requirement.id, {
        value: requirement.id,
        label: `${requirement.code} ${requirement.title}`,
      });
    }
    return [...options.values()];
  }, [risk?.requirements, requirementsQuery.data?.data]);
  const vulnerabilityOptions = useMemo((): SelectOption[] => {
    const options = new Map<string, SelectOption>();
    for (const vulnerability of risk?.vulnerabilities ?? []) {
      options.set(vulnerability.id, {
        value: vulnerability.id,
        label: `${vulnerability.key} · ${vulnerability.title}`,
      });
    }
    for (const vulnerability of vulnerabilitiesQuery.data?.data ?? []) {
      options.set(vulnerability.id, {
        value: vulnerability.id,
        label: `${vulnerability.key} · ${vulnerability.title}`,
      });
    }
    return [...options.values()];
  }, [risk?.vulnerabilities, vulnerabilitiesQuery.data?.data]);

  const ratingOptions = useMemo(
    (): SelectOption[] =>
      RISK_RATINGS.map((value) => ({ value: String(value), label: String(value) })),
    []
  );
  const treatmentOptions = useMemo(
    (): SelectOption[] =>
      RISK_TREATMENTS.map((value) => ({ value, label: tRisks(`treatments.${value}`) })),
    [tRisks]
  );
  const statusOptions = useMemo(
    (): SelectOption[] =>
      RISK_STATUSES.map((value) => ({ value, label: tRisks(`statuses.${value}`) })),
    [tRisks]
  );
  const approvalOptions = useMemo(
    (): SelectOption[] =>
      RISK_APPROVALS.map((value) => ({ value, label: tRisks(`approvals.${value}`) })),
    [tRisks]
  );
  const levelOptions = useMemo(
    (): SelectOption[] => RISK_LEVELS.map((value) => ({ value, label: tRisks(`levels.${value}`) })),
    [tRisks]
  );

  const form = useForm<RiskFormInput, unknown, RiskFormValues>({
    resolver: zodResolver(schema),
    defaultValues: riskFormDefaults(risk),
    mode: "onChange",
  });
  const [approval, treatment] = useWatch({
    control: form.control,
    name: ["approval", "treatment"],
  });

  // The dialog stays mounted between uses, so each opening starts from the
  // risk it was opened for.
  useEffect(() => {
    if (open) form.reset(riskFormDefaults(risk));
  }, [open, risk, form]);

  const onSubmit = (values: RiskFormValues) => {
    const initialRequirementIds = risk?.requirements.map((requirement) => requirement.id) ?? [];
    const requirementsChanged = !sameIds(initialRequirementIds, values.requirementIds);
    saveRisk.mutate(
      {
        riskId: risk?.id,
        data: riskFormToRequest(values),
        requirementIds: requirementsChanged ? values.requirementIds : null,
      },
      { onSuccess: () => onOpenChange(false) }
    );
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[720px]">
        <DialogHeader>
          <DialogTitle>{risk ? tRisks("editTitle", { key: risk.key }) : tRisks("add")}</DialogTitle>
          <DialogDescription>{tRisks("dialogDescription")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="title"
              label={tRisks("fields.title")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={RISK_TITLE_MAX_LENGTH}
              disabled={isPending}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                name="category"
                label={tRisks("fields.category")}
                control={form.control}
                autoComplete="off"
                maxLength={RISK_CATEGORY_MAX_LENGTH}
                disabled={isPending}
              />
              <TextField
                name="ownerRole"
                label={tRisks("fields.ownerRole")}
                description={tRisks("fields.ownerRoleHint")}
                control={form.control}
                required
                autoComplete="off"
                maxLength={RISK_OWNER_ROLE_MAX_LENGTH}
                disabled={isPending}
              />
            </div>

            <MultiSelectFormField
              control={form.control}
              name="assetIds"
              label={tRisks("fields.assets")}
              description={tRisks("fields.assetsHint")}
              required
              options={assetOptions}
              placeholder={tRisks("fields.assetsPlaceholder")}
              isLoading={assetsQuery.isPending}
              disabled={isPending}
            />

            <TextareaField
              name="description"
              label={tRisks("fields.description")}
              description={tRisks("fields.markdownHint")}
              control={form.control}
              rows={4}
              maxLength={RISK_TEXT_MAX_LENGTH}
              disabled={isPending}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <SelectField
                name="likelihood"
                label={tRisks("fields.likelihood")}
                control={form.control}
                required
                options={ratingOptions}
                disabled={isPending}
              />
              <SelectField
                name="impact"
                label={tRisks("fields.impact")}
                control={form.control}
                required
                options={ratingOptions}
                disabled={isPending}
              />
            </div>

            <ScorePreview />

            <div className="grid gap-4 sm:grid-cols-2">
              <SelectField
                name="treatment"
                label={tRisks("fields.treatment")}
                control={form.control}
                required
                options={treatmentOptions}
                disabled={isPending}
              />
              <SelectField
                name="status"
                label={tRisks("fields.status")}
                control={form.control}
                required
                options={statusOptions}
                disabled={isPending}
              />
            </div>

            {treatment === RiskTreatment.ACCEPTANCE && (
              <TextareaField
                name="acceptanceJustification"
                label={tRisks("fields.acceptanceJustification")}
                description={tRisks("fields.acceptanceHint")}
                control={form.control}
                required
                rows={3}
                maxLength={RISK_JUSTIFICATION_MAX_LENGTH}
                disabled={isPending}
              />
            )}

            <TextareaField
              name="treatmentPlan"
              label={tRisks("fields.treatmentPlan")}
              description={tRisks("fields.markdownHint")}
              control={form.control}
              rows={4}
              maxLength={RISK_TEXT_MAX_LENGTH}
              disabled={isPending}
            />

            {/* The select holds "" for no choice, the form holds null for "not assessed yet". */}
            <FormField
              control={form.control}
              name="residualLevel"
              render={({ field }) => (
                <FormItem>
                  <FormLabel>{tRisks("fields.residualLevel")}</FormLabel>
                  <FormControl>
                    <SelectFieldStandalone
                      value={field.value ?? ""}
                      onValueChange={(value) => {
                        const parsed = RiskLevelSchema.safeParse(value);
                        field.onChange(parsed.success ? parsed.data : null);
                      }}
                      options={levelOptions}
                      placeholder={tRisks("fields.residualPlaceholder")}
                      clearable
                      disabled={isPending}
                    />
                  </FormControl>
                  <p className="text-muted-foreground text-xs">{tRisks("fields.residualHint")}</p>
                  <FormMessage />
                </FormItem>
              )}
            />

            <SelectField
              name="approval"
              label={tRisks("fields.approval")}
              control={form.control}
              required
              options={approvalOptions}
              disabled={isPending}
            />

            {approval === RiskApproval.APPROVED && (
              <div className="grid gap-4 sm:grid-cols-2">
                <TextField
                  name="approvedOn"
                  type="date"
                  label={tRisks("fields.approvedOn")}
                  control={form.control}
                  required
                  disabled={isPending}
                />
                <TextField
                  name="approvedBy"
                  label={tRisks("fields.approvedBy")}
                  description={tRisks("fields.approvedByHint")}
                  control={form.control}
                  required
                  autoComplete="off"
                  maxLength={RISK_APPROVED_BY_MAX_LENGTH}
                  disabled={isPending}
                />
              </div>
            )}

            <MultiSelectFormField
              control={form.control}
              name="requirementIds"
              label={tRisks("fields.requirements")}
              description={tRisks("fields.requirementsHint")}
              options={requirementOptions}
              placeholder={tRisks("fields.requirementsPlaceholder")}
              isLoading={requirementsQuery.isPending}
              disabled={isPending}
            />

            {risk && risk.controls.length > 0 && (
              <div className="flex flex-col gap-1">
                <span className="kazan-grid-label">{tRisks("fields.derivedControls")}</span>
                <p className="text-muted-foreground text-xs">
                  {risk.controls.map((control) => control.key).join(", ")}
                </p>
              </div>
            )}

            <MultiSelectFormField
              control={form.control}
              name="vulnerabilityIds"
              label={tRisks("fields.vulnerabilities")}
              description={tRisks("fields.vulnerabilitiesHint")}
              options={vulnerabilityOptions}
              placeholder={tRisks("fields.vulnerabilitiesPlaceholder")}
              isLoading={vulnerabilitiesQuery.isFetching}
              disabled={isPending}
              onSearchChange={setVulnerabilitySearch}
            />

            <DialogFooter>
              <Button
                type="button"
                variant="ghost"
                onClick={() => handleOpenChange(false)}
                disabled={isPending}
              >
                {tCommon("cancel")}
              </Button>
              <Button type="submit" disabled={isPending || !form.formState.isValid}>
                {isPending ? tCommon("saving") : tCommon("save")}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}

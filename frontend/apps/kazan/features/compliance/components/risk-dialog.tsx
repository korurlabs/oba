"use client";

import { useMemo, useState } from "react";
import { FormProvider, useForm, useWatch } from "react-hook-form";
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
import { useOrganizationMembers } from "@/features/users/hooks/use-organization-members";
import { useVulnerabilities } from "@/features/vulnerabilities/hooks/use-vulnerabilities";
import { useAssetPicker } from "../hooks/use-asset-picker";
import { useCreateRisk, useRiskDetail, useUpdateRisk, type SavedRisk } from "../hooks/use-risks";
import { useControls } from "../hooks/use-controls";
import { assetOption } from "../lib/asset-inventory";
import { riskLevelFromScore, riskRatingText } from "../lib/risk-register";
import { internalAuditorIds, reviewerName, riskOwnerOptions } from "../lib/risk-review";
import {
  riskFormDefaults,
  riskFormToRequest,
  riskFormToUpdateRequest,
} from "../lib/register-forms";
import {
  RISK_APPROVALS,
  RISK_APPROVED_BY_MAX_LENGTH,
  RISK_CATEGORY_MAX_LENGTH,
  RISK_JUSTIFICATION_MAX_LENGTH,
  RISK_LEVELS,
  RISK_RATING_MIN,
  RISK_RATINGS,
  RISK_SCORE_MAX,
  RISK_STATUSES,
  RISK_TEXT_MAX_LENGTH,
  RISK_TITLE_MAX_LENGTH,
  RISK_TREATMENTS,
  RiskApproval,
  RiskLevelSchema,
  RiskTreatment,
  SortDirection,
  createRiskFormSchema,
  type RiskDetailResponse,
  type RiskListResponse,
  type RiskFormInput,
  type RiskFormValues,
} from "../schemas";
import { PickerLoadError } from "./picker-load-error";
import { RiskLevelChip } from "./register-chips";
import { RegisterDetailLoader } from "./register-detail-loader";

/** Vulnerabilities offered at once by the picker; the search narrows them on the server. */
const VULNERABILITY_PICKER_AMOUNT = 50;

interface RiskDialogProps {
  /** The risk to edit; absent when one is added. */
  risk?: RiskListResponse;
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
  const valid =
    Number.isInteger(score) &&
    score >= RISK_RATING_MIN * RISK_RATING_MIN &&
    score <= RISK_SCORE_MAX;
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

/** Options keyed by id, the linked items first so a saved link keeps its label. */
function mergeOptions(...lists: SelectOption[][]): SelectOption[] {
  const byId = new Map<string, SelectOption>();
  for (const list of lists) for (const option of list) byId.set(option.value, option);
  return [...byId.values()];
}

interface RiskFormProps {
  risk?: RiskDetailResponse;
  createRisk: ReturnType<typeof useCreateRisk>;
  updateRisk: ReturnType<typeof useUpdateRisk>;
  onClose: () => void;
}

/**
 * The form inside the open dialog. It mounts with the dialog's content, so
 * its picker queries run only while the dialog is open and each opening
 * starts from the risk it was opened for. When a risk is saved but its
 * control or vulnerability links fail, the form keeps editing the saved
 * risk, so a retry updates it instead of creating a second one.
 */
function RiskForm({ risk, createRisk, updateRisk, onClose }: RiskFormProps) {
  const t = useTranslations("compliance");
  const tRisks = useTranslations("compliance.risks");
  const tCommon = useTranslations("common");
  const [saved, setSaved] = useState<RiskDetailResponse | undefined>(undefined);
  const target = saved ?? risk;
  const isPending = createRisk.isPending || updateRisk.isPending;

  // Only an active member who is not an internal auditor may own a risk; the
  // saved owner keeps its label even after leaving, so an edit shows who
  // owned it, and the form refuses that owner once they became an auditor.
  const membersQuery = useOrganizationMembers();
  const members = membersQuery.data?.data;
  const auditorIds = useMemo(() => internalAuditorIds(members ?? []), [members]);
  const schema = useMemo(() => createRiskFormSchema(t, undefined, auditorIds), [t, auditorIds]);
  const ownerOptions = useMemo(() => {
    const auditorLabel = tRisks("fields.ownerInternalAuditor");
    const savedOwner: SelectOption[] = target
      ? [
          auditorIds.has(target.owner.id)
            ? {
                value: target.owner.id,
                label: reviewerName(target.owner),
                disabled: true,
                disabledLabel: auditorLabel,
              }
            : { value: target.owner.id, label: reviewerName(target.owner) },
        ]
      : [];
    return mergeOptions(savedOwner, riskOwnerOptions(members ?? [], auditorLabel));
  }, [target, members, auditorIds, tRisks]);

  const controlsQuery = useControls();
  const [vulnerabilitySearch, setVulnerabilitySearch] = useState("");
  const vulnerabilitiesQuery = useVulnerabilities({
    page: 1,
    amount: VULNERABILITY_PICKER_AMOUNT,
    sortBy: "key",
    sortDirection: SortDirection.asc,
    search: vulnerabilitySearch.trim() || undefined,
  });

  const controlOptions = useMemo(
    () =>
      mergeOptions(
        (target?.controls ?? []).map((control) => ({
          value: control.id,
          label: `${control.key} · ${control.name}`,
        })),
        (controlsQuery.data?.data ?? []).map((control) => ({
          value: control.id,
          label: `${control.key} · ${control.name}`,
        }))
      ),
    [target?.controls, controlsQuery.data?.data]
  );
  const vulnerabilityOptions = useMemo(
    () =>
      mergeOptions(
        (target?.vulnerabilities ?? []).map((vulnerability) => ({
          value: vulnerability.id,
          label: `${vulnerability.key} · ${vulnerability.title}`,
        })),
        (vulnerabilitiesQuery.data?.data ?? []).map((vulnerability) => ({
          value: vulnerability.id,
          label: `${vulnerability.key} · ${vulnerability.title}`,
        }))
      ),
    [target?.vulnerabilities, vulnerabilitiesQuery.data?.data]
  );

  const likelihoodOptions = useMemo(
    (): SelectOption[] =>
      RISK_RATINGS.map((value) => ({
        value: String(value),
        label: riskRatingText(tRisks, "likelihood", value)?.label ?? String(value),
      })),
    [tRisks]
  );
  const impactOptions = useMemo(
    (): SelectOption[] =>
      RISK_RATINGS.map((value) => ({
        value: String(value),
        label: riskRatingText(tRisks, "impact", value)?.label ?? String(value),
      })),
    [tRisks]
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
  // The chosen rating's definition shows under its field, so it is rated
  // against the organization's fixed criteria.
  const [likelihood, impact] = useWatch({
    control: form.control,
    name: ["likelihood", "impact"],
  });
  const likelihoodText = riskRatingText(tRisks, "likelihood", Number(likelihood));
  const impactText = riskRatingText(tRisks, "impact", Number(impact));
  const [approval, treatment, assetIds] = useWatch({
    control: form.control,
    name: ["approval", "treatment", "assetIds"],
  });
  // The saved links keep their labels while the search shows other assets.
  const linkedAssetOptions = useMemo(
    () => (target?.assets ?? []).map((asset) => assetOption(asset)),
    [target?.assets]
  );
  const assetPicker = useAssetPicker({ selectedIds: assetIds, known: linkedAssetOptions });
  const assetsQuery = assetPicker.query;

  // A failed request is surfaced by the mutation's toast; the dialog then
  // stays open with the entered values, except after a stale save, which
  // refills it with the latest copy. A new risk whose links failed keeps
  // editing the created risk.
  const onSubmit = (values: RiskFormValues) => {
    const onSuccess = (result: SavedRisk) => {
      if (result.linkError) {
        setSaved(result.risk);
        return;
      }
      onClose();
    };
    if (target) {
      const data = riskFormToUpdateRequest(values, target.version);
      updateRisk.mutate({ riskId: target.id, data }, { onSuccess });
      return;
    }
    const links = {
      controlIds: values.controlIds,
      vulnerabilityIds: values.vulnerabilityIds,
    };
    createRisk.mutate({ data: riskFormToRequest(values), links }, { onSuccess });
  };

  return (
    <>
      <DialogHeader>
        <DialogTitle>
          {target ? tRisks("editTitle", { key: target.key }) : tRisks("add")}
        </DialogTitle>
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
            <div className="flex flex-col gap-1">
              <SelectField
                name="ownerId"
                label={tRisks("fields.owner")}
                description={tRisks("fields.ownerHint")}
                control={form.control}
                required
                options={ownerOptions}
                placeholder={tRisks("fields.ownerPlaceholder")}
                isLoading={membersQuery.isPending}
                disabled={isPending}
              />
              {membersQuery.isError && (
                <PickerLoadError
                  isRetrying={membersQuery.isFetching}
                  onRetry={() => void membersQuery.refetch()}
                />
              )}
            </div>
          </div>

          <div className="flex flex-col gap-1">
            <SelectField
              isMulti
              name="assetIds"
              label={tRisks("fields.assets")}
              description={tRisks("fields.assetsHint")}
              control={form.control}
              required
              options={assetPicker.options}
              placeholder={tRisks("fields.assetsPlaceholder")}
              isLoading={assetPicker.isLoading}
              onSearchChange={assetPicker.onSearchChange}
              disabled={isPending}
            />
            {assetsQuery.isError && (
              <PickerLoadError
                isRetrying={assetsQuery.isFetching}
                onRetry={() => void assetsQuery.refetch()}
              />
            )}
          </div>

          <TextareaField
            name="description"
            label={tRisks("fields.description")}
            control={form.control}
            rows={4}
            maxLength={RISK_TEXT_MAX_LENGTH}
            disabled={isPending}
          />

          <div className="grid gap-4 sm:grid-cols-2">
            <SelectField
              name="likelihood"
              label={tRisks("fields.likelihood")}
              description={likelihoodText?.definition}
              control={form.control}
              required
              options={likelihoodOptions}
              disabled={isPending}
            />
            <SelectField
              name="impact"
              label={tRisks("fields.impact")}
              description={
                impactText
                  ? `${impactText.definition} ${tRisks("fields.impactRule")}`
                  : tRisks("fields.impactRule")
              }
              control={form.control}
              required
              options={impactOptions}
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

          {/* A risk in review keeps its last approval, so it may carry the
              pair or leave both empty; only an approved risk needs them. */}
          {approval !== RiskApproval.DRAFT && (
            <div className="grid gap-4 sm:grid-cols-2">
              <TextField
                name="approvedOn"
                type="date"
                label={tRisks("fields.approvedOn")}
                control={form.control}
                required={approval === RiskApproval.APPROVED}
                disabled={isPending}
              />
              <TextField
                name="approvedBy"
                label={tRisks("fields.approvedBy")}
                description={tRisks("fields.approvedByHint")}
                control={form.control}
                required={approval === RiskApproval.APPROVED}
                autoComplete="off"
                maxLength={RISK_APPROVED_BY_MAX_LENGTH}
                disabled={isPending}
              />
            </div>
          )}

          <div className="flex flex-col gap-1">
            <SelectField
              isMulti
              name="controlIds"
              label={tRisks("fields.controls")}
              description={tRisks("fields.controlsHint")}
              control={form.control}
              options={controlOptions}
              placeholder={tRisks("fields.controlsPlaceholder")}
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

          {target && target.requirements.length > 0 && (
            <div className="flex flex-col gap-1">
              <span className="kazan-grid-label">{tRisks("fields.derivedRequirements")}</span>
              <ul className="flex flex-col gap-1">
                {target.requirements.map((requirement) => (
                  <li key={requirement.id} className="flex gap-2 text-sm">
                    <span className="font-mono text-xs font-semibold">{requirement.code}</span>
                    <span lang="en" className="min-w-0">
                      {requirement.title}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}

          <div className="flex flex-col gap-1">
            <SelectField
              isMulti
              name="vulnerabilityIds"
              label={tRisks("fields.vulnerabilities")}
              description={tRisks("fields.vulnerabilitiesHint")}
              control={form.control}
              options={vulnerabilityOptions}
              placeholder={tRisks("fields.vulnerabilitiesPlaceholder")}
              isLoading={vulnerabilitiesQuery.isFetching}
              disabled={isPending}
              onSearchChange={setVulnerabilitySearch}
            />
            {vulnerabilitiesQuery.isError && (
              <PickerLoadError
                isRetrying={vulnerabilitiesQuery.isFetching}
                onRetry={() => void vulnerabilitiesQuery.refetch()}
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
 * Adds or edits a risk: a scenario on at least one asset, rated for
 * likelihood and impact before the organization's own controls, with its
 * treatment, approval and links to the organization's controls that treat it
 * and to vulnerabilities. The score and level preview live; approval date
 * and approvers show only for an approved risk, the justification only for
 * acceptance. The Annex A requirements of the risk follow from its saved
 * controls and are shown read-only.
 */
export function RiskDialog({ risk, open, onOpenChange }: RiskDialogProps) {
  const tRisks = useTranslations("compliance.risks");
  const detailQuery = useRiskDetail(risk?.id, { enabled: open });
  const createRisk = useCreateRisk();
  const updateRisk = useUpdateRisk();
  const isPending = createRisk.isPending || updateRisk.isPending;

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[720px]">
        {risk ? (
          <RegisterDetailLoader title={tRisks("editTitle", { key: risk.key })} query={detailQuery}>
            {(detail) => (
              // A new version, such as the one a stale save refetches, refills the form.
              <RiskForm
                key={`${detail.id}:${detail.version}`}
                risk={detail}
                createRisk={createRisk}
                updateRisk={updateRisk}
                onClose={() => onOpenChange(false)}
              />
            )}
          </RegisterDetailLoader>
        ) : (
          <RiskForm
            createRisk={createRisk}
            updateRisk={updateRisk}
            onClose={() => onOpenChange(false)}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

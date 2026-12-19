"use client";

import { useEffect, useMemo } from "react";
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
import {
  SelectField,
  TextField,
  TextareaField,
  type SelectOption,
} from "@oba/shared/features/form";
import { useAssetDetail, useCreateAsset, useUpdateAsset } from "../hooks/use-assets";
import { assetLabel } from "../lib/asset-inventory";
import { assetErrorKey } from "../lib/register-errors";
import { assetCriticality } from "../lib/risk-register";
import {
  assetFormDefaults,
  assetFormToRequest,
  assetFormToUpdateRequest,
  assetRetireDefaults,
} from "../lib/register-forms";
import {
  ASSET_CATEGORIES,
  ASSET_DESCRIPTION_MAX_LENGTH,
  ASSET_LOCATION_MAX_LENGTH,
  ASSET_NAME_MAX_LENGTH,
  ASSET_RETIREMENT_REASON_MAX_LENGTH,
  ASSET_STATUSES,
  AssetStatus,
  CIA_LEVELS,
  createAssetFormSchema,
  type AssetListResponse,
  type AssetFormInput,
  type AssetFormValues,
} from "../schemas";
import { AssetOwnerField } from "./asset-owner-field";
import { AssetSupplierField } from "./asset-supplier-field";
import { CriticalityChip } from "./register-chips";

interface AssetDialogProps {
  /** The asset to edit; absent when one is added. */
  asset?: AssetListResponse;
  /** Opens the edit dialog with the asset set to retired, so only the reason is left. */
  retire?: boolean;
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/** The form values the dialog opens with. */
function openingValues(asset: AssetListResponse | undefined, retire: boolean): AssetFormInput {
  return asset && retire ? assetRetireDefaults(asset) : assetFormDefaults(asset);
}

/** The criticality the three levels being chosen derive, as the list will show it. */
function CriticalityPreview() {
  const t = useTranslations("compliance.assets");
  const [confidentiality, integrity, availability] = useWatch<
    AssetFormInput,
    ["confidentiality", "integrity", "availability"]
  >({ name: ["confidentiality", "integrity", "availability"] });
  return (
    <div className="flex min-h-8 items-center gap-3" aria-live="polite">
      <span className="text-muted-foreground text-xs font-medium">{t("fields.criticality")}</span>
      <CriticalityChip criticality={assetCriticality(confidentiality, integrity, availability)} />
      <span className="text-muted-foreground text-xs">{t("fields.criticalityHint")}</span>
    </div>
  );
}

/**
 * Adds or edits an asset. The key is handed out by the server on create;
 * criticality is derived from confidentiality, integrity and availability and
 * previewed as they are chosen. A retired asset needs a reason.
 */
export function AssetDialog({ asset, retire = false, open, onOpenChange }: AssetDialogProps) {
  const t = useTranslations("compliance");
  const tAssets = useTranslations("compliance.assets");
  const tCommon = useTranslations("common");
  const schema = useMemo(() => createAssetFormSchema(t), [t]);
  const createAsset = useCreateAsset();
  const updateAsset = useUpdateAsset();
  const isPending = createAsset.isPending || updateAsset.isPending;
  // The row already carries the version, so the form opens from it at once;
  // the asset read by id replaces it when it arrives, and again when a stale
  // save refetches it, so a retry is based on the version someone else stored.
  const detailQuery = useAssetDetail(asset?.id, { enabled: open });
  const base = detailQuery.data?.data ?? asset;

  const categoryOptions = useMemo(
    (): SelectOption[] =>
      ASSET_CATEGORIES.map((value) => ({ value, label: tAssets(`categories.${value}`) })),
    [tAssets]
  );
  const ciaOptions = useMemo(
    (): SelectOption[] => CIA_LEVELS.map((value) => ({ value, label: tAssets(`cia.${value}`) })),
    [tAssets]
  );
  const statusOptions = useMemo(
    (): SelectOption[] =>
      ASSET_STATUSES.map((value) => ({ value, label: tAssets(`statuses.${value}`) })),
    [tAssets]
  );

  const form = useForm<AssetFormInput, unknown, AssetFormValues>({
    resolver: zodResolver(schema),
    defaultValues: openingValues(base, retire),
    mode: "onChange",
  });
  const status = useWatch({ control: form.control, name: "status" });

  // The dialog stays mounted between uses, so each opening starts from the
  // asset it was opened for, in its latest copy.
  useEffect(() => {
    if (open) form.reset(openingValues(base, retire));
  }, [open, base, retire, form]);

  // A failed save is surfaced by the mutation's toast; the dialog then stays
  // open with the entered values. An owner who is no longer an active member,
  // or a supplier that Otak no longer holds as one, is also marked on its
  // field, where the reader picks another.
  const onError = (error: Error) => {
    const errorKey = assetErrorKey(error);
    if (errorKey === "ownerNotMember") {
      form.setError("ownerId", { message: tAssets("errors.ownerNotMember") });
    }
    if (errorKey === "supplierNotSupplier") {
      form.setError("supplierId", { message: tAssets("errors.supplierNotSupplier") });
    }
  };
  const onSubmit = (values: AssetFormValues) => {
    const onSuccess = () => onOpenChange(false);
    if (base) {
      const data = assetFormToUpdateRequest(values, base.version);
      updateAsset.mutate({ assetId: base.id, data }, { onSuccess, onError });
      return;
    }
    createAsset.mutate(assetFormToRequest(values), { onSuccess, onError });
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[640px]">
        <DialogHeader>
          <DialogTitle>
            {base ? tAssets("editTitle", { key: assetLabel(base) }) : tAssets("add")}
          </DialogTitle>
          <DialogDescription>{tAssets("dialogDescription")}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            <TextField
              name="name"
              label={tAssets("fields.name")}
              control={form.control}
              required
              autoComplete="off"
              maxLength={ASSET_NAME_MAX_LENGTH}
              disabled={isPending}
            />

            <div className="grid gap-4 sm:grid-cols-2">
              <SelectField
                name="category"
                label={tAssets("fields.category")}
                control={form.control}
                required
                options={categoryOptions}
                disabled={isPending}
              />
              <AssetOwnerField
                savedOwner={base?.owner}
                description={tAssets("fields.ownerHint")}
                required
                disabled={isPending}
              />
            </div>

            <AssetSupplierField savedSupplier={base?.supplier} disabled={isPending} />

            <TextField
              name="location"
              label={tAssets("fields.location")}
              control={form.control}
              autoComplete="off"
              maxLength={ASSET_LOCATION_MAX_LENGTH}
              disabled={isPending}
            />

            <div className="grid gap-4 sm:grid-cols-3">
              <SelectField
                name="confidentiality"
                label={tAssets("fields.confidentiality")}
                control={form.control}
                required
                options={ciaOptions}
                disabled={isPending}
              />
              <SelectField
                name="integrity"
                label={tAssets("fields.integrity")}
                control={form.control}
                required
                options={ciaOptions}
                disabled={isPending}
              />
              <SelectField
                name="availability"
                label={tAssets("fields.availability")}
                control={form.control}
                required
                options={ciaOptions}
                disabled={isPending}
              />
            </div>

            <CriticalityPreview />

            <TextareaField
              name="description"
              label={tAssets("fields.description")}
              control={form.control}
              rows={4}
              maxLength={ASSET_DESCRIPTION_MAX_LENGTH}
              disabled={isPending}
            />

            <SelectField
              name="status"
              label={tAssets("fields.status")}
              control={form.control}
              required
              options={statusOptions}
              disabled={isPending}
            />

            {status === AssetStatus.RETIRED && (
              <TextareaField
                name="retirementReason"
                label={tAssets("fields.retirementReason")}
                control={form.control}
                required
                rows={2}
                maxLength={ASSET_RETIREMENT_REASON_MAX_LENGTH}
                disabled={isPending}
              />
            )}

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

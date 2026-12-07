"use client";

import { useEffect, useMemo } from "react";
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
import { useAssetInventory } from "../hooks/use-assets";
import { useReviewAssets } from "../hooks/use-discovery";
import {
  assetReviewFormDefaults,
  assetReviewFormToRequest,
  reviewLevelsRequired,
} from "../lib/asset-review";
import {
  ASSET_OWNER_ROLE_MAX_LENGTH,
  ASSET_REVIEW_NOTE_MAX_LENGTH,
  AssetDiscoveryStatus,
  AssetStatus,
  CIA_LEVELS,
  createAssetReviewFormSchema,
  type AssetListResponse,
  type AssetReviewFormInput,
  type AssetReviewFormValues,
} from "../schemas";
import { PickerLoadError } from "./picker-load-error";

interface AssetReviewDialogProps {
  /** The selected finds, in the copy of the list they were selected from. */
  assets: readonly AssetListResponse[];
  /** What the review moves them to. */
  status: AssetDiscoveryStatus;
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** Called once the review is stored, so the caller can clear the selection. */
  onReviewed: () => void;
}

/**
 * Reviews one or more discovered assets at once. In scope asks for the owner
 * role and levels (required when a selected asset lacks them), linked for
 * the keyed, active asset they become part of, ignored for the reason; back
 * to new only confirms. Each asset goes with the version of its row, so a
 * find changed in between refuses the whole review instead of being
 * overwritten.
 */
export function AssetReviewDialog({
  assets,
  status,
  open,
  onOpenChange,
  onReviewed,
}: AssetReviewDialogProps) {
  const t = useTranslations("compliance");
  const tAssets = useTranslations("compliance.assets");
  const tReview = useTranslations("compliance.assets.review");
  const tCommon = useTranslations("common");
  const levelsRequired = reviewLevelsRequired(assets);
  const schema = useMemo(
    () => createAssetReviewFormSchema(t, { levelsRequired }),
    [t, levelsRequired]
  );
  const review = useReviewAssets();
  const isPending = review.isPending;
  const isLinking = status === AssetDiscoveryStatus.LINKED;
  const inventory = useAssetInventory({ enabled: open && isLinking });

  const ciaOptions = useMemo(
    (): SelectOption[] => CIA_LEVELS.map((value) => ({ value, label: tAssets(`cia.${value}`) })),
    [tAssets]
  );
  // A find can become part of a keyed, active asset of the inventory only;
  // never of itself or of another asset of the same review.
  const parentOptions = useMemo((): SelectOption[] => {
    const selectedIds = new Set(assets.map((asset) => asset.id));
    const options: SelectOption[] = [];
    for (const asset of inventory.data?.data ?? []) {
      if (!asset.key || asset.status !== AssetStatus.ACTIVE || selectedIds.has(asset.id)) continue;
      options.push({ value: asset.id, label: `${asset.key} ${asset.name}` });
    }
    return options;
  }, [assets, inventory.data?.data]);

  const form = useForm<AssetReviewFormInput, unknown, AssetReviewFormValues>({
    resolver: zodResolver(schema),
    defaultValues: assetReviewFormDefaults(status),
    mode: "onChange",
  });

  // The dialog stays mounted between uses, so each opening starts empty for
  // the status it was opened for.
  useEffect(() => {
    if (open) form.reset(assetReviewFormDefaults(status));
  }, [open, status, form]);

  // The required fields depend on the selection, which a stale refetch can
  // change while the dialog is open.
  useEffect(() => {
    if (open) void form.trigger();
  }, [open, levelsRequired, form]);

  const onSubmit = (values: AssetReviewFormValues) => {
    review.mutate(assetReviewFormToRequest(values, assets), {
      onSuccess: () => {
        onReviewed();
        onOpenChange(false);
      },
    });
  };

  const handleOpenChange = (isOpen: boolean) => {
    // Closing under a running request would hide its outcome.
    if (isPending) return;
    onOpenChange(isOpen);
  };

  return (
    <Dialog open={open} onOpenChange={handleOpenChange}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-[560px]">
        <DialogHeader>
          <DialogTitle>{tReview(`titles.${status}`, { count: assets.length })}</DialogTitle>
          <DialogDescription>{tReview(`descriptions.${status}`)}</DialogDescription>
        </DialogHeader>

        <FormProvider {...form}>
          <form onSubmit={form.handleSubmit(onSubmit)} className="space-y-4 py-2">
            {status === AssetDiscoveryStatus.IN_SCOPE && (
              <>
                <TextField
                  name="ownerRole"
                  label={tAssets("fields.ownerRole")}
                  description={
                    levelsRequired ? tAssets("fields.ownerRoleHint") : tReview("keepHint")
                  }
                  control={form.control}
                  required={levelsRequired}
                  autoComplete="off"
                  maxLength={ASSET_OWNER_ROLE_MAX_LENGTH}
                  disabled={isPending}
                />
                <div className="grid gap-4 sm:grid-cols-3">
                  <SelectField
                    name="confidentiality"
                    label={tAssets("fields.confidentiality")}
                    control={form.control}
                    required={levelsRequired}
                    options={ciaOptions}
                    disabled={isPending}
                  />
                  <SelectField
                    name="integrity"
                    label={tAssets("fields.integrity")}
                    control={form.control}
                    required={levelsRequired}
                    options={ciaOptions}
                    disabled={isPending}
                  />
                  <SelectField
                    name="availability"
                    label={tAssets("fields.availability")}
                    control={form.control}
                    required={levelsRequired}
                    options={ciaOptions}
                    disabled={isPending}
                  />
                </div>
              </>
            )}

            {isLinking &&
              (inventory.isError ? (
                <PickerLoadError
                  isRetrying={inventory.isFetching}
                  onRetry={() => void inventory.refetch()}
                />
              ) : (
                <SelectField
                  name="partOfAssetId"
                  label={tReview("fields.partOf")}
                  control={form.control}
                  required
                  options={parentOptions}
                  isLoading={inventory.isPending}
                  disabled={isPending}
                />
              ))}

            {status === AssetDiscoveryStatus.IGNORED && (
              <TextareaField
                name="reviewNote"
                label={tReview("fields.reason")}
                description={tReview("fields.reasonHint")}
                control={form.control}
                required
                rows={3}
                maxLength={ASSET_REVIEW_NOTE_MAX_LENGTH}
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
              <Button
                type="submit"
                disabled={isPending || assets.length === 0 || !form.formState.isValid}
              >
                {isPending ? tCommon("saving") : tReview(`submit.${status}`)}
              </Button>
            </DialogFooter>
          </form>
        </FormProvider>
      </DialogContent>
    </Dialog>
  );
}

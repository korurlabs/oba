"use client";

import { useMemo } from "react";
import { useFormContext, useWatch } from "react-hook-form";
import { useTranslations } from "next-intl";
import { SelectField, type SelectOption } from "@oba/shared/features/form";
import { useAssetSupplierCandidates } from "../hooks/use-assets";
import { otakRelationsUrl } from "../lib/otak-links";
import { AssetCategory, type AssetSupplier } from "../schemas";
import { PickerLoadError } from "./picker-load-error";

interface AssetSupplierFieldProps {
  /** The supplier the asset names now; it stays listed when Otak no longer calls it a supplier. */
  savedSupplier?: AssetSupplier | null;
  disabled: boolean;
}

/**
 * The supplier picker of the asset forms, bound to their `supplierId` field,
 * where "" means no supplier. It offers the organization's supplier
 * relations in Otak, which owns the supplier records, and keeps the saved
 * supplier listed so an edit never opens with an empty choice for it. A
 * third-party service without a supplier gets a hint, because that link is
 * what names who provides the service.
 */
export function AssetSupplierField({ savedSupplier, disabled }: AssetSupplierFieldProps) {
  const tAssets = useTranslations("compliance.assets");
  const { control } = useFormContext<{ supplierId: string; category: AssetCategory }>();
  const [category, supplierId] = useWatch({ control, name: ["category", "supplierId"] });
  const candidatesQuery = useAssetSupplierCandidates();
  const candidates = candidatesQuery.data?.data;
  const options = useMemo((): SelectOption[] => {
    const supplierOptions: SelectOption[] = (candidates ?? []).map((supplier) => ({
      value: supplier.id,
      label: supplier.name,
    }));
    if (savedSupplier && !supplierOptions.some((option) => option.value === savedSupplier.id)) {
      supplierOptions.unshift({ value: savedSupplier.id, label: savedSupplier.name });
    }
    return [{ value: "", label: tAssets("fields.noSupplier") }, ...supplierOptions];
  }, [candidates, savedSupplier, tAssets]);

  const showHint = category === AssetCategory.THIRD_PARTY_SERVICE && supplierId === "";
  const noSuppliers = candidates?.length === 0 && !savedSupplier;

  return (
    <div className="flex flex-col gap-1">
      <SelectField
        name="supplierId"
        label={tAssets("fields.supplier")}
        description={showHint ? tAssets("fields.supplierHint") : undefined}
        control={control}
        options={options}
        isLoading={candidatesQuery.isPending}
        disabled={disabled}
      />
      {noSuppliers && (
        <p className="text-muted-foreground text-xs">
          {tAssets("fields.noSuppliers")}{" "}
          <a
            href={otakRelationsUrl()}
            target="_blank"
            rel="noopener noreferrer"
            className="text-primary underline-offset-2 hover:underline"
          >
            {tAssets("fields.openOtak")}
          </a>
        </p>
      )}
      {candidatesQuery.isError && (
        <PickerLoadError
          isRetrying={candidatesQuery.isFetching}
          onRetry={() => void candidatesQuery.refetch()}
        />
      )}
    </div>
  );
}

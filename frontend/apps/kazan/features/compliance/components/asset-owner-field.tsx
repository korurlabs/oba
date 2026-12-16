"use client";

import { useMemo } from "react";
import { useFormContext } from "react-hook-form";
import { useTranslations } from "next-intl";
import { SelectField, type SelectOption } from "@oba/shared/features/form";
import { useOrganizationMembers } from "@/features/users/hooks/use-organization-members";
import { reviewerName, reviewerOptions } from "../lib/risk-review";
import type { AssetOwner } from "../schemas";
import { PickerLoadError } from "./picker-load-error";

interface AssetOwnerFieldProps {
  /** The owner the asset has now; it stays listed after leaving, so an edit shows who owned it. */
  savedOwner?: AssetOwner | null;
  description: string;
  required: boolean;
  disabled: boolean;
}

/**
 * The owner picker of the asset forms, bound to their `ownerId` field. It
 * offers the people who are active members of the organization, the only
 * owners the server accepts, and keeps the saved owner listed so a form
 * never opens with an empty choice for an owner who has since left.
 */
export function AssetOwnerField({
  savedOwner,
  description,
  required,
  disabled,
}: AssetOwnerFieldProps) {
  const tAssets = useTranslations("compliance.assets");
  const { control } = useFormContext<{ ownerId: string }>();
  const membersQuery = useOrganizationMembers();
  const members = membersQuery.data?.data;
  const options = useMemo((): SelectOption[] => {
    const memberOptions = reviewerOptions(members ?? []);
    if (!savedOwner || memberOptions.some((option) => option.value === savedOwner.id)) {
      return memberOptions;
    }
    return [{ value: savedOwner.id, label: reviewerName(savedOwner) }, ...memberOptions];
  }, [members, savedOwner]);

  return (
    <div className="flex flex-col gap-1">
      <SelectField
        name="ownerId"
        label={tAssets("fields.owner")}
        description={description}
        control={control}
        required={required}
        options={options}
        placeholder={tAssets("fields.ownerPlaceholder")}
        isLoading={membersQuery.isPending}
        disabled={disabled}
      />
      {membersQuery.isError && (
        <PickerLoadError
          isRetrying={membersQuery.isFetching}
          onRetry={() => void membersQuery.refetch()}
        />
      )}
    </div>
  );
}

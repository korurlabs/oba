"use client";

import { useMemo } from "react";
import { useFormContext } from "react-hook-form";
import { SelectField, type SelectOption } from "@oba/shared/features/form";
import { useOrganizationMembers } from "@/features/users/hooks/use-organization-members";
import { reviewerName, reviewerOptions } from "../lib/risk-review";
import type { AssetOwner, PolicyOwner } from "../schemas";
import { PickerLoadError } from "./picker-load-error";

interface OwnerFieldProps {
  /** The owner the record has now; it stays listed after leaving, so an edit shows who owned it. */
  savedOwner?: AssetOwner | PolicyOwner | null;
  label: string;
  placeholder: string;
  description: string;
  required: boolean;
  disabled: boolean;
}

/**
 * The owner picker of the register forms, bound to their `ownerId` field. It
 * offers the people who are active members of the organization, the only
 * owners the server accepts, and keeps the saved owner listed so a form
 * never opens with an empty choice for an owner who has since left.
 */
export function OwnerField({
  savedOwner,
  label,
  placeholder,
  description,
  required,
  disabled,
}: OwnerFieldProps) {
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
        label={label}
        description={description}
        control={control}
        required={required}
        options={options}
        placeholder={placeholder}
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

"use client";

import { useTranslations } from "next-intl";
import type { AssetOwner } from "../schemas";
import { OwnerField } from "./owner-field";

interface AssetOwnerFieldProps {
  /** The owner the asset has now; it stays listed after leaving, so an edit shows who owned it. */
  savedOwner?: AssetOwner | null;
  description: string;
  required: boolean;
  disabled: boolean;
}

/** The owner picker of the asset forms, in the asset register's words. */
export function AssetOwnerField(props: AssetOwnerFieldProps) {
  const tAssets = useTranslations("compliance.assets");
  return (
    <OwnerField
      {...props}
      label={tAssets("fields.owner")}
      placeholder={tAssets("fields.ownerPlaceholder")}
    />
  );
}

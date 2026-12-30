"use client";

import { useTranslations } from "next-intl";

import {
  ConfirmDialog as SkyConfirmDialog,
  type ConfirmDialogProps as SkyConfirmDialogProps,
} from "@oba/ui/sky/confirm-dialog";

import { describeError } from "@/lib/api/error-text";

export type ConfirmDialogProps = Omit<SkyConfirmDialogProps, "describeError">;

/** Asks before an action that cannot be undone, and shows why Skills refused it, in Skills' words. */
export function ConfirmDialog(props: ConfirmDialogProps) {
  const tApi = useTranslations("apiErrors");
  return (
    <SkyConfirmDialog {...props} describeError={(error: unknown) => describeError(tApi, error)} />
  );
}

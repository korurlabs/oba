"use client";

import { AlertCircle } from "lucide-react";
import { useTranslations } from "next-intl";
import { Button } from "@/components/ui/button";

interface PickerLoadErrorProps {
  isRetrying: boolean;
  onRetry: () => void;
}

/**
 * Shown under a picker or filter whose options failed to load, so a failed
 * load never reads as "nothing to pick", with a retry.
 */
export function PickerLoadError({ isRetrying, onRetry }: PickerLoadErrorProps) {
  const t = useTranslations("compliance.register");
  const tErrors = useTranslations("errors");
  return (
    <p role="alert" className="text-destructive flex items-center gap-2 text-xs">
      <AlertCircle aria-hidden className="size-3.5 shrink-0" />
      <span>{t("pickerError")}</span>
      <Button
        type="button"
        variant="link"
        size="sm"
        className="h-auto p-0 text-xs"
        disabled={isRetrying}
        onClick={onRetry}
      >
        {tErrors("tryAgain")}
      </Button>
    </p>
  );
}

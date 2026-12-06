"use client";

import { useTranslations } from "next-intl";
import { isNotImplemented } from "../lib/register-errors";
import { ComplianceLoadError } from "./compliance-load-error";

interface RegisterLoadErrorProps {
  error: unknown;
  isRetrying: boolean;
  onRetry: () => void;
  className?: string;
}

/**
 * Takes the place of a register list whose fetch failed, with a retry. A
 * server that does not offer the register yet (501) gets its own message, so
 * the reader knows it is not their data that is broken.
 */
export function RegisterLoadError({
  error,
  isRetrying,
  onRetry,
  className,
}: RegisterLoadErrorProps) {
  const t = useTranslations("compliance.register");
  return (
    <ComplianceLoadError
      message={isNotImplemented(error) ? t("notAvailable") : t("loadError")}
      isRetrying={isRetrying}
      onRetry={onRetry}
      className={className}
    />
  );
}

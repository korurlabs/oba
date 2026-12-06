"use client";

import { useTranslations } from "next-intl";
import { ComplianceLoadError } from "./compliance-load-error";

interface RegisterLoadErrorProps {
  isRetrying: boolean;
  onRetry: () => void;
  className?: string;
}

/** Takes the place of a register list whose fetch failed, with a retry. */
export function RegisterLoadError({ isRetrying, onRetry, className }: RegisterLoadErrorProps) {
  const t = useTranslations("compliance.register");
  return (
    <ComplianceLoadError
      message={t("loadError")}
      isRetrying={isRetrying}
      onRetry={onRetry}
      className={className}
    />
  );
}

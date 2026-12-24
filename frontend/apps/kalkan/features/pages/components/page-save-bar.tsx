"use client";

import { useTranslations } from "next-intl";
import { Button } from "@oba/ui/sky/button";

/** Shows while a page has unsaved text, at the foot of the window, to save or drop it. */
export function PageSaveBar({
  error,
  canSave,
  isSaving,
  isReloading,
  onSave,
  onDiscard,
}: {
  error: string | null;
  canSave: boolean;
  isSaving: boolean;
  isReloading: boolean;
  onSave: () => void;
  onDiscard: () => void;
}) {
  const t = useTranslations("pageForm");

  return (
    <div className="bg-card/95 sticky bottom-4 z-10 flex flex-wrap items-center justify-end gap-2 rounded-xl border px-4 py-3 shadow-md backdrop-blur">
      <p className="text-warning-text mr-auto text-sm font-medium" role="status">
        {error ?? t("unsavedChanges")}
      </p>
      <Button
        type="button"
        variant="outline"
        disabled={isSaving || isReloading}
        onClick={onDiscard}
      >
        {t("discard")}
      </Button>
      <Button type="button" disabled={!canSave || isSaving} onClick={onSave}>
        {isSaving ? t("saving") : t("save")}
      </Button>
    </div>
  );
}

import { toast } from "sonner";
import { controlErrorKey, isControlStale } from "./control-errors";

/** One stale-save toast at a time, however often the user retries the save. */
export const CONTROL_STALE_TOAST_ID = "compliance-control-stale";

export type ControlErrorFallbackKey = "toast.saveError" | "toast.deleteError";

interface ControlErrorToastOptions {
  /** The `compliance` translator. */
  t: (key: string) => string;
  fallbackKey: ControlErrorFallbackKey;
  /** Loads the latest copy of the control; offered on a stale save. */
  reload: () => void;
}

/**
 * Toasts a refused control write. A known refusal is named in the app's
 * words, anything else falls back to the server's message. A stale save
 * also offers a Reload action, because the user can only save again once
 * the screen holds the version someone else stored.
 */
export function showControlErrorToast(
  error: Error,
  { t, fallbackKey, reload }: ControlErrorToastOptions
): void {
  if (isControlStale(error)) {
    toast.error(t("errors.stale"), {
      id: CONTROL_STALE_TOAST_ID,
      action: { label: t("toast.reload"), onClick: reload },
    });
    return;
  }
  const key = controlErrorKey(error);
  toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
}

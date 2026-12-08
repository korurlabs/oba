import { toast } from "sonner";
import { controlErrorKey, isControlStale } from "./control-errors";

/** One stale-save toast at a time, however often the user retries the save. */
export const CONTROL_STALE_TOAST_ID = "compliance-control-stale";

interface StaleToastOptions {
  /** One toast per item kind, however often the user retries the save. */
  id: string;
  message: string;
  reloadLabel: string;
  reload: () => void;
}

/**
 * The toast of a save refused because someone changed the item after the
 * copy it was based on was read. It offers Reload, because the user can only
 * save again once the screen holds the version someone else stored.
 */
export function showStaleToast({ id, message, reloadLabel, reload }: StaleToastOptions): void {
  toast.error(message, { id, action: { label: reloadLabel, onClick: reload } });
}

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
    showStaleToast({
      id: CONTROL_STALE_TOAST_ID,
      message: t("errors.stale"),
      reloadLabel: t("toast.reload"),
      reload,
    });
    return;
  }
  const key = controlErrorKey(error);
  toast.error(key ? t(`errors.${key}`) : error.message || t(fallbackKey));
}

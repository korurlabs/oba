import { useCallback } from "react";
import { Alert } from "react-native";

import { apiErrorToastMessage, isRuleRefusal } from "@/components/auth/apiErrorToastModel";
import { toast } from "@/components/ui/toast";
import { useTranslation } from "@/i18n";
import { isApiError, toApiError, type ApiError } from "@/lib/api";
import { TICKET_VERSION_OUTDATED_CODE } from "@/lib/schemas/tickets";

/**
 * Shows a failed ticket write as an error toast with Retry. The writes of the
 * ticket screen are sent with `_silentErrors`, so this toast replaces the
 * app-wide one rather than doubling it; the text is the same the app-wide
 * layer would pick (the server's message for a business rule, else the kind
 * of failure). A validation error is the caller's to show under its field.
 * A rule refusal gets no Retry, because the same write is refused again.
 * A full update refused because someone changed the ticket meanwhile
 * (`TICKET_VERSION_OUTDATED_CODE`) is an alert without Retry instead: the
 * write's settle reads the ticket again, and the user decides whether their
 * change still applies to what it now shows.
 */
export function useWriteFailure() {
  const { t } = useTranslation();
  return useCallback(
    (error: unknown, method: "post" | "put" | "delete", retry?: () => void): ApiError => {
      const apiError: ApiError = toApiError(error);
      if (isApiError(apiError, TICKET_VERSION_OUTDATED_CODE)) {
        Alert.alert(t("ticketVersionOutdatedTitle"), t("ticketVersionOutdatedMessage"), [
          { text: t("ticketVersionOutdatedConfirm") },
        ]);
        return apiError;
      }
      const message: string =
        apiErrorToastMessage({ error: apiError, method, url: undefined }, t) ??
        t("apiErrorGeneric");
      toast.error(
        message,
        retry && !isRuleRefusal(apiError)
          ? { action: { label: t("ticketRetry"), onPress: retry } }
          : undefined
      );
      return apiError;
    },
    [t]
  );
}

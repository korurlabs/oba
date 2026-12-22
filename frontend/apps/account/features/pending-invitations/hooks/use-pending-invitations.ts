"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useSession } from "next-auth/react";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import { USERS_KEYS } from "@oba/shared/features/users/hooks/use-get-me";
import { invalidateAllOrganizationQueries } from "@oba/shared/hooks/use-invalidate-org-queries";
import { decideInvitation } from "../api";
import {
  InvitationDecision,
  type InvitationDecisionRequest,
} from "../schemas";
import { forgetSessionReadInFlight } from "@oba/shared/libs/auth/client-session";

const REMIND_LATER_DURATION_MS = 60 * 60 * 1000; // 1 hour

/**
 * The refusals of an acceptance under the organization's e-mail policy, which
 * is checked again when the person joins. Each code names a message under
 * `pendingInvitations.emailPolicyRefusals`; the invitation stays pending.
 */
const EMAIL_POLICY_REFUSAL_CODES: readonly string[] = ["ORG_VAL_004", "ORG_VAL_005", "ORG_VAL_006"];

function decisionErrorMessage(error: Error, t: (key: string) => string): string {
  if (isApiError(error) && error.code && EMAIL_POLICY_REFUSAL_CODES.includes(error.code)) {
    return t(`emailPolicyRefusals.${error.code}`);
  }
  return error.message || t("decisionError");
}

export function useDecideInvitation() {
  const t = useTranslations("pendingInvitations");
  const queryClient = useQueryClient();
  const { update } = useSession();

  return useMutation({
    mutationFn: ({ invitationId, decision }: InvitationDecisionRequest) =>
      decideInvitation(invitationId, decision),
    onSuccess: async (_, { invitationId, decision }) => {
      toast.success(t("decisionSuccess"));

      // The session goes first: accepting can give the user a default
      // organization, and the refetches below must already carry it in the
      // X-Organization-ID header.
      try {
        const session = await update({ removedInvitationId: invitationId });
        // A session read still under way is from before the change: later reads must not share it.
        forgetSessionReadInFlight();
        if (!session) {
          console.error(
            "[useDecideInvitation] session update was not applied; the session still lists the invitation until its next refresh",
          );
        }
      } catch (error) {
        // rule-10-no-op -- reason: the server already stored the decision and
        // the success toast is shown. A failed session refresh must not turn
        // that into an error toast, nor skip the invalidation below.
        console.error("[useDecideInvitation] session update failed:", error);
      }

      // Awaited, so the mutation stays pending until the decided row is gone
      // and its buttons cannot be clicked a second time.
      if (decision === InvitationDecision.ACCEPT) {
        await invalidateAllOrganizationQueries(queryClient);
      } else {
        await queryClient.invalidateQueries({ queryKey: USERS_KEYS.me });
      }
    },
    onError: (error: Error) => {
      toast.error(decisionErrorMessage(error, t));
    },
  });
}

export function useRemindLater() {
  const t = useTranslations("pendingInvitations");
  const { update } = useSession();

  return useMutation({
    mutationFn: async (invitationId: string) => {
      const remindAt = Date.now() + REMIND_LATER_DURATION_MS;
      // `update()` never throws: it resolves with null when the request
      // failed and with undefined when another update was already in flight.
      // In both cases the token did not receive the reminder.
      const session = await update({
        remindLaterInvitationId: invitationId,
        remindAt,
      });
      // A session read still under way is from before the change: later reads must not share it.
      forgetSessionReadInFlight();
      if (!session) {
        throw new Error(t("remindLaterError"));
      }
      return session;
    },
    onSuccess: () => {
      toast.success(t("remindLaterSuccess"));
    },
    onError: (error: Error) => {
      toast.error(error.message || t("remindLaterError"));
    },
  });
}

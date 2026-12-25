import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import { startTicketAgent, updateTicket } from "../api";
import { toTicketUpdateRequest } from "../lib/ticket-update-payload";
import type { TicketDetailResponse } from "../schemas";
import { settleTicketMutation, TICKET_MUTATION_KEY } from "./ticket-cache-updates";
import { TICKET_KEYS, TICKET_VERSION_OUTDATED_CODE, ticketErrorMessage } from "./use-tickets";

/** The refusals of an agent start that have their own words, by error code. */
const START_REFUSAL_KEYS: ReadonlyMap<string, string> = new Map([
  ["KAY_AGW_011", "agentNotStartable"],
  ["KAY_AGW_016", "alreadyRunning"],
  ["KAY_AGW_031", "notToDo"],
  ["KAY_AGW_032", "planApproved"],
]);

/**
 * Puts an agent to work on a drill. Assigning an agent to a To Do ticket is
 * what starts it, so an agent that is not on the ticket yet is assigned, next
 * to the people already there. Assigning one that is on it already would
 * change nothing, so that agent gets a start of its own.
 *
 * The agent first writes a plan, and nothing runs before that is approved, by
 * an admin or by the reviewer agent. A newly assigned agent with a routine that
 * cannot start leaves the ticket assigned; the server then notifies the person
 * who assigned it with the reason. It says nothing for an agent without one,
 * which an assignment never starts, so the caller must not offer such an agent.
 *
 * `onStarted` runs after every successful start. It is an option of the hook
 * and not of one `mutate` call, whose callbacks are skipped once the caller
 * unmounted: the ticket form must learn of the agent in any case.
 * `onVersionConflict` loads the ticket again when someone else saved it since
 * it was read, so the next start does not send the same outdated version.
 */
export function useStartDrill(
  boardId: string,
  ticket: TicketDetailResponse,
  {
    onStarted,
    onVersionConflict,
  }: {
    onStarted: (agentUserId: string) => void;
    onVersionConflict: (boardId: string, ticketId: string) => Promise<void>;
  }
) {
  const queryClient = useQueryClient();
  const t = useTranslations("ticket.drill.start");
  const tKazan = useTranslations("kazan");

  return useMutation({
    mutationKey: [...TICKET_MUTATION_KEY, "startDrill"],
    mutationFn: async (agentUserId: string): Promise<void> => {
      const assigneeIds = (ticket.assignees ?? []).map((assignee) => assignee.userId);
      if (assigneeIds.includes(agentUserId)) {
        await startTicketAgent(boardId, ticket.id, agentUserId);
        return;
      }
      const response = await updateTicket(
        boardId,
        ticket.id,
        toTicketUpdateRequest(ticket, { assigneeIds: [...assigneeIds, agentUserId] })
      );
      // The answer carries the raised version, which the next save must send.
      if (response.data) queryClient.setQueryData(TICKET_KEYS.detail(boardId, ticket.id), response);
    },
    onSuccess: (_result, agentUserId) => {
      onStarted(agentUserId);
      toast.success(t("requested"));
    },
    onError: (error: Error) => {
      const refusal = isApiError(error) ? START_REFUSAL_KEYS.get(error.code ?? "") : undefined;
      toast.error(refusal ? t(`refusals.${refusal}`) : ticketErrorMessage(error, tKazan));
      // The reload reports its own failure.
      if (isApiError(error, TICKET_VERSION_OUTDATED_CODE))
        void onVersionConflict(boardId, ticket.id);
    },
    // Not returned: that would keep the start pending for the whole refetch. A
    // refetch error lands on its query, so a rejection is a programming error.
    onSettled: () => {
      settleTicketMutation(queryClient)?.catch((error: unknown) => {
        console.error("[use-start-drill] resync after the start failed", error);
      });
    },
  });
}

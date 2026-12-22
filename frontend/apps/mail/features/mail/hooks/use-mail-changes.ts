"use client";

import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import type { ApiResponse } from "@oba/shared/schema";
import {
  answerInvitation,
  createTicket,
  deleteMail,
  markMailRead,
  moveMail,
  replyToMail,
  saveAttachment,
  undoMailChange,
} from "../api";
import type { MailChange, MailFolder } from "../schemas";
import { MAIL_KEYS } from "./query-keys";

/** Reloads every list, the open mail and the counts, because a change of one mail can show in all. */
function useReloadMail() {
  const queryClient = useQueryClient();
  const organizationId = useOrganizationId();
  return () => queryClient.invalidateQueries({ queryKey: MAIL_KEYS.all(organizationId ?? "") });
}

function useChangeError() {
  const t = useTranslations("mail.changes");
  return (error: Error) => {
    console.error("[mail] change failed:", error);
    toast.error(t("error"));
  };
}

/**
 * A change that says what it did, with an Undo in the message: mail is moved
 * and answered with one press, so a wrong press must be easy to take back.
 */
export function useUndoableChange<Request>(
  change: (request: Request) => Promise<ApiResponse<MailChange>>,
  done: (request: Request) => string
) {
  const t = useTranslations("mail.changes");
  const reload = useReloadMail();
  const onError = useChangeError();
  const undo = useMutation({ mutationFn: undoMailChange, onSuccess: reload, onError });
  return useMutation({
    mutationFn: change,
    onSuccess: (response, request) => {
      const undoToken = response.data?.undoToken;
      toast.success(
        done(request),
        undoToken
          ? { action: { label: t("undo"), onClick: () => undo.mutate(undoToken) } }
          : undefined
      );
      return reload();
    },
    onError,
  });
}

/** The folders a mail is moved to by hand. */
type MoveTarget = Extract<MailFolder, "inbox" | "later" | "archive">;

export function useMoveMail() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(
    (request: { mailId: string; folder: MoveTarget }) => moveMail(request),
    ({ folder }) => t(`moved.${folder}`)
  );
}

export function useDeleteMail() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(deleteMail, () => t("deleted"));
}

export function useCreateTicket() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(createTicket, () => t("ticketCreated"));
}

export function useSaveAttachment() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(saveAttachment, () => t("attachmentSaved"));
}

export function useReplyToMail() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(replyToMail, () => t("replySent"));
}

export function useAnswerInvitation() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(answerInvitation, ({ answer }) => t(`invitation.${answer}`));
}

/** Marks a mail read without a message, since opening it is the whole action. */
export function useMarkMailRead() {
  const reload = useReloadMail();
  const onError = useChangeError();
  return useMutation({ mutationFn: markMailRead, onSuccess: reload, onError });
}

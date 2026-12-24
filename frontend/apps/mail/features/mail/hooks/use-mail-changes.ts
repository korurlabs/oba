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
  saveDraft,
  sendMail,
  undoMailChange,
  writeDraft,
} from "../api";
import type { MailChange, MailFolder, MailSummary, WrittenMail } from "../schemas";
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
  done: (request: Request) => string,
  {
    refresh,
    beforeUndo,
    messageId,
  }: {
    /** Brings the screen up to date, when loading everything again is not enough. */
    refresh?: (request: Request) => void | Promise<void>;
    beforeUndo?: (request: Request) => void;
    /** Messages with the same id replace each other, and can be taken away by it. */
    messageId?: string;
  } = {}
) {
  const t = useTranslations("mail.changes");
  const reload = useReloadMail();
  const onError = useChangeError();
  const undo = useMutation({ mutationFn: undoMailChange, onSuccess: reload, onError });
  const takeBack = (undoToken: string, request: Request) => {
    beforeUndo?.(request);
    undo.mutate(undoToken);
  };
  return useMutation({
    mutationFn: change,
    onSuccess: (response, request) => {
      const undoToken = response.data?.undoToken;
      toast.success(done(request), {
        id: messageId,
        action: undoToken
          ? { label: t("undo"), onClick: () => takeBack(undoToken, request) }
          : undefined,
      });
      return refresh ? refresh(request) : reload();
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
  const queryClient = useQueryClient();
  const organizationId = useOrganizationId() ?? "";
  const reload = useReloadMail();
  return useUndoableChange(deleteMail, () => t("deleted"), {
    // Loading a deleted mail again fails and keeps its old text, so the browser's Back button
    // would show it with buttons that only fail. It leaves the lists at once and the reload is
    // not waited for, so the pane closes before anything asks for the mail again.
    refresh: (mailId) => {
      queryClient.setQueriesData<ApiResponse<MailSummary[]>>(
        { queryKey: MAIL_KEYS.lists(organizationId) },
        (list) => list && { ...list, data: list.data?.filter((mail) => mail.id !== mailId) }
      );
      queryClient.removeQueries({ queryKey: MAIL_KEYS.detail(organizationId, mailId) });
      void reload();
    },
  });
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

/** `onSent` runs even when the form is gone by then, so a sent text never waits to be sent again. */
export function useSendMail(onSent: () => void) {
  const t = useTranslations("mail.changes");
  const reload = useReloadMail();
  return useUndoableChange(sendMail, () => t("mailSent"), {
    refresh: () => {
      onSent();
      return reload();
    },
  });
}

const DRAFT_SAVED = "draft-saved";

/**
 * Undo takes the draft away again, so `putBack` first gives the written text back to the form.
 */
export function useSaveDraft(onSaved: () => void, putBack: (written: WrittenMail) => void) {
  const t = useTranslations("mail.changes");
  const reload = useReloadMail();
  return useUndoableChange(saveDraft, () => t("draftSaved"), {
    refresh: () => {
      onSaved();
      return reload();
    },
    beforeUndo: putBack,
    messageId: DRAFT_SAVED,
  });
}

/**
 * Takes the message of the last saved draft away. Its Undo brings back the text as it was then,
 * which would replace what the user has written or done since; the draft itself stays in Drafts.
 */
export function dropDraftUndo(): void {
  toast.dismiss(DRAFT_SAVED);
}

/** Asks AI for a first version; it goes to the form and changes no mail. */
export function useWriteDraft() {
  return useMutation({ mutationFn: writeDraft, onError: useChangeError() });
}

/** Marks a mail read without a message, since opening it is the whole action. */
export function useMarkMailRead() {
  const reload = useReloadMail();
  const onError = useChangeError();
  return useMutation({ mutationFn: markMailRead, onSuccess: reload, onError });
}

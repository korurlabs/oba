"use client";

import { useId } from "react";
import {
  useMutation,
  useQueryClient,
  type InfiniteData,
  type MutateOptions,
} from "@tanstack/react-query";
import { useTranslations } from "next-intl";
import { toast, type ExternalToast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import { useSecondsUntil } from "@/hooks/use-seconds-until";
import { busyUntil, NOT_PASSED_ON } from "@/lib/api/busy";
import {
  answerInvitation,
  deleteMail,
  downloadFile,
  markMailRead,
  moveMail,
  replyToMail,
  saveDraft,
  saveToDrive,
  sendMail,
  undoMailChange,
} from "../api";
import {
  changeErrorKey,
  isMailElsewhere,
  isMailGone,
  isNotPutBack,
  MailNotSentError,
} from "../lib/change-error";
import { mailProblemOf } from "../lib/mail-problem";
import { saveFile } from "../lib/save-file";
import { limitOf } from "../lib/size-limit";
import {
  MAX_RECIPIENTS,
  type Mail,
  type MailChange,
  type MailFile,
  type MailFolder,
  type MailPage,
  type WrittenMail,
} from "../schemas";
import { MAIL_KEYS } from "./query-keys";
import { useMailOwner } from "./use-mail-owner";
import { useSignInAgain } from "./use-sign-in-again";
import { mailTextKey, useOnItsWay, useSendIds, useTextOwner, useUnsentReply } from "./use-unsent";

/** Reloads every list, the open mail and the counts, because a change of one mail can show in all. */
function useReloadMail() {
  const queryClient = useQueryClient();
  const owner = useMailOwner();
  return () => queryClient.invalidateQueries({ queryKey: MAIL_KEYS.all(owner ?? "") });
}

/** Changes what the page holds of one mail, so the user need not wait for the lists to load again. */
function useMailCache() {
  const queryClient = useQueryClient();
  const owner = useMailOwner() ?? "";
  const changeLists = (change: (items: MailPage["items"]) => MailPage["items"]) =>
    queryClient.setQueriesData<InfiniteData<ApiResponse<MailPage>>>(
      { queryKey: MAIL_KEYS.lists(owner) },
      (list) =>
        list && {
          ...list,
          pages: list.pages.map((page) => ({
            ...page,
            data: page.data && { ...page.data, items: change(page.data.items) },
          })),
        }
    );
  return {
    /** The mail left the list it stood in; a list it moved to shows it after the reload. */
    leaveLists: (mailId: string) =>
      changeLists((items) => items.filter((mail) => mail.id !== mailId)),
    /** The mail is not where it was. What the page knew of it must not come back with the browser's Back button. */
    forget: (mailId: string) =>
      queryClient.removeQueries({ queryKey: MAIL_KEYS.detail(owner, mailId) }),
    markRead: (mailId: string) => {
      changeLists((items) =>
        items.map((mail) => (mail.id === mailId ? { ...mail, isUnread: false } : mail))
      );
      queryClient.setQueryData<ApiResponse<Mail>>(
        MAIL_KEYS.detail(owner, mailId),
        (mail) => mail && { ...mail, data: mail.data && { ...mail.data, isUnread: false } }
      );
    },
  };
}

/** Whether a busy mail server asked to wait before the next change, so the buttons rest. */
function useMustWait(): boolean {
  return useSecondsUntil(useOnItsWay().busyUntil) > 0;
}

type BusyKey = "busy" | "busySend" | "sendUnclear";

/** A calm word for a change a busy mail server turned away. False when that was not the reason. */
function useBusyMessage() {
  const t = useTranslations("mail.changes.errors");
  const { setBusyUntil } = useOnItsWay();
  return (error: Error, key: BusyKey, options?: ExternalToast): boolean => {
    const until = busyUntil(error);
    if (until === null) return false;
    console.warn("[mail] the mail server is busy:", error.message);
    setBusyUntil(until);
    const seconds = Math.max(1, Math.ceil((until - Date.now()) / 1000));
    toast.info(t(key, { seconds }), options);
    return true;
  };
}

/** The mail a change is about: a delete names it alone, the other changes in `mailId`. */
function mailIdOf(request: unknown): string | undefined {
  if (typeof request === "string") return request;
  const mailId = request instanceof Object && "mailId" in request ? request.mailId : undefined;
  return typeof mailId === "string" ? mailId : undefined;
}

/** What a refusal's message names: the addresses to correct and the limits it ran into. */
function refusalValues(error: Error) {
  const addresses = error instanceof MailNotSentError ? error.addresses : [];
  return { addresses: addresses.join(", "), most: MAX_RECIPIENTS, limit: limitOf(error) };
}

/** A message about a mail that may not have reached anybody, or one that asks for a new sign-in, stays until the user closes it. */
const UNTIL_CLOSED = { duration: Infinity };

/** Says why a change failed. A mail that is gone also leaves the screen. */
function useChangeError() {
  const t = useTranslations("mail.changes");
  const tProblem = useTranslations("problems");
  const reload = useReloadMail();
  const showBusy = useBusyMessage();
  const drop = useDropMail();
  const signInAgain = useSignInAgain();
  return (error: Error, mailId?: string) => {
    if (showBusy(error, "busy")) return;
    console.error("[mail] change failed:", error);
    const key = changeErrorKey(error);
    const problem = mailProblemOf(error);
    // Only a new sign-in helps here, so the message offers it and stays until it is used or closed.
    const signIn = key ? undefined : signInAgain(problem);
    toast.error(
      key
        ? t(`errors.${key}`, refusalValues(error))
        : problem === "failed"
          ? t("error")
          : tProblem(`${problem}.title`),
      signIn && { ...UNTIL_CLOSED, action: { label: tProblem("signIn"), onClick: signIn } }
    );
    if (isMailGone(error) && mailId) drop(mailId);
    else if (isMailElsewhere(error)) void reload();
  };
}

/**
 * A failed send says whether the mail can still have gone out, and keeps saying
 * it until a later try succeeds or the server tells that nobody got it.
 * `replyAddresses` are the addresses a reply goes to that the user cannot
 * correct: a refusal of an invalid address names them.
 */
function useSendError(textKey: string, replyAddresses: string[] = []) {
  const sendIds = useSendIds();
  const t = useTranslations("mail.changes.errors");
  const onError = useChangeError();
  const showBusy = useBusyMessage();
  return (error: Error, mailId?: string) => {
    const isUnclear = sendIds.mayBeSent(textKey, error);
    const messageId = sendIds.known.get(textKey)?.messageId;
    const options = { id: messageId, ...(isUnclear && UNTIL_CLOSED) };
    if (showBusy(error, isUnclear ? "sendUnclear" : "busySend", options)) return;
    const key = isUnclear ? "sendUnclear" : changeErrorKey(error);
    // The reason of an earlier try no longer holds for this one.
    if (!key && messageId) toast.dismiss(messageId);
    if (!key) return onError(error, mailId);
    console.error("[mail] send failed:", error);
    const text =
      key === "recipientInvalid" && replyAddresses.length > 0
        ? t("replyAddressInvalid", {
            count: replyAddresses.length,
            addresses: replyAddresses.join(", "),
          })
        : t(key, refusalValues(error));
    toast.error(text, { id: messageId, ...UNTIL_CLOSED });
  };
}

type ChangeOptions<Request, Answer> = {
  /** Brings the screen up to date, when loading everything again is not enough. */
  refresh?: (request: Request) => void | Promise<void>;
  afterUndo?: (request: Request, answer: Answer) => void;
  onError?: (error: Error, mailId?: string) => void;
  /** The text this change is about. One change of a text at a time, whichever form started it. */
  textKey?: string;
  /** Messages with the same id replace each other, and can be taken away by it. */
  messageId?: string;
};

/**
 * A change that says what it did, with an Undo in the message: mail is moved
 * and answered with one press, so a wrong press must be easy to take back. A
 * second press while the first is on its way does nothing, and neither does one
 * while a busy mail server wants to be left alone.
 */
export function useUndoableChange<Request, Answer extends MailChange = MailChange>(
  change: (request: Request) => Promise<ApiResponse<Answer>>,
  done: (request: Request) => string,
  { refresh, afterUndo, onError, textKey, messageId }: ChangeOptions<Request, Answer> = {}
) {
  const t = useTranslations("mail.changes");
  const reload = useReloadMail();
  const showError = useChangeError();
  const showBusy = useBusyMessage();
  const onItsWay = useOnItsWay();
  const mustWait = useMustWait();
  const ownKey = useId();
  const key = textKey ?? ownKey;

  const undo = useMutation({
    mutationFn: ({ undoToken }: { undoToken: string; request: Request; answer: Answer }) =>
      undoMailChange(undoToken),
    onSuccess: (_, { request, answer }) => {
      afterUndo?.(request, answer);
      return reload();
    },
    onError: (error, again) => {
      if (isNotPutBack(error)) {
        console.error("[mail] undo stopped the mail, but could not put it back:", error);
        toast.error(t("errors.notPutBack"), UNTIL_CLOSED);
        // Nobody got the reply, so its text must not be lost with it.
        afterUndo?.(again.request, again.answer);
        return reload();
      }
      // The message with the Undo closed when it was pressed, so this one offers it again, and
      // stays until the wait is over and the Undo can work.
      const action = { label: t("undo"), onClick: () => undo.mutate(again) };
      if (!showBusy(error, "busy", { action, ...UNTIL_CLOSED })) showError(error);
    },
  });
  const mutation = useMutation({
    mutationFn: change,
    onSuccess: (response, request) => {
      const answer = response.data;
      const { undoToken, refusedRecipients = [] } = answer ?? {};
      // No button to send it again: that would give the mail twice to those who have it.
      const isRefused = refusedRecipients.length > 0;
      const addresses = refusedRecipients.join(", ");
      const show = isRefused ? toast.error : toast.success;
      show(isRefused ? t("errors.partlyRefused", { addresses }) : done(request), {
        id: messageId,
        ...(isRefused && UNTIL_CLOSED),
        action:
          answer && undoToken
            ? { label: t("undo"), onClick: () => undo.mutate({ undoToken, request, answer }) }
            : undefined,
      });
      return refresh ? refresh(request) : reload();
    },
    onError: (error, request) => (onError ?? showError)(error, mailIdOf(request)),
    onSettled: (_, error) => onItsWay.end(key, !error),
  });

  type Options = MutateOptions<ApiResponse<Answer>, Error, Request>;
  const mutate = (request: Request, options?: Options) => {
    if (!mustWait && onItsWay.start(key)) mutation.mutate(request, options);
  };
  return { mutate, isPending: onItsWay.keys.has(key), mustWait };
}

/** The folders a mail is moved to by hand. */
type MoveTarget = Extract<MailFolder, "inbox" | "later" | "archive" | "blocked">;

export function useMoveMail() {
  const t = useTranslations("mail.changes");
  const cache = useMailCache();
  const reload = useReloadMail();
  return useUndoableChange(
    (request: { mailId: string; folder: MoveTarget }) => moveMail(request),
    ({ folder }) => t(`moved.${folder}`),
    {
      refresh: ({ mailId }) => {
        cache.leaveLists(mailId);
        void reload();
      },
    }
  );
}

/** Takes a mail that no longer exists off the screen before anything asks for it again. */
function useDropMail() {
  const cache = useMailCache();
  const reload = useReloadMail();
  return (mailId: string | null) => {
    if (mailId) {
      cache.leaveLists(mailId);
      cache.forget(mailId);
    }
    void reload();
  };
}

export function useDeleteMail(textKey?: string) {
  const t = useTranslations("mail.changes");
  return useUndoableChange(deleteMail, () => t("deleted"), { refresh: useDropMail(), textKey });
}

/**
 * The mail was sent, so the same text again is a new mail and the message of its failed try goes.
 * Each text has its own message, which only its own success dismisses: never another mail's.
 */
function useSent(textKey: string) {
  const sendIds = useSendIds();
  return () => {
    const messageId = sendIds.known.get(textKey)?.messageId;
    if (messageId) toast.dismiss(messageId);
    sendIds.forget(textKey);
  };
}

/** The text goes when the reply is sent, and comes back when that is undone. */
/** `replyAddresses`: a reply address the sender named in place of their own, which a refusal names. */
export function useReplyToMail(mailId: string, replyAddresses: string[] = []) {
  const t = useTranslations("mail.changes");
  const reload = useReloadMail();
  const sendIds = useSendIds();
  const textKey = `${useTextOwner()}/reply/${mailId}`;
  const [, change, forget] = useUnsentReply(mailId);
  const onError = useSendError(textKey, replyAddresses);
  const sent = useSent(textKey);
  return useUndoableChange(
    (reply: Omit<Parameters<typeof replyToMail>[0], "mailId" | "sendId">) =>
      replyToMail({ mailId, ...reply, sendId: sendIds.startTry(textKey, reply) }),
    () => t("replySent"),
    {
      refresh: () => {
        sent();
        forget();
        return reload();
      },
      afterUndo: change,
      onError: (error) => onError(error, mailId),
      textKey,
    }
  );
}

export function useAnswerInvitation() {
  const t = useTranslations("mail.changes");
  return useUndoableChange(answerInvitation, ({ answer }) => t(`invitation.${answer}`));
}

/** `onSent` runs even when the form is gone by then, so a sent text never waits to be sent again. */
export function useSendMail(textKey: string, onSent: () => void) {
  const t = useTranslations("mail.changes");
  const drop = useDropMail();
  const sendIds = useSendIds();
  const sent = useSent(textKey);
  return useUndoableChange(
    ({ draftId, ...mail }: WrittenMail) =>
      // A draft saved on the way takes the id along (see useSaveDraft), so it stays the same mail.
      sendMail({ ...mail, draftId, sendId: sendIds.startTry(textKey, mail) }),
    () => t("mailSent"),
    {
      refresh: ({ draftId }) => {
        sent();
        onSent();
        drop(draftId);
      },
      onError: useSendError(textKey),
      textKey,
    }
  );
}

const DRAFT_SAVED = "draft-saved";

/** Saves the text as a new draft when the one it continues was sent or deleted elsewhere. */
async function saveDraftAnyway(written: WrittenMail) {
  try {
    return await saveDraft(written);
  } catch (error) {
    if (!written.draftId || !isMailGone(error)) throw error;
    return saveDraft({ ...written, draftId: null });
  }
}

/** Undo takes the draft away again, so `putBack` then gives the written text back to the form. */
export function useSaveDraft(
  textKey: string,
  onSaved: () => void,
  putBack: (written: WrittenMail) => void
) {
  const t = useTranslations("mail.changes");
  const drop = useDropMail();
  const sendIds = useSendIds();
  const owner = useTextOwner();
  const save = async (written: WrittenMail) => {
    const saved = await saveDraftAnyway(written);
    // A send from Drafts after an unclear one is another try of the same mail, and keeps its id.
    if (saved.data) sendIds.move(textKey, mailTextKey(owner, saved.data.draftId));
    return saved;
  };
  return useUndoableChange(save, () => t("draftSaved"), {
    refresh: ({ draftId }) => {
      onSaved();
      drop(draftId);
    },
    afterUndo: (written, { draftId }) => {
      // The text is the unsaved form's again, and so is the id of its unclear send.
      sendIds.move(mailTextKey(owner, draftId), textKey);
      putBack(written);
    },
    textKey,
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

type DriveRefusal =
  "noDrive" | "driveBusy" | "driveNotKept" | "driveTooLarge" | "driveFileGone" | "driveBlocked";

/** The texts under `mail.changes.errors` for a refused save to Drive, by the code of the refusal. */
const DRIVE_REFUSAL_OF_CODE: Partial<Record<string, DriveRefusal>> = {
  // The API refuses a user without the app; here that app is Drive, since the mail itself is open.
  APP_SEC_001: "noDrive",
  // Too many files are on their way; nothing was kept, so the same save may be tried again soon.
  [NOT_PASSED_ON]: "driveBusy",
  // The API could not keep the file for Drive to read.
  MAIL_INT_002: "driveNotKept",
  // Trying again cannot help with these: the file is too large, gone, or in a mail that was blocked.
  MAIL_VAL_001: "driveTooLarge",
  MAIL_NOT_003: "driveFileGone",
  STW_NOT_003: "driveFileGone",
  MAIL_VAL_011: "driveBlocked",
};

/** Saves an attached file in Drive. Drive keeps it, so there is no undo. */
export function useSaveToDrive(mailId: string, fileId: string) {
  const t = useTranslations("mail.changes");
  const queryClient = useQueryClient();
  const owner = useMailOwner() ?? "";
  const onError = useChangeError();
  const mustWait = useMustWait();
  const save = useMutation({
    mutationFn: () => saveToDrive({ mailId, fileId }),
    onSuccess: () => {
      queryClient.setQueryData(MAIL_KEYS.savedFile(owner, mailId, fileId), true);
      toast.success(t("attachmentSaved"));
    },
    onError: (error) => {
      const refusal = isApiError(error) ? DRIVE_REFUSAL_OF_CODE[error.code ?? ""] : undefined;
      if (!refusal) return onError(error);
      console.error("[mail] save to Drive refused:", error);
      toast.error(t(`errors.${refusal}`));
    },
  });
  return { ...save, mustWait };
}

/** The texts under `mail.files` for a refused download, by the code of the refusal. */
const DOWNLOAD_REFUSAL_OF_CODE: Partial<Record<string, "gone" | "tooLargeToOpen" | "blockedFile">> =
  {
    MAIL_NOT_001: "gone",
    MAIL_NOT_003: "gone",
    STW_NOT_003: "gone",
    MAIL_VAL_001: "tooLargeToOpen",
    // The mail was blocked after it was opened, so its files stay closed.
    MAIL_VAL_011: "blockedFile",
  };

/** Gives an attached file to the browser to keep. */
export function useDownloadFile(mailId: string, { id, name }: MailFile) {
  const t = useTranslations("mail.files");
  const onError = useChangeError();
  return useMutation({
    mutationFn: () => downloadFile({ mailId, fileId: id }),
    onSuccess: (content) => saveFile(name, content),
    onError: (error) => {
      const refusal = isApiError(error) ? DOWNLOAD_REFUSAL_OF_CODE[error.code ?? ""] : undefined;
      if (!refusal) return onError(error);
      console.error("[mail] download failed:", error);
      toast.error(t(refusal, { name }));
    },
  });
}

/** Marks a mail read without a message, since opening it is the whole action. */
export function useMarkMailRead() {
  const cache = useMailCache();
  const queryClient = useQueryClient();
  const owner = useMailOwner() ?? "";
  const onError = useChangeError();
  return useMutation({
    mutationFn: markMailRead,
    // The user did not ask for this, so a busy server is asked once more before they hear of it.
    // The API client already repeats a request the server did not pass on.
    retry: (failures, error) =>
      failures === 0 && busyUntil(error) !== null && !isApiError(error, NOT_PASSED_ON),
    retryDelay: (_, error) => Math.max(0, (busyUntil(error) ?? 0) - Date.now()),
    onSuccess: (_, mailId) => {
      cache.markRead(mailId);
      return queryClient.invalidateQueries({ queryKey: MAIL_KEYS.counts(owner) });
    },
    onError,
  });
}

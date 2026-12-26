import axios from "axios";
import { ApiError, isApiError } from "@oba/shared/api/axios";
import type { ApiResponse } from "@oba/shared/schema";
import { API_ROUTES } from "@/lib/api-routes";
import { api } from "@/lib/api/client";
import { withData } from "@/lib/api/envelope";
import { ensureSent } from "../lib/change-error";
import { MAIL_NOT_FOUND } from "../lib/mail-problem";
import {
  mailChangeSchema,
  mailCountsSchema,
  attachmentSchema,
  mailPageSchema,
  mailSchema,
  savedDraftSchema,
  type Mail,
  type MailAnswer,
  type MailCounts,
  type Attachment,
  type MailFile,
  type MailFolder,
  type MailListRequest,
  type MailPage,
  type SentMail,
  type SentReply,
  type WrittenMail,
} from "../schemas";

/** The longest search the API takes; what stands after it would only be refused. */
const LONGEST_SEARCH = 200;

/**
 * The mail of a folder or shared mailbox, newest first, narrowed by a search
 * in names and text. One page: the next one starts `before` the last mail of
 * this one, and answers `STW_NOT_002` when that mail has left the list.
 */
export async function listMails({ view, search, before, limit }: MailListRequest) {
  const res = await api.get<ApiResponse<unknown>>(API_ROUTES.mails.list, {
    params: { view, search: search?.slice(0, LONGEST_SEARCH), before, limit },
  });
  return withData<MailPage>(mailPageSchema, res.data);
}

/** One whole mail. The time zone says whether the user is free on the day of an invitation. */
export async function getMail(mailId: string): Promise<ApiResponse<Mail>> {
  const { timeZone } = Intl.DateTimeFormat().resolvedOptions();
  const path = API_ROUTES.mails.detail(mailId);
  const res = await api.get<ApiResponse<unknown>>(path, { params: { timeZone } });
  if ((res.data.data as { folder?: unknown } | null)?.folder === "trash") {
    throw new ApiError("The mail is in the bin", { status: 404, code: MAIL_NOT_FOUND });
  }
  return withData(mailSchema, res.data);
}

/** One mail with its pictures from other servers, whose owners learn by it that the mail was opened. */
export async function getMailWithPictures(mailId: string): Promise<ApiResponse<Mail>> {
  const res = await api.get<ApiResponse<unknown>>(API_ROUTES.mails.detail(mailId), {
    params: { showRemoteImages: true },
  });
  return withData(mailSchema, res.data);
}

/** The numbers beside the menu's folders. */
export async function getMailCounts(): Promise<ApiResponse<MailCounts>> {
  const res = await api.get<ApiResponse<unknown>>(API_ROUTES.mails.counts);
  return withData(mailCountsSchema, res.data);
}

/** Moves a mail to another folder. */
export async function moveMail({ mailId, folder }: { mailId: string; folder: MailFolder }) {
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.mails.move(mailId), { folder });
  return withData(mailChangeSchema, res.data);
}

/** Moves a mail to the bin of its mailbox; the answer carries the token that undoes it. */
export async function deleteMail(mailId: string) {
  const res = await api.delete<ApiResponse<unknown>>(API_ROUTES.mails.detail(mailId));
  return withData(mailChangeSchema, res.data);
}

export async function markMailRead(mailId: string) {
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.mails.read(mailId));
  return withData(mailChangeSchema, res.data);
}

/** Undoes one earlier change by its token; one that is too late answers `MAIL_NOT_002`. */
export async function undoMailChange(undoToken: string): Promise<void> {
  await api.post(API_ROUTES.mails.undo, { undoToken });
}

/** The API takes a file by its id and name; the size is only the page's own. */
const toFiles = (files: readonly Attachment[]): MailFile[] =>
  files.map(({ id, name, contentType }) => ({ id, name, contentType }));

/** Sends a reply: it appears in Sent, and the mail no longer asks for an answer. */
export async function replyToMail({ mailId, ...reply }: SentReply) {
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.mails.reply(mailId), {
    ...reply,
    attachments: toFiles(reply.attachments),
  });
  return ensureSent(res.data);
}

/** Accepts or declines the invitation in a mail. */
export async function answerInvitation({
  mailId,
  answer,
}: {
  mailId: string;
  answer: Exclude<MailAnswer, "replied">;
}) {
  const path = API_ROUTES.mails.invitationAnswer(mailId);
  const res = await api.post<ApiResponse<unknown>>(path, { answer });
  return withData(mailChangeSchema, res.data);
}

/** Saves a mail in Drafts, in place of the draft it continues. Every save makes a draft with a new id. */
export async function saveDraft(written: WrittenMail) {
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.mails.drafts, {
    ...written,
    attachments: toFiles(written.attachments),
    sendId: null,
  });
  return withData(savedDraftSchema, res.data);
}

/** Sends a written mail. The undo stops it and gives the text back as a draft. */
export async function sendMail(mail: SentMail) {
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.mails.send, {
    ...mail,
    attachments: toFiles(mail.attachments),
  });
  return ensureSent(res.data);
}

/** A large file on a slow line needs longer than the answer to a press. */
const FILE_TIMEOUT_MS = 5 * 60_000;

/** Stores a file for a mail that is being written; `signal` stops it. */
export async function uploadFile(
  file: File,
  signal: AbortSignal
): Promise<ApiResponse<Attachment>> {
  const form = new FormData();
  form.append("file", file);
  const res = await api.post<ApiResponse<unknown>>(API_ROUTES.attachments.upload, form, {
    headers: { "Content-Type": "multipart/form-data" },
    timeout: FILE_TIMEOUT_MS,
    signal,
  });
  return withData(attachmentSchema, res.data);
}

/** The content of an attached file. */
export async function downloadFile({ mailId, fileId }: { mailId: string; fileId: string }) {
  try {
    const res = await api.get<Blob>(API_ROUTES.attachments.download(mailId, fileId), {
      responseType: "blob",
      timeout: FILE_TIMEOUT_MS,
    });
    return res.data;
  } catch (error) {
    throw await withCodeOfFile(error);
  }
}

/** A refused download brings its error as a file; its code tells a blocked mail from a large file. */
async function withCodeOfFile(error: unknown): Promise<unknown> {
  const cause = isApiError(error) && axios.isAxiosError(error.cause) ? error.cause : undefined;
  const body: unknown = cause?.response?.data;
  if (!cause?.response || !(body instanceof Blob)) return error;
  try {
    const refusal = (JSON.parse(await body.text()) as Partial<ApiResponse>).error;
    const errorValues = refusal?.errorValues ?? undefined;
    return new ApiError(cause.message, {
      status: cause.response.status,
      code: refusal?.code,
      errorValues,
      cause,
    });
  } catch (parseError) {
    // A proxy answers with a page of its own; then the status is all the user is told about.
    console.error("[mail] the refusal of a download could not be read:", parseError);
    return error;
  }
}

/** Saves an attached file in the Drive of the organization, outside every folder. */
export async function saveToDrive({ mailId, fileId }: { mailId: string; fileId: string }) {
  const path = API_ROUTES.attachments.saveToDrive(mailId, fileId);
  await api.post(path, { folderId: null });
}

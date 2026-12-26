"use client";

import { useEffect, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import { uploadFile } from "../api";
import { mailProblemOf } from "../lib/mail-problem";
import { limitOf } from "../lib/size-limit";
import { MAX_FILES, MAX_MAIL_BYTES, type Attachment } from "../schemas";

/** The mail server took as much from the user as it allows for now. */
const QUOTA_USED = "STW_API_001";
/** The mail server is busy and turned the file away before it took any of it. */
const BUSY = "MAIL_API_001";

type Upload = { id: string; name: string };
type Job = Upload & { file: File; controller: AbortController; isRunning: boolean };

type Refusal = "tooLargeForServer" | "quotaUsed" | "busy" | "noFile";

/** The texts under `mail.files` for a file the server refused, by the code of the refusal. */
const REFUSAL_OF_CODE: Partial<Record<string, Refusal>> = {
  [QUOTA_USED]: "quotaUsed",
  [BUSY]: "busy",
  STW_API_002: "busy",
  STW_API_003: "busy",
  // The request arrived without the file, so the browser could not read it from the disk.
  MAIL_VAL_006: "noFile",
  GEN_API_008: "tooLargeForServer",
};

const sizeOf = (files: Iterable<{ size: number }>) =>
  [...files].reduce((total, { size }) => total + size, 0);

/** The texts under `mail.files` for a file that was not attached. */
function refusalOf(error: unknown): Refusal | null {
  if (!isApiError(error)) return null;
  return REFUSAL_OF_CODE[error.code ?? ""] ?? (error.status === 413 ? "tooLargeForServer" : null);
}

/**
 * Uploads the files the user picks, one after the other, and hands each on when
 * it is stored: the API takes one file at a time from a person and refuses more.
 * A file the server would refuse is refused here before anything is sent. Leaving the page
 * stops what is not stored yet and says so; `changeLost` keeps those names with the text until
 * each file is stored or refused, so they are asked for when the text comes back.
 */
export function useUploads(
  attached: readonly Attachment[],
  onUploaded: (file: Attachment) => void,
  changeLost: (change: (files: Attachment[]) => Attachment[]) => void
) {
  const t = useTranslations("mail.files");
  const tProblem = useTranslations("problems");
  const [uploads, setUploads] = useState<Upload[]>([]);
  // The files that are not stored yet, in the order they were picked; the first is on its way.
  const jobs = useRef<Job[]>([]);

  useEffect(() => {
    const all = jobs.current;
    return () => {
      if (all.length > 0) toast.error(t("stopped"));
      for (const { controller } of all) controller.abort();
      all.length = 0;
    };
  }, [t]);

  const uploadNext = async () => {
    const job = jobs.current[0];
    if (!job || job.isRunning) return;
    job.isRunning = true;
    const { id, file, controller } = job;
    try {
      const { data } = await uploadFile(file, controller.signal);
      // The total of a mail is counted in the sizes the page picked, the same as before the upload.
      if (data && !controller.signal.aborted) onUploaded({ ...data, size: file.size });
    } catch (error) {
      // The page told the user when it stopped the upload.
      if (controller.signal.aborted) return;
      console.error("[mail] upload failed:", error);
      const refusal = refusalOf(error);
      const problem = mailProblemOf(error);
      const reason = problem === "failed" ? "" : tProblem(`${problem}.title`);
      toast.error(t(refusal ?? "failed", { name: file.name, reason, limit: limitOf(error) }));
    } finally {
      if (!controller.signal.aborted) {
        changeLost((files) => files.filter((it) => it.id !== id));
        jobs.current.shift();
        setUploads((before) => before.filter((it) => it.id !== id));
        void uploadNext();
      }
    }
  };

  const pick = (files: readonly File[]) => {
    const room = MAX_FILES - attached.length - jobs.current.length;
    if (files.length > room) toast.error(t("tooMany", { count: MAX_FILES }));
    const picked: Attachment[] = [];
    for (const file of files.slice(0, Math.max(room, 0))) {
      // The attached files keep their sizes in the text above the pages, so a new form counts them too.
      const waiting = jobs.current.map((job) => job.file);
      const total = sizeOf(attached) + sizeOf(waiting) + file.size;
      if (file.size > MAX_MAIL_BYTES) toast.error(t("tooLarge", { name: file.name }));
      else if (total > MAX_MAIL_BYTES) toast.error(t("tooLargeTogether", { name: file.name }));
      else {
        const job = { id: crypto.randomUUID(), name: file.name, file, isRunning: false };
        jobs.current.push({ ...job, controller: new AbortController() });
        picked.push({ id: job.id, name: file.name, size: file.size, contentType: file.type });
      }
    }
    if (picked.length > 0) changeLost((lost) => [...lost, ...picked]);
    setUploads(jobs.current.map(({ id, name }) => ({ id, name })));
    void uploadNext();
  };

  return { uploads, isUploading: uploads.length > 0, pick };
}

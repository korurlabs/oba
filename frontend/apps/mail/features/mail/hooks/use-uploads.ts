"use client";

import { useEffect, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import { busyUntil, QUOTA_USED } from "@/lib/api/busy";
import { uploadFile } from "../api";
import { mailProblemOf } from "../lib/mail-problem";
import { limitOf } from "../lib/size-limit";
import { MAX_FILES, MAX_MAIL_BYTES, type Attachment } from "../schemas";

/** The API passes on one file at a time per person, so more at once only wait there. */
const MOST_AT_ONCE = 2;
/** How often a file a busy server refused is sent again before the user has to ask for it. */
const MOST_REPEATS = 3;

type UploadState = "waiting" | "running" | "failed";
export type Upload = { id: string; name: string; state: UploadState };
type Job = Upload & { file: File; size: number; repeats: number; controller: AbortController };

const millisecondsUntil = (moment: number) => moment - Date.now();

const sizeOf = (files: Iterable<{ size: number }>) =>
  [...files].reduce((total, { size }) => total + size, 0);

type Refusal = "tooLargeForServer" | "quotaUsed" | "noFile";

/** The texts under `mail.files` for a file the server refused, by the code of the refusal. */
const REFUSAL_OF_CODE: Partial<Record<string, Refusal>> = {
  [QUOTA_USED]: "quotaUsed",
  // The request arrived without the file, so the browser could not read it from the disk.
  MAIL_VAL_006: "noFile",
  GEN_API_008: "tooLargeForServer",
};

/** The texts under `mail.files` for a file that was not attached. */
function refusalOf(error: unknown): Refusal | null {
  if (!isApiError(error)) return null;
  return REFUSAL_OF_CODE[error.code ?? ""] ?? (error.status === 413 ? "tooLargeForServer" : null);
}

/**
 * Uploads the files the user picks, a few at a time, and hands each on when it
 * is stored. A file the server would refuse is refused here before anything is
 * sent. While the server is busy no further file is sent. Leaving the page
 * stops what is not stored yet and says so. `changeLost` keeps the names of
 * those files with the text, so they are asked for when the text comes back.
 */
export function useUploads(
  attached: readonly Attachment[],
  onUploaded: (file: Attachment) => void,
  changeLost: (change: (files: Attachment[]) => Attachment[]) => void
) {
  const t = useTranslations("mail.files");
  const tProblem = useTranslations("problems");
  const [uploads, setUploads] = useState<Upload[]>([]);
  const jobs = useRef(new Map<string, Job>());
  const rest = useRef<{ until: number; timer?: ReturnType<typeof setTimeout> }>({ until: 0 });

  useEffect(() => {
    const all = jobs.current;
    const resting = rest.current;
    return () => {
      clearTimeout(resting.timer);
      if (all.size > 0) toast.error(t("stopped"));
      for (const { controller } of all.values()) controller.abort();
      all.clear();
    };
  }, [t]);

  const show = () =>
    setUploads([...jobs.current.values()].map(({ id, name, state }) => ({ id, name, state })));

  /** The file is stored, refused or taken away, so nobody has to attach it again. */
  const settle = (id: string) => {
    jobs.current.delete(id);
    changeLost((files) => files.filter((file) => file.id !== id));
  };

  /** Starts the files whose turn it is; after a busy answer once the server can be asked again. */
  const next = () => {
    clearTimeout(rest.current.timer);
    const wait = millisecondsUntil(rest.current.until);
    if (wait > 0) {
      rest.current.timer = setTimeout(next, wait);
    } else {
      const all = [...jobs.current.values()];
      const free = MOST_AT_ONCE - all.filter(({ state }) => state === "running").length;
      const waiting = all.filter(({ state }) => state === "waiting");
      for (const job of waiting.slice(0, Math.max(free, 0))) void upload(job);
    }
    show();
  };

  const upload = async (job: Job) => {
    const { id, name, file, controller } = job;
    job.state = "running";
    try {
      const { data } = await uploadFile(file, controller.signal);
      if (controller.signal.aborted) return;
      // The total of a mail is counted in the sizes the page picked, the same as before the upload.
      if (data) onUploaded({ ...data, size: file.size });
      settle(id);
    } catch (error) {
      // The page told the user when it stopped the upload.
      if (controller.signal.aborted) return;
      const until = busyUntil(error);
      if (until !== null) {
        console.warn("[mail] a file has to wait, the mail server is busy:", id);
        rest.current.until = Math.max(rest.current.until, until);
        job.state = job.repeats < MOST_REPEATS ? "waiting" : "failed";
        job.repeats += 1;
      } else {
        console.error("[mail] upload failed:", error);
        settle(id);
        const problem = mailProblemOf(error);
        const reason = problem === "failed" ? "" : tProblem(`${problem}.title`);
        toast.error(t(refusalOf(error) ?? "failed", { name, reason, limit: limitOf(error) }));
      }
    }
    next();
  };

  const pick = (files: readonly File[]) => {
    const room = MAX_FILES - attached.length - jobs.current.size;
    if (files.length > room) toast.error(t("tooMany", { count: MAX_FILES }));
    const picked: Attachment[] = [];
    for (const file of files.slice(0, Math.max(room, 0))) {
      const { name, size } = file;
      const total = sizeOf(attached) + sizeOf(jobs.current.values()) + size;
      if (size > MAX_MAIL_BYTES) toast.error(t("tooLarge", { name }));
      else if (total > MAX_MAIL_BYTES) toast.error(t("tooLargeTogether", { name }));
      else {
        const id = crypto.randomUUID();
        const controller = new AbortController();
        jobs.current.set(id, { id, name, size, file, controller, state: "waiting", repeats: 0 });
        picked.push({ id, name, size, contentType: file.type });
      }
    }
    if (picked.length > 0) changeLost((lost) => [...lost, ...picked]);
    next();
  };

  /** Puts a file that failed back in the line. */
  const retry = (id: string) => {
    const job = jobs.current.get(id);
    if (job?.state !== "failed") return;
    job.state = "waiting";
    job.repeats = 0;
    next();
  };

  /** Takes a file away that is not on its way. */
  const drop = (id: string) => {
    if (jobs.current.get(id)?.state !== "running") settle(id);
    next();
  };

  // A file that failed holds the mail back too, so it does not leave without it unnoticed.
  return { uploads, isUploading: uploads.length > 0, pick, retry, drop };
}

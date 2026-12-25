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

type Upload = { id: string; name: string };
type Running = { size: number; controller: AbortController };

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
 * Uploads the files the user picks and hands each on when it is stored. A file
 * the server would refuse is refused here before anything is sent. Leaving the
 * page stops what is still on its way and says so.
 */
export function useUploads(
  attached: readonly Attachment[],
  onUploaded: (file: Attachment) => void
) {
  const t = useTranslations("mail.files");
  const tProblem = useTranslations("problems");
  const [uploads, setUploads] = useState<Upload[]>([]);
  const running = useRef(new Map<string, Running>());

  useEffect(() => {
    const all = running.current;
    return () => {
      if (all.size > 0) toast.error(t("stopped"));
      for (const { controller } of all.values()) controller.abort();
      all.clear();
    };
  }, [t]);

  const upload = async (file: File) => {
    const id = crypto.randomUUID();
    const controller = new AbortController();
    running.current.set(id, { size: file.size, controller });
    setUploads((before) => [...before, { id, name: file.name }]);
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
      running.current.delete(id);
      if (!controller.signal.aborted) {
        setUploads((before) => before.filter((it) => it.id !== id));
      }
    }
  };

  const pick = (files: readonly File[]) => {
    const room = MAX_FILES - attached.length - running.current.size;
    if (files.length > room) toast.error(t("tooMany", { count: MAX_FILES }));
    for (const file of files.slice(0, Math.max(room, 0))) {
      const total = sizeOf(attached) + sizeOf(running.current.values()) + file.size;
      if (file.size > MAX_MAIL_BYTES) toast.error(t("tooLarge", { name: file.name }));
      else if (total > MAX_MAIL_BYTES) toast.error(t("tooLargeTogether", { name: file.name }));
      else void upload(file);
    }
  };

  return { uploads, isUploading: uploads.length > 0, pick };
}

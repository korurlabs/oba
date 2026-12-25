"use client";

import { useEffect, useRef, useState } from "react";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { isApiError } from "@oba/shared/api/axios";
import { uploadFile } from "../api";
import { mailProblemOf } from "../lib/mail-problem";
import { limitOf } from "../lib/size-limit";
import { MAX_FILES, MAX_MAIL_BYTES, type MailFile } from "../schemas";

/** The mail server took as much from the user as it allows for now. */
const QUOTA_USED = "STW_API_001";

type Upload = { id: string; name: string };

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
export function useUploads(attached: readonly MailFile[], onUploaded: (file: MailFile) => void) {
  const t = useTranslations("mail.files");
  const tProblem = useTranslations("problems");
  const [uploads, setUploads] = useState<Upload[]>([]);
  const running = useRef(new Map<string, AbortController>());
  // Sizes of the files this form uploads, by id; the API counts what a forward or draft brings.
  const sizes = useRef(new Map<string, number>());

  useEffect(() => {
    const all = running.current;
    return () => {
      if (all.size > 0) toast.error(t("stopped"));
      for (const upload of all.values()) upload.abort();
      all.clear();
    };
  }, [t]);

  const upload = async (file: File) => {
    const id = crypto.randomUUID();
    const controller = new AbortController();
    running.current.set(id, controller);
    sizes.current.set(id, file.size);
    setUploads((before) => [...before, { id, name: file.name }]);
    try {
      const { data } = await uploadFile(file, controller.signal);
      if (data) sizes.current.set(data.id, file.size);
      if (data && !controller.signal.aborted) onUploaded(data);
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
      sizes.current.delete(id);
      if (!controller.signal.aborted) {
        setUploads((before) => before.filter((it) => it.id !== id));
      }
    }
  };

  const pick = (files: readonly File[]) => {
    const room = MAX_FILES - attached.length - running.current.size;
    if (files.length > room) toast.error(t("tooMany", { count: MAX_FILES }));
    const ids = [...attached.map((file) => file.id), ...running.current.keys()];
    let total = ids.reduce((sum, id) => sum + (sizes.current.get(id) ?? 0), 0);
    for (const file of files.slice(0, Math.max(room, 0))) {
      if (file.size > MAX_MAIL_BYTES) toast.error(t("tooLarge", { name: file.name }));
      else if (total + file.size > MAX_MAIL_BYTES) {
        toast.error(t("tooLargeTogether", { name: file.name }));
      } else {
        total += file.size;
        void upload(file);
      }
    }
  };

  return { uploads, isUploading: uploads.length > 0, pick };
}

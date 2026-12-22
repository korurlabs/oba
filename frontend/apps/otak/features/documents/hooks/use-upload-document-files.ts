"use client";

import { useCallback, useState } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { DOCUMENT_FOLDER_KEYS } from "@/features/document-folders/hooks/query-keys";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { uploadDocumentFile } from "@oba/shared/features/documents/api";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { runUploadQueue, type UploadState } from "../lib/upload-queue";
import { DOCUMENT_KEYS } from "@oba/shared/features/documents/hooks/query-keys";

/** One file of the current upload, as the progress list shows it. */
export type UploadItem = { key: string; name: string; state: UploadState };

/**
 * Uploads files from the browser into a folder of the library, or its root
 * for null, one after another. Every refused file gets a toast with its name
 * and the reason; the others go on. Once the batch is through, the document
 * lists and the folder counts are refreshed. The items stay until `clear`,
 * so the user sees what went in and what did not.
 */
export function useUploadDocumentFiles() {
  const queryClient = useQueryClient();
  const organizationId = useOrganizationId();
  const t = useTranslations("documents");
  const [items, setItems] = useState<UploadItem[]>([]);
  const [isUploading, setIsUploading] = useState(false);

  const start = useCallback(
    async (files: readonly File[], folderId: string | null) => {
      if (files.length === 0 || isUploading) return;
      const batch = Date.now();
      setItems(
        files.map((file, index) => ({
          key: `${batch}-${index}`,
          name: file.name,
          state: { status: "waiting" },
        }))
      );
      setIsUploading(true);
      const onUpdate = (index: number, state: UploadState) => {
        setItems((current) =>
          current.map((item, at) => (at === index ? { ...item, state } : item))
        );
        const name = files[index]?.name ?? "";
        if (state.status === "tooLarge") {
          toast.error(t("upload.toast.tooLarge", { name }));
        } else if (state.status === "failed") {
          console.error(`[documents] the file ${name} could not be uploaded:`, state.error);
          const reason = documentErrorText(state.error, t, "upload.toast.failedReason");
          toast.error(t("upload.toast.failed", { name, reason }));
        }
      };
      const states = await runUploadQueue(
        files,
        (file, onProgress) => uploadDocumentFile(file, folderId, onProgress),
        onUpdate
      );
      setIsUploading(false);
      const uploaded = states.filter((state) => state.status === "done").length;
      if (uploaded > 0) {
        toast.success(t("upload.toast.done", { count: uploaded }));
        if (organizationId) {
          void queryClient.invalidateQueries({ queryKey: DOCUMENT_KEYS.all(organizationId) });
          void queryClient.invalidateQueries({
            queryKey: DOCUMENT_FOLDER_KEYS.all(organizationId),
          });
        }
      }
    },
    [isUploading, organizationId, queryClient, t]
  );

  const clear = useCallback(() => setItems([]), []);

  return { items, isUploading, start, clear };
}

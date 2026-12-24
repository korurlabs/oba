"use client";

import { useCallback } from "react";
import { useTranslations } from "next-intl";
import { useAttachments, useUploadAttachments } from "@oba/shared/features/attachments/hooks";
import { StorageEntityType } from "@oba/shared/features/attachments/schemas";

/**
 * The files attached to a page, through the shared `/storage/attachments`
 * endpoints. A page's attachments are kept as a record: the server refuses
 * their delete (`KLK_SEC_002`), so Kalkan offers no delete hook.
 */
export function usePageAttachments(pageId: string | undefined) {
  return useAttachments(StorageEntityType.KALKAN_PAGE, pageId);
}

/**
 * Uploads files to a page. Writing needs a MEMBER or above, and EDIT on the
 * page's root. The shared hook shows its own toasts and refreshes the list.
 */
export function useUploadPageAttachments(options?: Parameters<typeof useUploadAttachments>[0]) {
  const upload = useUploadAttachments(options);
  return {
    ...upload,
    mutate: (variables: { pageId: string; files: File[] }) =>
      upload.mutate({
        entityType: StorageEntityType.KALKAN_PAGE,
        entityId: variables.pageId,
        files: variables.files,
      }),
    mutateAsync: (variables: { pageId: string; files: File[] }) =>
      upload.mutateAsync({
        entityType: StorageEntityType.KALKAN_PAGE,
        entityId: variables.pageId,
        files: variables.files,
      }),
  };
}

/** Attaches a file dropped into the text of a page and answers with its link. */
export function useEditorFileUpload(pageId: string) {
  const t = useTranslations("pageForm");
  const { mutateAsync } = useUploadAttachments({
    // The editor shows its own message when an upload from its toolbar fails.
    suppressErrorToast: () => true,
  });

  return useCallback(
    async (file: File) => {
      const response = await mutateAsync({
        entityType: StorageEntityType.KALKAN_PAGE,
        entityId: pageId,
        files: [file],
      });
      const stored = response.data?.[0];
      if (!stored) {
        throw new Error(t("attachments.uploadMissing"));
      }
      return {
        url: stored.url,
        isImage: file.type.startsWith("image/"),
        filename: stored.fileName,
      };
    },
    [mutateAsync, pageId, t]
  );
}

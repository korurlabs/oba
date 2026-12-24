"use client";

import { useMemo } from "react";
import { useFormContext, type UseFormReturn } from "react-hook-form";
import { useTranslations } from "next-intl";
import { ObaForm, TextField } from "@oba/shared/features/form";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import { applyDocumentFieldErrors } from "@oba/shared/features/documents/components/apply-document-field-errors";
import { useCreateDocumentFolder, useRenameDocumentFolder } from "../hooks/use-document-folders";
import {
  createDocumentFolderFormSchema,
  DOCUMENT_FOLDER_LIMITS,
  type DocumentFolder,
  type DocumentFolderFormValues,
} from "../schemas";

export interface FolderFormDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The folder to rename; left out, the dialog creates a new folder under `parentId`. */
  folder?: DocumentFolder;
  /** The parent of a new folder, such as the open one; null creates it at the root. */
  parentId?: string | null;
}

/**
 * Names a new folder or renames one. The name is checked as the server
 * checks it; a name a sibling already has comes back from the server and
 * shows on the field. Closes once the server has stored the folder.
 */
export function FolderFormDialog({
  open,
  onOpenChange,
  folder,
  parentId = null,
}: FolderFormDialogProps) {
  const t = useTranslations("documents");
  const tForm = useTranslations("documents.folders.form");
  const schema = useMemo(() => createDocumentFolderFormSchema(tForm), [tForm]);
  const createFolder = useCreateDocumentFolder();
  const renameFolder = useRenameDocumentFolder();
  const isPending = createFolder.isPending || renameFolder.isPending;
  const mode = folder === undefined ? "create" : "rename";

  const handleSubmit = (
    values: DocumentFolderFormValues,
    form: UseFormReturn<DocumentFolderFormValues>
  ) => {
    const handlers = {
      onSuccess: () => onOpenChange(false),
      onError: (error: unknown) => applyDocumentFieldErrors(form, error, t),
    };
    if (folder === undefined) {
      createFolder.mutate({ name: values.name, parentId }, handlers);
    } else {
      renameFolder.mutate({ folderId: folder.id, data: { name: values.name } }, handlers);
    }
  };

  return (
    <Dialog open={open} onOpenChange={(next) => !isPending && onOpenChange(next)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{tForm(`${mode}Title`)}</DialogTitle>
          <DialogDescription>{tForm(`${mode}Description`)}</DialogDescription>
        </DialogHeader>
        {/* Mounted per open, so a reopened dialog starts from the stored name. */}
        {open && (
          <ObaForm
            schema={schema}
            defaultValues={{ name: folder?.name ?? "" }}
            onSubmit={handleSubmit}
            className="space-y-6"
          >
            <FolderNameField isPending={isPending} />
            <DialogFooter>
              <Button
                type="button"
                variant="outline"
                disabled={isPending}
                onClick={() => onOpenChange(false)}
              >
                {t("form.cancel")}
              </Button>
              <Button type="submit" disabled={isPending}>
                {isPending ? t("form.saving") : tForm(mode === "create" ? "create" : "save")}
              </Button>
            </DialogFooter>
          </ObaForm>
        )}
      </DialogContent>
    </Dialog>
  );
}

/** The name field, bound to the dialog's form. */
function FolderNameField({ isPending }: { isPending: boolean }) {
  const tForm = useTranslations("documents.folders.form");
  const { control } = useFormContext<DocumentFolderFormValues>();
  return (
    <TextField
      name="name"
      label={tForm("name")}
      control={control}
      required
      autoFocus
      autoComplete="off"
      maxLength={DOCUMENT_FOLDER_LIMITS.nameMax}
      disabled={isPending}
    />
  );
}

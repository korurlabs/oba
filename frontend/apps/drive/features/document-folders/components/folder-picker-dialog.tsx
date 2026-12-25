"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { Folder, FolderOpen } from "lucide-react";
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from "@oba/ui/sky/dialog";
import { Button } from "@oba/ui/sky/button";
import { LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { cn } from "@/lib/utils";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import {
  useAssignDocumentFolder,
  useDocumentFolders,
  useMoveDocumentFolder,
} from "../hooks/use-document-folders";
import { childrenOf, subtreeIdsOf } from "../lib/folder-tree";
import type { DocumentFolder } from "../schemas";

/** What the picker moves: a folder with everything in it, or one document. */
export type FolderPickerTarget =
  { kind: "folder"; folder: DocumentFolder } | { kind: "document"; document: DocumentListItem };

export interface FolderPickerDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  target: FolderPickerTarget;
}

type PickerEntry = { folder: DocumentFolder; depth: number };

/**
 * Every folder a target may move into, depth first and by name, with its
 * depth for the indent. The folders in `hidden` are left out with all below
 * them: a folder can not move into itself or its own subtree.
 */
function pickerEntries(folders: readonly DocumentFolder[], hidden: Set<string>): PickerEntry[] {
  const entries: PickerEntry[] = [];
  const visit = (parentId: string | null, depth: number) => {
    for (const folder of childrenOf(folders, parentId)) {
      if (hidden.has(folder.id)) continue;
      entries.push({ folder, depth });
      visit(folder.id, depth + 1);
    }
  };
  visit(null, 0);
  return entries;
}

/**
 * Picks the folder a folder or a document moves into, from the folder tree
 * under the library root. The place the target sits now is marked and can
 * not be confirmed, as that move would change nothing. Closes once the
 * server has stored the move; a refusal shows as a toast and keeps it open.
 */
export function FolderPickerDialog({ open, onOpenChange, target }: FolderPickerDialogProps) {
  const t = useTranslations("documents");
  const moveFolder = useMoveDocumentFolder();
  const assignFolder = useAssignDocumentFolder();
  const isPending = moveFolder.isPending || assignFolder.isPending;
  const isFolder = target.kind === "folder";
  const name = isFolder ? target.folder.name : target.document.title;

  const move = (folderId: string | null) => {
    const handlers = { onSuccess: () => onOpenChange(false) };
    if (isFolder) {
      moveFolder.mutate({ folderId: target.folder.id, data: { parentId: folderId } }, handlers);
    } else {
      assignFolder.mutate({ documentId: target.document.id, data: { folderId } }, handlers);
    }
  };

  return (
    <Dialog open={open} onOpenChange={(next) => !isPending && onOpenChange(next)}>
      <DialogContent className="sm:max-w-md">
        <DialogHeader>
          <DialogTitle>{t("folders.picker.title", { name })}</DialogTitle>
          <DialogDescription>
            {t(
              isFolder ? "folders.picker.folderDescription" : "folders.picker.documentDescription"
            )}
          </DialogDescription>
        </DialogHeader>
        {/* Mounted per open, so a reopened picker starts on the target's place. */}
        {open && (
          <FolderPickerBody
            target={target}
            isPending={isPending}
            onCancel={() => onOpenChange(false)}
            onMove={move}
          />
        )}
      </DialogContent>
    </Dialog>
  );
}

function FolderPickerBody({
  target,
  isPending,
  onCancel,
  onMove,
}: {
  target: FolderPickerTarget;
  isPending: boolean;
  onCancel: () => void;
  onMove: (folderId: string | null) => void;
}) {
  const t = useTranslations("documents");
  const tErrors = useTranslations("errors");
  const folders = useDocumentFolders();
  const currentId = target.kind === "folder" ? target.folder.parentId : target.document.folderId;
  const [selectedId, setSelectedId] = useState<string | null>(currentId);
  const list = folders.data?.data;

  if (folders.isError && list === undefined) {
    return (
      <LoadError
        title={t("folders.picker.loadError")}
        message={documentErrorText(folders.error, t, "errors.loadHint")}
        retryLabel={tErrors("tryAgain")}
        onRetry={() => void folders.refetch()}
      />
    );
  }
  if (list === undefined) return <TableLoading label={t("folders.picker.loading")} />;

  const hidden =
    target.kind === "folder" ? subtreeIdsOf(list, target.folder.id) : new Set<string>();
  const options = [
    { id: null, name: t("title"), depth: 0 },
    ...pickerEntries(list, hidden).map(({ folder, depth }) => ({
      id: folder.id,
      name: folder.name,
      depth: depth + 1,
    })),
  ];

  return (
    <>
      <div
        role="radiogroup"
        aria-label={t("folders.picker.label")}
        className="max-h-80 overflow-y-auto rounded-md border p-1"
      >
        {options.map((option) => {
          const selected = option.id === selectedId;
          const Icon = selected ? FolderOpen : Folder;
          return (
            <button
              key={option.id ?? "root"}
              type="button"
              role="radio"
              aria-checked={selected}
              disabled={isPending}
              onClick={() => setSelectedId(option.id)}
              style={{ paddingLeft: `${0.5 + option.depth * 1.25}rem` }}
              className={cn(
                "flex w-full items-center gap-2 rounded-sm py-1.5 pr-2 text-left text-sm",
                selected ? "bg-primary/10 text-foreground font-medium" : "hover:bg-muted"
              )}
            >
              <Icon className="text-primary size-4 shrink-0" aria-hidden="true" />
              <span className="min-w-0 truncate">{option.name}</span>
              {option.id === currentId && (
                <span className="text-muted-foreground ml-auto shrink-0 text-xs">
                  {t("folders.picker.current")}
                </span>
              )}
            </button>
          );
        })}
      </div>
      <DialogFooter>
        <Button type="button" variant="outline" disabled={isPending} onClick={onCancel}>
          {t("form.cancel")}
        </Button>
        <Button
          type="button"
          disabled={isPending || selectedId === currentId}
          onClick={() => onMove(selectedId)}
        >
          {isPending ? t("form.saving") : t("folders.picker.confirm")}
        </Button>
      </DialogFooter>
    </>
  );
}

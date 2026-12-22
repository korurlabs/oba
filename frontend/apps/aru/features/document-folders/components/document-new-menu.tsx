"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { ChevronDown, FilePlus, FolderPlus, Plus } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { FolderFormDialog } from "./folder-form-dialog";

export interface DocumentNewMenuProps {
  /** The open folder, where a new folder is created; null at the root. */
  folderId: string | null;
  /**
   * Opens the new document dialog, which files the document in the same
   * folder. Without it the menu offers only a new folder: a new document
   * belongs to a relation, which only members with Otak access can pick.
   */
  onNewDocument?: () => void;
}

/**
 * The library's one "+ New" menu: a new folder or, when the user can pick
 * its relation, a new document, both in the open folder, as a file library
 * offers them.
 */
export function DocumentNewMenu({ folderId, onNewDocument }: DocumentNewMenuProps) {
  const t = useTranslations("documents");
  const [folderOpen, setFolderOpen] = useState(false);

  // The dialog sits beside the menu, not inside it: the menu unmounts its
  // items when it closes, which would take an open dialog with it.
  return (
    <>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button>
            <Plus aria-hidden="true" />
            {t("folders.newMenu")}
            <ChevronDown aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem onSelect={() => setFolderOpen(true)}>
            <FolderPlus aria-hidden="true" />
            {t("folders.newFolder")}
          </DropdownMenuItem>
          {onNewDocument && (
            <DropdownMenuItem onSelect={onNewDocument}>
              <FilePlus aria-hidden="true" />
              {t("new")}
            </DropdownMenuItem>
          )}
        </DropdownMenuContent>
      </DropdownMenu>
      <FolderFormDialog open={folderOpen} onOpenChange={setFolderOpen} parentId={folderId} />
    </>
  );
}

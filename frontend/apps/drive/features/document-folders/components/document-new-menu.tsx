"use client";

import { useTranslations } from "next-intl";
import { ChevronDown, FilePlus, FolderPlus, Plus } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";

export interface DocumentNewMenuProps {
  /** Opens the new folder dialog. */
  onNewFolder: () => void;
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
export function DocumentNewMenu({ onNewFolder, onNewDocument }: DocumentNewMenuProps) {
  const t = useTranslations("documents");

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button>
          <Plus aria-hidden="true" />
          {t("folders.newMenu")}
          <ChevronDown aria-hidden="true" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        <DropdownMenuItem onSelect={onNewFolder}>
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
  );
}

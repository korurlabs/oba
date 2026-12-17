"use client";

import { useState, type SyntheticEvent } from "react";
import { useTranslations } from "next-intl";
import { FolderInput, MoreHorizontal, Pencil, Trash2 } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import type { DocumentFolder } from "../schemas";
import { FolderDeleteDialog } from "./folder-delete-dialog";
import { FolderFormDialog } from "./folder-form-dialog";
import { FolderPickerDialog } from "./folder-picker-dialog";

const stopAtActions = (event: SyntheticEvent) => event.stopPropagation();

/**
 * The menu of a folder row. React passes events from the menu and the
 * dialog, though portalled, up to the row, so they stop here: a click on
 * them must not open the folder, and a press on them must not drag it.
 */
export function FolderRowActions({ folder }: { folder: DocumentFolder }) {
  const t = useTranslations("documents");
  const [renameOpen, setRenameOpen] = useState(false);
  const [moveOpen, setMoveOpen] = useState(false);
  const [deleteOpen, setDeleteOpen] = useState(false);

  return (
    <div
      className="flex justify-end"
      onClick={stopAtActions}
      onPointerDown={stopAtActions}
      onMouseDown={stopAtActions}
      onTouchStart={stopAtActions}
    >
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={t("folders.actions.menu", { name: folder.name })}
          >
            <MoreHorizontal aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem onSelect={() => setRenameOpen(true)}>
            <Pencil aria-hidden="true" />
            {t("folders.actions.rename")}
          </DropdownMenuItem>
          <DropdownMenuItem onSelect={() => setMoveOpen(true)}>
            <FolderInput aria-hidden="true" />
            {t("folders.actions.move")}
          </DropdownMenuItem>
          <DropdownMenuItem variant="destructive" onSelect={() => setDeleteOpen(true)}>
            <Trash2 aria-hidden="true" />
            {t("folders.actions.delete")}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
      <FolderFormDialog open={renameOpen} onOpenChange={setRenameOpen} folder={folder} />
      <FolderPickerDialog
        open={moveOpen}
        onOpenChange={setMoveOpen}
        target={{ kind: "folder", folder }}
      />
      <FolderDeleteDialog open={deleteOpen} onOpenChange={setDeleteOpen} folder={folder} />
    </div>
  );
}

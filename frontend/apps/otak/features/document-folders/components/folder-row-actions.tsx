"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { MoreHorizontal, Pencil } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import type { DocumentFolder } from "../schemas";
import { FolderFormDialog } from "./folder-form-dialog";

/**
 * The menu of a folder row. React passes events from the menu and the
 * dialog, though portalled, up to the row, so they stop here: a click on
 * them must not open the folder.
 */
export function FolderRowActions({ folder }: { folder: DocumentFolder }) {
  const t = useTranslations("documents");
  const [renameOpen, setRenameOpen] = useState(false);

  return (
    <div className="flex justify-end" onClick={(event) => event.stopPropagation()}>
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
        </DropdownMenuContent>
      </DropdownMenu>
      <FolderFormDialog open={renameOpen} onOpenChange={setRenameOpen} folder={folder} />
    </div>
  );
}

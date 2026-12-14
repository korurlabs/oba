"use client";

import { useState } from "react";
import { useTranslations } from "next-intl";
import { FolderInput, MoreHorizontal } from "lucide-react";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import type { DocumentListItem } from "@/features/documents/schemas";
import { FolderPickerDialog } from "./folder-picker-dialog";

/**
 * The menu of a document row. Events from the menu and the portalled
 * dialog stop here, as a click on them must not open the document.
 */
export function DocumentRowActions({ document }: { document: DocumentListItem }) {
  const t = useTranslations("documents");
  const [moveOpen, setMoveOpen] = useState(false);

  return (
    <div className="flex justify-end" onClick={(event) => event.stopPropagation()}>
      <DropdownMenu>
        <DropdownMenuTrigger asChild>
          <Button
            variant="ghost"
            size="icon-sm"
            aria-label={t("folders.actions.menu", { name: document.title })}
          >
            <MoreHorizontal aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          <DropdownMenuItem onSelect={() => setMoveOpen(true)}>
            <FolderInput aria-hidden="true" />
            {t("folders.actions.moveToFolder")}
          </DropdownMenuItem>
        </DropdownMenuContent>
      </DropdownMenu>
      <FolderPickerDialog
        open={moveOpen}
        onOpenChange={setMoveOpen}
        target={{ kind: "document", document }}
      />
    </div>
  );
}

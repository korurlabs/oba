"use client";

import { useState, type SyntheticEvent } from "react";
import { useTranslations } from "next-intl";
import { FolderInput, Info, MoreHorizontal } from "lucide-react";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { isFileDocument, type DocumentListItem } from "@/features/documents/schemas";
import { FolderPickerDialog } from "./folder-picker-dialog";

const stopAtActions = (event: SyntheticEvent) => event.stopPropagation();

/**
 * The menu of a document row. Events from the menu and the portalled
 * dialog stop here, as a click on them must not open the document and a
 * press on them must not drag it. A stored file, whose click downloads it,
 * also offers its page here.
 */
export function DocumentRowActions({ document }: { document: DocumentListItem }) {
  const t = useTranslations("documents");
  const router = useRouter();
  const [moveOpen, setMoveOpen] = useState(false);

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
            aria-label={t("folders.actions.menu", { name: document.title })}
          >
            <MoreHorizontal aria-hidden="true" />
          </Button>
        </DropdownMenuTrigger>
        <DropdownMenuContent align="end">
          {isFileDocument(document) && (
            <DropdownMenuItem onSelect={() => router.push(`/documents/${document.id}`)}>
              <Info aria-hidden="true" />
              {t("folders.actions.openDetails")}
            </DropdownMenuItem>
          )}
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

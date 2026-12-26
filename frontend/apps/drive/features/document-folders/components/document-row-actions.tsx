"use client";

import { useState, type SyntheticEvent } from "react";
import { useTranslations } from "next-intl";
import { Download, FolderInput, Info, MoreHorizontal } from "lucide-react";
import { useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { useDownloadDocumentFile } from "@oba/shared/features/documents/hooks/use-documents";
import { isFileDocument, type DocumentListItem } from "@oba/shared/features/documents/schemas";
import { FolderPickerDialog } from "./folder-picker-dialog";

const stopAtActions = (event: SyntheticEvent) => event.stopPropagation();

/**
 * The menu of a document row. Events from the menu and the portalled
 * dialog stop here, as a click on them must not select or open the document and a
 * press on them must not drag it. A stored file, whose click opens it in the
 * office editor or downloads it, also offers its page and its download here.
 */
export function DocumentRowActions({ document }: { document: DocumentListItem }) {
  const t = useTranslations("documents");
  const router = useRouter();
  const downloadFile = useDownloadDocumentFile();
  const [moveOpen, setMoveOpen] = useState(false);

  return (
    <div
      className="flex justify-end"
      onClick={stopAtActions}
      onDoubleClick={stopAtActions}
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
          {isFileDocument(document) && (
            <DropdownMenuItem onSelect={() => void downloadFile(document.id)}>
              <Download aria-hidden="true" />
              {t("detail.downloadFile")}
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

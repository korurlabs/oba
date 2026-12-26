"use client";

import { useTranslations } from "next-intl";
import { Folder } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { FolderRowActions } from "@/features/document-folders/components/folder-row-actions";
import { folderContentsText } from "@/features/document-folders/lib/folder-contents";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import type { DocumentFolder } from "@/features/document-folders/schemas";
import { cn } from "@/lib/utils";
import type { DocumentLibraryRow } from "../lib/document-library-rows";
import { useLibraryDrag } from "./document-library-dnd";

type FolderRow = Extract<DocumentLibraryRow, { kind: "folder" }>;

/** The folders inside the open folder, as cards above its files. */
export function FolderCards({
  rows,
  folders,
}: {
  rows: readonly FolderRow[];
  folders: readonly DocumentFolder[];
}) {
  const t = useTranslations("sidebar");
  return (
    <ul
      aria-label={t("foldersSection")}
      className="grid grid-cols-1 gap-3 @lg:grid-cols-2 @3xl:grid-cols-3"
    >
      {rows.map((row) => (
        <FolderCard key={row.folder.id} row={row} folders={folders} />
      ))}
    </ul>
  );
}

function FolderCard({ row, folders }: { row: FolderRow; folders: readonly DocumentFolder[] }) {
  const t = useTranslations("documents");
  const { props, isDragging, isTarget } = useLibraryDrag(row, folders);
  const { folder } = row;

  return (
    <li
      {...props}
      className={cn(
        "bg-card hover:border-primary relative flex min-h-[50px] items-center gap-[11px] rounded-md border py-1.5 pr-1.5 pl-3",
        isDragging && "opacity-50",
        isTarget && "border-primary bg-tint ring-primary ring-1"
      )}
    >
      <span
        aria-hidden="true"
        className="bg-tint text-link grid size-[30px] shrink-0 place-items-center rounded-md"
      >
        <Folder className="size-4" strokeWidth={1.6} />
      </span>
      {/* The link covers the card, so the whole card opens the folder. */}
      <Link
        href={documentFolderHref(folder.id)}
        className="min-w-0 flex-1 text-[13.5px] leading-snug font-medium wrap-anywhere after:absolute after:inset-0 after:rounded-md"
      >
        {folder.name}
      </Link>
      <span className="text-muted-foreground max-w-1/2 text-right text-[12.5px] leading-snug tabular-nums">
        {folderContentsText(row.subfolderCount, folder.documentCount, t)}
      </span>
      <div className="relative z-10 -ml-1.5">
        <FolderRowActions folder={folder} />
      </div>
    </li>
  );
}

"use client";

import { useState, type ReactNode } from "react";
import { useTranslations } from "next-intl";
import { ChevronDown, Folder } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { panelRowClass } from "@/components/layout/panel-link";
import { cn } from "@/lib/utils";
import { useDocumentFolders } from "../hooks/use-document-folders";
import { useFolderDropTarget } from "../hooks/use-folder-drop-target";
import { ancestorsOf, childrenOf, documentFolderHref } from "../lib/folder-tree";
import type { DocumentFolder } from "../schemas";

/** Where the name of a folder below the top level starts, and how far each deeper level moves in. */
const CHILD_INDENT_PX = 46;
const LEVEL_INDENT_PX = 14;

/**
 * Every folder of the library as a tree of links, each with how many files
 * sit directly in it. The way down to the open folder is unfolded; the user
 * folds any other by its arrow. Names wrap, so they always show in full.
 */
export function FolderTreeNav({
  currentFolderId,
  onNavigate,
}: {
  /** The folder open in the library, or null while none is in view. */
  currentFolderId: string | null;
  onNavigate: () => void;
}) {
  const t = useTranslations("sidebar");
  const tErrors = useTranslations("errors");
  const folders = useDocumentFolders();
  // What the user folded or unfolded by hand; a folder not in here follows the open folder.
  const [toggled, setToggled] = useState<ReadonlyMap<string, boolean>>(new Map());
  const [shownFolderId, setShownFolderId] = useState(currentFolderId);
  const list = folders.data?.data;

  if (list === undefined || list.length === 0) {
    return (
      <div className="text-muted-foreground px-2.5 py-1 text-xs">
        <p role="status">
          {t(list ? "foldersEmpty" : folders.isError ? "foldersError" : "foldersLoading")}
        </p>
        {list === undefined && folders.isError && (
          <button
            type="button"
            disabled={folders.isFetching}
            onClick={() => void folders.refetch()}
            className="text-link mt-1 cursor-pointer hover:underline disabled:cursor-default disabled:opacity-50"
          >
            {tErrors("tryAgain")}
          </button>
        )}
      </div>
    );
  }

  const openPath = new Set(
    currentFolderId === null
      ? []
      : [currentFolderId, ...ancestorsOf(list, currentFolderId).map((folder) => folder.id)]
  );
  // Opening a folder shows it, also inside one that was folded by hand; it can be folded again after.
  if (currentFolderId !== shownFolderId) {
    setShownFolderId(currentFolderId);
    setToggled(new Map([...toggled].filter(([id, open]) => open || !openPath.has(id))));
  }
  const isOpen = (id: string) => toggled.get(id) ?? openPath.has(id);

  return (
    <FolderLevel
      folders={list}
      parentId={null}
      depth={0}
      currentFolderId={currentFolderId}
      isOpen={isOpen}
      onToggle={(id) => setToggled((current) => new Map(current).set(id, !isOpen(id)))}
      onNavigate={onNavigate}
    />
  );
}

interface FolderLevelProps {
  folders: readonly DocumentFolder[];
  parentId: string | null;
  depth: number;
  currentFolderId: string | null;
  isOpen: (folderId: string) => boolean;
  onToggle: (folderId: string) => void;
  onNavigate: () => void;
}

/** The folders directly below one parent, each followed by its own level while it is unfolded. */
function FolderLevel(props: FolderLevelProps) {
  const { folders, parentId, depth, currentFolderId, isOpen, onToggle, onNavigate } = props;
  const t = useTranslations("sidebar");
  const isTop = depth === 0;

  return (
    <ul className="flex flex-col gap-px">
      {childrenOf(folders, parentId).map((folder) => {
        const hasChildren = folders.some((item) => item.parentId === folder.id);
        const open = hasChildren && isOpen(folder.id);
        const active = folder.id === currentFolderId;
        const indent = isTop ? 24 : CHILD_INDENT_PX + (depth - 1) * LEVEL_INDENT_PX;
        return (
          <li key={folder.id} className="flex flex-col gap-px">
            <FolderDropRow folder={folder} folders={folders}>
              <Link
                href={documentFolderHref(folder.id)}
                aria-current={active ? "page" : undefined}
                onClick={onNavigate}
                style={{ paddingLeft: indent }}
                className={cn(
                  panelRowClass(active),
                  "gap-1.5 py-1 pr-2.5",
                  isTop ? "min-h-[34px] text-[13.5px]" : "min-h-8 text-[13px]"
                )}
              >
                {isTop && (
                  <Folder
                    className="text-link size-[15px] shrink-0"
                    strokeWidth={1.6}
                    aria-hidden="true"
                  />
                )}
                <span className="min-w-0 flex-1 break-words">{folder.name}</span>
                {folder.documentCount > 0 && (
                  <span className="text-muted-foreground shrink-0 text-xs font-normal tabular-nums">
                    {folder.documentCount}
                  </span>
                )}
              </Link>
              {hasChildren && (
                <button
                  type="button"
                  aria-expanded={open}
                  aria-label={t("showSubfolders", { name: folder.name })}
                  onClick={() => onToggle(folder.id)}
                  style={{ left: indent - 22 }}
                  className="text-muted-foreground hover:text-foreground absolute top-1.5 z-10 grid size-[22px] cursor-pointer place-items-center rounded-sm"
                >
                  <ChevronDown
                    className={cn("size-3", !open && "-rotate-90")}
                    strokeWidth={2}
                    aria-hidden="true"
                  />
                </button>
              )}
            </FolderDropRow>
            {open && <FolderLevel {...props} parentId={folder.id} depth={depth + 1} />}
          </li>
        );
      })}
    </ul>
  );
}

/** A folder of the tree as a place to drop a dragged folder or document, marked while it would land. */
function FolderDropRow({
  folder,
  folders,
  children,
}: {
  folder: DocumentFolder;
  folders: readonly DocumentFolder[];
  children: ReactNode;
}) {
  const { setNodeRef, isTarget } = useFolderDropTarget(`tree:${folder.id}`, folder.id, folders);
  return (
    <div
      ref={setNodeRef}
      className={cn("relative rounded-md", isTarget && "bg-tint ring-primary ring-2")}
    >
      {children}
    </div>
  );
}

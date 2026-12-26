"use client";

import { createContext, useContext, useMemo, useRef, useState, type ReactNode } from "react";
import { FolderFormDialog } from "@/features/document-folders/components/folder-form-dialog";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { usePathname, useRouter } from "@oba/shared/libs/i18n/navigation";
import { useDocumentFilterParams } from "../hooks/use-document-filter-params";
import { useUploadDocumentFiles } from "../hooks/use-upload-document-files";
import { documentCreateHref, templateChoiceHref } from "../lib/document-create-link";

const LIBRARY_PATH = "/documents";

export interface LibraryActions {
  /** The folder open in the library, where new things go; null at the root and on other pages. */
  folderId: string | null;
  /** The upload under way or just finished, one for the whole app. */
  upload: ReturnType<typeof useUploadDocumentFiles>;
  /** Opens the file picker and uploads into the open folder. */
  pickFiles: () => void;
  /** Uploads the given files into the open folder. */
  uploadFiles: (files: File[]) => void;
  openNewFolder: () => void;
  /**
   * The page of a new document in the open folder, and the templates to start
   * one from. Null for a member without Otak access: a new document belongs to
   * a relation, which only they can pick.
   */
  newDocument: { href: string; templatesHref: string } | null;
}

const LibraryActionsContext = createContext<LibraryActions | null>(null);

/** The library's create actions; only inside `LibraryActionsProvider`. */
export function useLibraryActions(): LibraryActions {
  const actions = useContext(LibraryActionsContext);
  if (!actions) throw new Error("useLibraryActions needs a LibraryActionsProvider above it");
  return actions;
}

/**
 * Holds what the left panel and the library page both start: an upload, a new
 * folder and a new document, all into the folder that is open. It sits above
 * the pages, so an upload keeps its progress while the user moves on, and the
 * folder dialog outlives the menu that opens it.
 */
export function LibraryActionsProvider({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const [filters] = useDocumentFilterParams();
  const inLibrary = pathname === LIBRARY_PATH;
  const folderId = inLibrary && filters.view === null ? filters.folder : null;
  const relationId = inLibrary ? filters.relation : null;
  const canPickRelation = useCanReadRelations();
  const upload = useUploadDocumentFiles();
  const input = useRef<HTMLInputElement>(null);
  const [folderOpen, setFolderOpen] = useState(false);

  const actions = useMemo(
    (): LibraryActions => ({
      folderId,
      upload,
      pickFiles: () => input.current?.click(),
      uploadFiles: (files) => void upload.start(files, folderId),
      openNewFolder: () => setFolderOpen(true),
      newDocument: canPickRelation
        ? {
            href: documentCreateHref({ folder: folderId, relation: relationId }),
            templatesHref: templateChoiceHref({ folder: folderId, relation: relationId }),
          }
        : null,
    }),
    [folderId, relationId, upload, canPickRelation]
  );

  return (
    <LibraryActionsContext.Provider value={actions}>
      {children}
      <input
        ref={input}
        type="file"
        multiple
        hidden
        aria-hidden="true"
        tabIndex={-1}
        onChange={(event) => {
          const files = Array.from(event.target.files ?? []);
          // Cleared, so picking the same file again starts a new upload.
          event.target.value = "";
          if (files.length === 0) return;
          actions.uploadFiles(files);
          // From another page the files land at the root, so the user is taken to them.
          if (!inLibrary) router.push(LIBRARY_PATH);
        }}
      />
      <FolderFormDialog open={folderOpen} onOpenChange={setFolderOpen} parentId={folderId} />
    </LibraryActionsContext.Provider>
  );
}

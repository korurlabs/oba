"use client";

import type { ReactNode } from "react";
import { Clock, File, FilePlus, FolderPlus, LayoutTemplate, Plus, Upload } from "lucide-react";
import { useTranslations } from "next-intl";
import { Link, usePathname } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "@oba/ui/sky/dropdown-menu";
import { Sheet, SheetContent, SheetDescription, SheetHeader, SheetTitle } from "@oba/ui/sky/sheet";
import { useSidebar } from "@oba/ui/sky/sidebar";
import { FolderTreeNav } from "@/features/document-folders/components/folder-tree-nav";
import { useDocumentFolders } from "@/features/document-folders/hooks/use-document-folders";
import { useLibraryActions } from "@/features/documents/components/library-actions";
import { useDocumentFilterParams } from "@/features/documents/hooks/use-document-filter-params";
import { PanelLink } from "./panel-link";

const NEW_ITEM_CLASS = "h-[34px] gap-2.5 px-2.5 text-[13.5px]";

/**
 * The fixed left panel of every Drive page: "New", the ways into the library,
 * the templates and the folder tree. On a narrow window it is a sheet that the
 * top bar's toggle opens, and that closes once a link is followed.
 */
export function LibraryPanel() {
  const t = useTranslations("sidebar");
  const { isMobile, openMobile, setOpenMobile } = useSidebar();

  if (isMobile) {
    return (
      <Sheet open={openMobile} onOpenChange={setOpenMobile}>
        <SheetContent
          side="left"
          showCloseButton={false}
          className="bg-panel w-[264px] gap-0 sm:max-w-none"
        >
          <SheetHeader className="sr-only">
            <SheetTitle>{t("navigation")}</SheetTitle>
            <SheetDescription>{t("navigationHint")}</SheetDescription>
          </SheetHeader>
          <PanelContent onNavigate={() => setOpenMobile(false)} />
        </SheetContent>
      </Sheet>
    );
  }
  return (
    <div className="bg-panel flex w-[232px] shrink-0 flex-col border-r max-[767px]:hidden">
      <PanelContent onNavigate={() => undefined} />
    </div>
  );
}

function PanelContent({ onNavigate }: { onNavigate: () => void }) {
  const t = useTranslations("sidebar");
  const pathname = usePathname();
  const [filters] = useDocumentFilterParams();
  const inLibrary = pathname === "/documents";
  const isRecent = inLibrary && filters.view === "recent";
  const folderId = inLibrary && !isRecent ? filters.folder : null;

  return (
    <>
      <div className="px-3 pt-4">
        <NewMenu onChoose={onNavigate} />
      </div>
      <nav
        aria-label={t("navigation")}
        className="flex min-h-0 flex-1 flex-col gap-[22px] overflow-y-auto px-3 pt-4 pb-5"
      >
        <div className="flex flex-col gap-px">
          <PanelLink
            href="/documents"
            icon={<File aria-hidden="true" />}
            active={inLibrary && !isRecent && folderId === null}
            onNavigate={onNavigate}
          >
            {t("myFiles")}
          </PanelLink>
          <PanelLink
            href="/documents?view=recent"
            icon={<Clock aria-hidden="true" />}
            active={isRecent}
            onNavigate={onNavigate}
          >
            {t("recent")}
          </PanelLink>
        </div>
        <PanelSection label={t("templatesSection")}>
          <PanelLink
            href="/templates"
            icon={<LayoutTemplate aria-hidden="true" />}
            active={pathname === "/templates"}
            onNavigate={onNavigate}
          >
            {t("gallery")}
          </PanelLink>
        </PanelSection>
        <PanelSection label={t("foldersSection")}>
          <FolderTreeNav currentFolderId={folderId} onNavigate={onNavigate} />
        </PanelSection>
      </nav>
    </>
  );
}

function PanelSection({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div role="group" aria-label={label} className="flex flex-col gap-px">
      <span aria-hidden="true" className="text-muted-foreground px-2.5 pb-1.5 text-xs font-medium">
        {label}
      </span>
      {children}
    </div>
  );
}

/** What can be created, all in the open folder. */
function NewMenu({ onChoose }: { onChoose: () => void }) {
  const t = useTranslations("documents");
  const { folderId, upload, pickFiles, openNewFolder, newDocument } = useLibraryActions();
  const folders = useDocumentFolders().data?.data;
  // The open folder was deleted since its link was made, so nothing can go into it.
  const folderMissing =
    folderId !== null && folders !== undefined && !folders.some(({ id }) => id === folderId);
  const choose = (action: () => void) => () => {
    onChoose();
    action();
  };

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button className="h-9 w-full gap-[7px] text-[13px] font-semibold">
          <Plus className="size-[15px]" aria-hidden="true" />
          {t("folders.newMenu")}
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent
        align="start"
        sideOffset={6}
        className="w-[210px] rounded-lg p-1.5 focus-visible:ring-0 focus-visible:ring-offset-0"
      >
        <DropdownMenuItem
          className={NEW_ITEM_CLASS}
          disabled={folderMissing}
          onSelect={choose(openNewFolder)}
        >
          <FolderPlus aria-hidden="true" />
          {t("folders.newFolderItem")}
        </DropdownMenuItem>
        <DropdownMenuItem
          className={NEW_ITEM_CLASS}
          disabled={upload.isUploading || folderMissing}
          onSelect={choose(pickFiles)}
        >
          <Upload aria-hidden="true" />
          {t("upload.pick")}
        </DropdownMenuItem>
        {newDocument && (
          <>
            <DropdownMenuSeparator className="mx-1 my-1.5" />
            <DropdownMenuItem
              asChild
              className={NEW_ITEM_CLASS}
              disabled={folderMissing}
              onSelect={onChoose}
            >
              <Link href={newDocument.href}>
                <FilePlus aria-hidden="true" />
                {t("new")}
              </Link>
            </DropdownMenuItem>
          </>
        )}
      </DropdownMenuContent>
    </DropdownMenu>
  );
}

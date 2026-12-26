"use client";

import type { ReactNode } from "react";
import { useTranslations } from "next-intl";
import { FilePlus, FolderPlus, LayoutGrid, List, Upload } from "lucide-react";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { SearchInput } from "@oba/ui/sky/search-input";
import { useSearchClearLabel } from "@/components/list-labels";
import { cn } from "@/lib/utils";
import type { LibraryLayout } from "../hooks/use-library-layout";
import { useLibraryActions } from "./library-actions";

/** A command of the bar below the title: an icon in the link colour and its name, without a box. */
export const COMMAND_CLASS =
  "text-body [&_svg]:text-link flex h-[34px] shrink-0 items-center gap-[7px] rounded-md border-0 bg-transparent px-2.5 text-[13px] font-normal whitespace-nowrap shadow-none [&_svg]:size-[15px] [&_svg]:shrink-0 [&_svg]:stroke-[1.6]";

/**
 * The top of the library: where the list stands, its search, and below them
 * what the user can do here. `view` holds what changes how the list is shown,
 * at the end of the bar.
 */
export function LibraryHeader({
  trail,
  title,
  searchName,
  search,
  onSearchChange,
  canAdd,
  view,
}: {
  trail: ReactNode;
  title: string;
  /** What the search covers, named in its field. */
  searchName: string;
  search: string | null;
  onSearchChange: (search: string | null) => void;
  /** Whether there is a folder to put new things into. */
  canAdd: boolean;
  view: ReactNode;
}) {
  const t = useTranslations("documents");
  const clearLabel = useSearchClearLabel();
  const { upload, pickFiles, openNewFolder, newDocument } = useLibraryActions();

  return (
    <div className="bg-card shrink-0 border-b px-4 pt-3.5 pb-1.5 sm:px-6">
      <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2">
        <div className="flex min-h-[46px] min-w-0 flex-col justify-center gap-px">
          {trail}
          <h1 className="text-[21px] leading-tight wrap-anywhere">{title}</h1>
        </div>
        <SearchInput
          value={search}
          label={t("filters.searchLabel")}
          clearLabel={clearLabel}
          placeholder={t("filters.searchPlaceholder", { name: searchName })}
          onSearchChange={(value) => onSearchChange(value ?? null)}
          className="[&_input]:bg-field w-full sm:w-60 [&_input]:h-[34px] [&_input]:text-[13px]"
        />
      </div>
      <div
        role="group"
        aria-label={t("commands")}
        className="-mx-2.5 mt-1.5 flex flex-wrap items-center"
      >
        {canAdd && (
          <>
            <Command
              icon={<Upload aria-hidden="true" />}
              disabled={upload.isUploading}
              onClick={pickFiles}
            >
              {t("upload.button")}
            </Command>
            <Command icon={<FolderPlus aria-hidden="true" />} onClick={openNewFolder}>
              {t("folders.newFolder")}
            </Command>
            {newDocument && (
              <Link
                href={newDocument.templatesHref}
                className={cn(COMMAND_CLASS, "hover:bg-accent")}
              >
                <FilePlus aria-hidden="true" />
                {t("newFromTemplate")}
              </Link>
            )}
          </>
        )}
        <div className="ml-auto flex items-center">{view}</div>
      </div>
    </div>
  );
}

/** Switches the files between a list and a grid; its name says what a press shows. */
export function LayoutToggle({
  layout,
  onChange,
}: {
  layout: LibraryLayout;
  onChange: (layout: LibraryLayout) => void;
}) {
  const t = useTranslations("documents");
  const isGrid = layout === "grid";
  return (
    <Command
      icon={isGrid ? <List aria-hidden="true" /> : <LayoutGrid aria-hidden="true" />}
      onClick={() => onChange(isGrid ? "list" : "grid")}
    >
      {t(isGrid ? "showAsList" : "showAsGrid")}
    </Command>
  );
}

function Command({
  icon,
  disabled = false,
  onClick,
  children,
}: {
  icon: ReactNode;
  disabled?: boolean;
  onClick: () => void;
  children: ReactNode;
}) {
  return (
    <button
      type="button"
      disabled={disabled}
      onClick={onClick}
      className={cn(COMMAND_CLASS, "hover:bg-accent cursor-pointer disabled:opacity-50")}
    >
      {icon}
      {children}
    </button>
  );
}

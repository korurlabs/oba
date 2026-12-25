"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, ArrowLeft, Upload } from "lucide-react";
import { isApiError } from "@oba/shared/api/axios";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { EmptyState, ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { TablePagination } from "@oba/ui/sky/table-pagination";
import { cn } from "@/lib/utils";
import { useFilterPopoverLabels } from "@/components/list-labels";
import {
  DocumentLanguageSchema,
  DOCUMENT_TYPES,
  DocumentTypeSchema,
} from "@oba/shared/features/document-templates/schemas";
import { FolderBreadcrumb } from "@/features/document-folders/components/folder-breadcrumb";
import { useDocumentFolders } from "@/features/document-folders/hooks/use-document-folders";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { relationErrorText } from "@/features/relations/lib/relation-error";
import { useExistingPage } from "@/hooks/use-existing-page";
import { useDocumentFilterParams } from "../hooks/use-document-filter-params";
import {
  useDocuments,
  useDownloadDocumentFile,
} from "@oba/shared/features/documents/hooks/use-documents";
import { useLegalEntities } from "@oba/shared/features/documents/hooks/use-legal-entities";
import { useLibraryLayout } from "../hooks/use-library-layout";
import { useRelationOptions } from "../hooks/use-relation-options";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { documentPageHref } from "../lib/document-file";
import { hasActiveDocumentFilter, toDocumentQuery } from "../lib/document-filters";
import { buildDocumentLibraryRows } from "../lib/document-library-rows";
import type { DocumentListItem } from "@oba/shared/features/documents/schemas";
import { DocumentDropZone } from "./document-drop-zone";
import { DocumentDetailsPanel } from "./document-details-panel";
import { DocumentGrid } from "./document-grid";
import { DocumentTable } from "./document-table";
import { FolderCards } from "./folder-cards";
import { useLibraryActions } from "./library-actions";
import { COMMAND_CLASS, LayoutToggle, LibraryHeader } from "./library-header";

/** Every filter cleared; the list goes back to its first page. */
const CLEARED_FILTERS = {
  search: null,
  relation: null,
  legalEntity: null,
  language: null,
  type: null,
  page: 1,
};

/** The filters of the popover cleared; the search stays and the list goes back to its first page. */
const CLEARED_POPOVER_FILTERS = {
  relation: null,
  legalEntity: null,
  language: null,
  type: null,
  page: 1,
};

/**
 * The organization's document library, one folder at a time: the folders in
 * the open folder as cards, then its files last changed first, in groups by
 * period. The folder, a search on the title, filters on relation, legal
 * entity, language and type, and paging live in the URL. A folder opens in
 * place, with the way back above its name. A click on a file selects it and
 * shows its details; a double click opens a Word or Excel file in the office
 * editor and downloads any other stored file. Files from the
 * computer upload into the open folder, picked or dropped on the list. Every
 * member with Drive access opens, uploads and edits documents; the server
 * checks access to the owning relation. Relations belong to Otak, so the
 * relation filter and a new document of a relation appear only for members
 * with Otak access too.
 */
export function DocumentsView() {
  const t = useTranslations("documents");
  const tTemplates = useTranslations("documentTemplates");
  const tRelations = useTranslations("relations");
  const tApps = useTranslations("apps");
  const tErrors = useTranslations("errors");
  const router = useRouter();
  const filterLabels = useFilterPopoverLabels();
  const [filters, setFilters] = useDocumentFilterParams();
  const query = useMemo(() => toDocumentQuery(filters), [filters]);
  const documents = useDocuments(query);
  const folders = useDocumentFolders();
  const legalEntities = useLegalEntities();
  const canPickRelation = useCanReadRelations();
  const isRecent = filters.view === "recent";
  const relations = useRelationOptions(filters.relation);
  const [layout, setLayout] = useLibraryLayout();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const downloadFile = useDownloadDocumentFile();
  const { folderId, upload, uploadFiles, pickFiles } = useLibraryActions();

  const typeOptions = useMemo(
    () =>
      // A document is never a signature, which only the templates know.
      DOCUMENT_TYPES.map((value) => ({ value, label: tTemplates(`types.${value}`) })),
    [tTemplates]
  );
  const languageOptions = useMemo(
    () =>
      DocumentLanguageSchema.options.map((value) => ({
        value,
        label: tTemplates(`languages.${value}`),
      })),
    [tTemplates]
  );
  const legalEntityOptions = useMemo(() => {
    const options = (legalEntities.data?.data ?? []).map((entity) => ({
      value: entity.id,
      label: entity.shortName,
    }));
    // A legal entity from a shared URL stays selectable until the list has loaded.
    if (filters.legalEntity && !options.some((option) => option.value === filters.legalEntity)) {
      options.unshift({ value: filters.legalEntity, label: t("filters.legalEntityUnknown") });
    }
    return options;
  }, [legalEntities.data?.data, filters.legalEntity, t]);

  const relationCategory: FilterCategory = {
    key: "relation",
    label: t("filters.relationLabel"),
    mode: "single",
    value: filters.relation,
    onChange: (relation) => void setFilters({ relation, page: 1 }),
    options: relations.options,
    onSearchChange: relations.onSearchChange,
    isLoading: relations.isLoading,
    error:
      relations.error === null
        ? null
        : relationErrorText(relations.error, tRelations, "errors.loadHint"),
    searchPlaceholder: t("form.relationSearchPlaceholder"),
  };

  const filterCategories: FilterCategory[] = [
    ...(canPickRelation ? [relationCategory] : []),
    {
      key: "legalEntity",
      label: t("filters.legalEntityLabel"),
      mode: "single",
      value: filters.legalEntity,
      onChange: (legalEntity) => void setFilters({ legalEntity, page: 1 }),
      options: legalEntityOptions,
      isLoading: legalEntities.isPending && legalEntities.fetchStatus !== "idle",
      error: legalEntities.isError ? t("filters.legalEntitiesLoadError") : null,
    },
    {
      key: "type",
      label: t("filters.typeLabel"),
      mode: "single",
      value: filters.type,
      onChange: (value) => {
        const type = DocumentTypeSchema.safeParse(value);
        void setFilters({ type: type.success ? type.data : null, page: 1 });
      },
      options: typeOptions,
    },
    {
      key: "language",
      label: t("filters.languageLabel"),
      mode: "single",
      value: filters.language,
      onChange: (value) => {
        const language = DocumentLanguageSchema.safeParse(value);
        void setFilters({ language: language.success ? language.data : null, page: 1 });
      },
      options: languageOptions,
    },
  ];

  const folderList = folders.data?.data;
  const rows = useMemo(
    () => buildDocumentLibraryRows(folderList ?? [], documents.data?.data ?? [], filters),
    [folderList, documents.data?.data, filters]
  );
  const folderRows = rows.filter((row) => row.kind === "folder");
  const files = rows.flatMap((row) => (row.kind === "document" ? [row.document] : []));
  // A file that left the list, such as one moved away, takes its details with it.
  const selected = files.find((document) => document.id === selectedId);
  const Files = layout === "grid" ? DocumentGrid : DocumentTable;
  const pagination = documents.data?.pagination;
  const isPastEnd = useExistingPage(filters.page, documents, setFilters);
  const isFiltered = hasActiveDocumentFilter(filters);
  const currentFolder = folderList?.find((folder) => folder.id === filters.folder);
  // A folder of another organization, or one deleted since the link was made.
  const folderMissing =
    !isRecent &&
    filters.folder !== null &&
    ((folderList !== undefined && currentFolder === undefined) ||
      isApiError(documents.error, "DOC_NOT_003"));
  const listError =
    documents.isError && documents.data === undefined
      ? documents.error
      : folders.isError && folderList === undefined
        ? folders.error
        : null;

  const openDocument = (document: DocumentListItem) => {
    const href = documentPageHref(document);
    if (href === null) void downloadFile(document.id);
    else router.push(href);
  };

  const title = isRecent ? t("recentTitle") : (currentFolder?.name ?? t("title"));
  const canAdd = !folderMissing && !isRecent;

  return (
    <div className="flex min-h-0 flex-1">
      <div className="flex min-w-0 flex-1 flex-col">
        <LibraryHeader
          trail={
            filters.folder !== null &&
            !isRecent && (
              <FolderBreadcrumb folders={folderList ?? []} folderId={filters.folder} aboveTitle />
            )
          }
          title={title}
          searchName={isRecent ? tApps("drive.name") : title}
          search={filters.search}
          onSearchChange={(search) => void setFilters({ search, page: 1 })}
          canAdd={canAdd}
          view={
            <>
              <FilterPopover
                categories={filterCategories}
                onClear={() => void setFilters(CLEARED_POPOVER_FILTERS)}
                labels={filterLabels}
                // The bar names each command, so the trigger shows the name it otherwise only reads out.
                className={cn(COMMAND_CLASS, "[&>.sr-only]:not-sr-only")}
              />
              <LayoutToggle layout={layout} onChange={setLayout} />
            </>
          }
        />
        {/* The view stays mounted between folders, so without a key the next one opens part-way down. */}
        <div
          key={isRecent ? "recent" : (filters.folder ?? "root")}
          className="min-h-0 flex-1 overflow-auto"
        >
          <DocumentDropZone
            disabled={upload.isUploading || !canAdd}
            targetName={title}
            onFiles={uploadFiles}
          >
            {folderMissing ? (
              <EmptyState
                title={t("folders.notFoundTitle")}
                description={t("folders.notFoundDescription")}
                action={
                  <Button asChild variant="outline">
                    <Link href={documentFolderHref(null)}>
                      <ArrowLeft aria-hidden="true" />
                      {t("folders.backToRoot")}
                    </Link>
                  </Button>
                }
              />
            ) : listError !== null ? (
              <LoadError
                title={t("loadError")}
                message={documentErrorText(listError, t, "errors.loadHint")}
                retryLabel={tErrors("tryAgain")}
                onRetry={() => {
                  if (documents.isError) void documents.refetch();
                  if (folders.isError) void folders.refetch();
                }}
              />
            ) : documents.data === undefined ||
              folderList === undefined ||
              // Without rows of its own yet, so not known to be empty.
              (rows.length === 0 && (isPastEnd || documents.isPlaceholderData)) ? (
              <TableLoading label={t("loading")} />
            ) : rows.length === 0 ? (
              <ListEmptyState
                filtered={isFiltered}
                onClearFilters={() => void setFilters(CLEARED_FILTERS)}
                create={
                  canAdd && (
                    <Button disabled={upload.isUploading} onClick={pickFiles}>
                      <Upload aria-hidden="true" />
                      {t("upload.pick")}
                    </Button>
                  )
                }
                labels={{
                  emptyTitle: folderId === null ? t("empty") : t("folders.empty"),
                  emptyDescription: folderId === null ? t("emptyHint") : t("folders.emptyHint"),
                  filteredTitle: t("emptyFiltered"),
                  filteredDescription: t("emptyFilteredHint"),
                  clearFilters: t("filters.clear"),
                }}
              />
            ) : (
              <>
                {(documents.isError || folders.isError) && (
                  <p className="text-warning-text flex items-start gap-2 text-sm" role="status">
                    <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
                    {t("reloadError")}
                  </p>
                )}
                {folderRows.length > 0 && <FolderCards rows={folderRows} folders={folderList} />}
                {files.length > 0 && (
                  <Files
                    documents={files}
                    isFetching={documents.isFetching && documents.isPlaceholderData}
                    selectedId={selected?.id ?? null}
                    onSelect={(document) => setSelectedId(document.id)}
                    onOpen={openDocument}
                  />
                )}
                {pagination && pagination.totalPages > 1 && (
                  <TablePagination
                    page={pagination.currentPage}
                    totalPages={pagination.totalPages}
                    onPageChange={(page) => void setFilters({ page })}
                    label={t("pagination.label")}
                    previousLabel={t("pagination.previous")}
                    nextLabel={t("pagination.next")}
                    summary={t("pagination.summary", {
                      page: pagination.currentPage,
                      pages: pagination.totalPages,
                      total: pagination.totalElements,
                    })}
                  />
                )}
              </>
            )}
          </DocumentDropZone>
        </div>
      </div>
      {selected && (
        <DocumentDetailsPanel
          document={selected}
          folders={folderList ?? []}
          onClose={() => setSelectedId(null)}
        />
      )}
    </div>
  );
}

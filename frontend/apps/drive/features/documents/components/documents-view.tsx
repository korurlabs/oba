"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, ArrowLeft } from "lucide-react";
import { isApiError } from "@oba/shared/api/axios";
import { SearchInput } from "@oba/ui/sky/search-input";
import { Link, useRouter } from "@oba/shared/libs/i18n/navigation";
import { Button } from "@oba/ui/sky/button";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListToolbar } from "@oba/ui/sky/list-toolbar";
import { EmptyState, ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { TablePagination } from "@oba/ui/sky/table-pagination";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { DataTable } from "@/components/data-table";
import { useFilterPopoverLabels, useSearchClearLabel } from "@/components/list-labels";
import {
  DocumentLanguageSchema,
  DOCUMENT_TYPES,
  DocumentTypeSchema,
} from "@oba/shared/features/document-templates/schemas";
import { DocumentNewMenu } from "@/features/document-folders/components/document-new-menu";
import { FolderBreadcrumb } from "@/features/document-folders/components/folder-breadcrumb";
import { useDocumentFolders } from "@/features/document-folders/hooks/use-document-folders";
import { documentFolderHref } from "@/features/document-folders/lib/folder-tree";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { relationErrorText } from "@/features/relations/lib/relation-error";
import { useDocumentColumns } from "../hooks/use-document-columns";
import { useDocumentFilterParams } from "../hooks/use-document-filter-params";
import {
  useDocuments,
  useDownloadDocumentFile,
} from "@oba/shared/features/documents/hooks/use-documents";
import { useLegalEntities } from "@oba/shared/features/documents/hooks/use-legal-entities";
import { useRelationOptions } from "../hooks/use-relation-options";
import { useUploadDocumentFiles } from "../hooks/use-upload-document-files";
import { documentErrorText } from "@oba/shared/features/documents/lib/document-error";
import { isEditableInOffice } from "../lib/document-file";
import { hasActiveDocumentFilter, toDocumentQuery } from "../lib/document-filters";
import {
  buildDocumentLibraryRows,
  documentLibraryRowId,
  type DocumentLibraryRow,
} from "../lib/document-library-rows";
import { isFileDocument } from "@oba/shared/features/documents/schemas";
import { DocumentCreateDialog } from "./document-create-dialog";
import { DocumentLibraryDnd, DraggableLibraryRow } from "./document-library-dnd";
import { DocumentDropZone } from "./document-drop-zone";
import { DocumentUploadButton } from "./document-upload-button";
import { DocumentUploadProgress } from "./document-upload-progress";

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
 * The organization's document library, one folder at a time as a file
 * library shows it: the open folder's subfolders, then its documents last
 * changed first. The folder, a search on the title, filters on relation,
 * legal entity, language and type, and paging live in the URL. A folder opens
 * in place, with the way back above its name. A click opens a Word or Excel
 * file in the office editor and downloads any other stored file, instead of
 * opening its page. Files from the computer upload into the
 * open folder, picked or dropped on the list. A row dragged onto a folder
 * row or a step of the way back moves there. Every member with Drive access
 * opens, uploads and edits documents; the server checks access to the owning
 * relation. Relations belong to Otak, so the relation filter and the new
 * document of a relation appear only for members with Otak access too.
 */
export function DocumentsView() {
  const t = useTranslations("documents");
  const searchClearLabel = useSearchClearLabel();
  const tTemplates = useTranslations("documentTemplates");
  const tRelations = useTranslations("relations");
  const tErrors = useTranslations("errors");
  const router = useRouter();
  const filterLabels = useFilterPopoverLabels();
  const [filters, setFilters] = useDocumentFilterParams();
  const query = useMemo(() => toDocumentQuery(filters), [filters]);
  const documents = useDocuments(query);
  const folders = useDocumentFolders();
  const legalEntities = useLegalEntities();
  const canPickRelation = useCanReadRelations();
  const relations = useRelationOptions(filters.relation);
  const [createOpen, setCreateOpen] = useState(false);
  const downloadFile = useDownloadDocumentFile();
  const upload = useUploadDocumentFiles();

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
  const columns = useDocumentColumns();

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
    (): DocumentLibraryRow[] =>
      buildDocumentLibraryRows(folderList ?? [], documents.data?.data ?? [], filters),
    [folderList, documents.data?.data, filters]
  );
  const pagination = documents.data?.pagination;
  const isFiltered = hasActiveDocumentFilter(filters);
  const currentFolder = folderList?.find((folder) => folder.id === filters.folder);
  // A folder of another organization, or one deleted since the link was made.
  const folderMissing =
    filters.folder !== null &&
    ((folderList !== undefined && currentFolder === undefined) ||
      isApiError(documents.error, "DOC_NOT_003"));
  const listError =
    documents.isError && documents.data === undefined
      ? documents.error
      : folders.isError && folderList === undefined
        ? folders.error
        : null;

  const openFolder = (folderId: string) =>
    // Pushed, so the browser's back button returns to the folder before.
    void setFilters({ folder: folderId, page: 1, search: null }, { history: "push" });

  const newMenu = (
    <DocumentNewMenu
      folderId={filters.folder}
      onNewDocument={canPickRelation ? () => setCreateOpen(true) : undefined}
    />
  );
  const uploadFiles = (files: File[]) => void upload.start(files, filters.folder);

  return (
    <DocumentLibraryDnd folders={folderList ?? []}>
      <div className="flex flex-col gap-6">
        {filters.folder !== null && (
          <FolderBreadcrumb folders={folderList ?? []} folderId={filters.folder} droppable />
        )}
        <PageHeading
          title={currentFolder?.name ?? t("title")}
          description={filters.folder === null ? t("subtitle") : undefined}
        />

        <ListToolbar
          search={
            <SearchInput
              value={filters.search}
              label={t("filters.searchLabel")}
              clearLabel={searchClearLabel}
              placeholder={t("filters.searchPlaceholder")}
              onSearchChange={(search) => void setFilters({ search: search ?? null, page: 1 })}
            />
          }
          filters={
            <FilterPopover
              categories={filterCategories}
              onClear={() => void setFilters(CLEARED_POPOVER_FILTERS)}
              labels={filterLabels}
            />
          }
          actions={
            <DocumentUploadButton
              disabled={upload.isUploading || folderMissing}
              onFiles={uploadFiles}
            />
          }
          create={newMenu}
        />

        <DocumentUploadProgress
          items={upload.items}
          isUploading={upload.isUploading}
          onClose={upload.clear}
        />

        <DocumentDropZone
          disabled={upload.isUploading || folderMissing}
          targetName={currentFolder?.name ?? t("title")}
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
          ) : documents.data === undefined || folderList === undefined ? (
            <TableLoading label={t("loading")} />
          ) : rows.length === 0 ? (
            <ListEmptyState
              filtered={isFiltered}
              onClearFilters={() => void setFilters(CLEARED_FILTERS)}
              create={newMenu}
              labels={{
                emptyTitle: filters.folder === null ? t("empty") : t("folders.empty"),
                emptyDescription: filters.folder === null ? t("emptyHint") : t("folders.emptyHint"),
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
              <DataTable<DocumentLibraryRow>
                label={t("tableLabel")}
                columns={columns}
                data={rows}
                isFetching={documents.isFetching && documents.isPlaceholderData}
                getRowId={documentLibraryRowId}
                renderRow={(row, props) => (
                  <DraggableLibraryRow row={row} folders={folderList} props={props} />
                )}
                onRowClick={(row) =>
                  row.kind === "folder"
                    ? openFolder(row.folder.id)
                    : isEditableInOffice(row.document)
                      ? router.push(`/documents/${row.document.id}/edit`)
                      : isFileDocument(row.document)
                        ? void downloadFile(row.document.id)
                        : router.push(`/documents/${row.document.id}`)
                }
              />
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

        {canPickRelation && (
          <DocumentCreateDialog
            open={createOpen}
            onOpenChange={setCreateOpen}
            relationId={filters.relation}
            folderId={filters.folder}
          />
        )}
      </div>
    </DocumentLibraryDnd>
  );
}

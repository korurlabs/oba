"use client";

import { useMemo, useState } from "react";
import { useTranslations } from "next-intl";
import { AlertTriangle, Plus } from "lucide-react";
import { SearchInput } from "@oba/ui/sky/search-input";
import { Button } from "@oba/ui/sky/button";
import { FilterPopover, type FilterCategory } from "@oba/ui/sky/filter-popover";
import { ListEmptyState, LoadError, TableLoading } from "@oba/ui/sky/page-states";
import { TablePagination } from "@oba/ui/sky/table-pagination";
import { ConfirmDialog } from "@oba/ui/sky/confirm-dialog";
import { useFilterPopoverLabels, useSearchClearLabel } from "@/components/list-labels";
import { useLegalEntities } from "@oba/shared/features/documents/hooks/use-legal-entities";
import { COMMAND_CLASS } from "@/features/documents/components/library-header";
import { documentCreateHref } from "@/features/documents/lib/document-create-link";
import { useCanReadRelations } from "@/features/relations/hooks/use-can-read-relations";
import { cn } from "@/lib/utils";
import { useExistingPage } from "@/hooks/use-existing-page";
import { useIsOrganizationAdmin } from "@/hooks/use-is-organization-admin";
import { useDocumentTemplateFilterParams } from "../hooks/use-document-template-filter-params";
import {
  useDeleteDocumentTemplate,
  useDocumentTemplates,
} from "@oba/shared/features/document-templates/hooks/use-document-templates";
import { documentTemplateErrorText } from "@oba/shared/features/document-templates/lib/document-template-error";
import {
  hasActiveDocumentTemplateFilter,
  toDocumentTemplateCountQuery,
  toDocumentTemplateQuery,
} from "../lib/document-template-filters";
import {
  DocumentLanguageSchema,
  isSignatureType,
  type DocumentTemplateListItem,
} from "@oba/shared/features/document-templates/schemas";
import { DocumentTemplateFormDialog } from "./document-template-form-dialog";
import { DocumentTemplatePreviewDialog } from "./document-template-preview-dialog";
import { TemplateCard } from "./template-card";
import { TemplateDetailsPanel } from "./template-details-panel";
import { TemplateTypeTabs } from "./template-type-tabs";

/** Every filter cleared; the list goes back to its first page. */
const CLEARED_FILTERS = { search: null, type: null, language: null, legalEntity: null, page: 1 };

/** The filters of the popover cleared; the search and the type stay and the list goes back to its first page. */
const CLEARED_POPOVER_FILTERS = { language: null, legalEntity: null, page: 1 };

/**
 * The organization's document templates as cards by name. The type in the
 * tabs, a search on name, language and legal entity filters and paging live
 * in the URL. The legal entity filter keeps that legal entity's own templates
 * and those every legal entity may use. A click on a card selects it and shows
 * its details. A member who can pick a relation starts a document from a
 * template, in the folder the user came from; an admin also creates, edits and
 * deletes templates, as the server refuses a member's writes.
 */
export function DocumentTemplatesView() {
  const t = useTranslations("documentTemplates");
  const searchClearLabel = useSearchClearLabel();
  const tErrors = useTranslations("errors");
  const isAdmin = useIsOrganizationAdmin();
  const filterLabels = useFilterPopoverLabels();
  const legalEntities = useLegalEntities();
  const [filters, setFilters] = useDocumentTemplateFilterParams();
  const query = useMemo(() => toDocumentTemplateQuery(filters), [filters]);
  const templates = useDocumentTemplates(query);
  const countQuery = useMemo(() => toDocumentTemplateCountQuery(filters), [filters]);
  const counted = useDocumentTemplates(countQuery).data;
  const canPickRelation = useCanReadRelations();
  const deleteTemplate = useDeleteDocumentTemplate();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [formOpen, setFormOpen] = useState(false);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [previewId, setPreviewId] = useState<string | null>(null);
  const [deleting, setDeleting] = useState<DocumentTemplateListItem | null>(null);

  const openForm = (templateId: string | null) => {
    setEditingId(templateId);
    setFormOpen(true);
  };
  // The server makes no document from a signature.
  const createHrefOf = (template: DocumentTemplateListItem) =>
    canPickRelation && !isSignatureType(template.type)
      ? documentCreateHref({
          template: template.id,
          folder: filters.folder,
          relation: filters.relation,
        })
      : null;

  const languageOptions = useMemo(
    () =>
      DocumentLanguageSchema.options.map((value) => ({ value, label: t(`languages.${value}`) })),
    [t]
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

  const filterCategories: FilterCategory[] = [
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
  ];

  const rows = useMemo(
    (): DocumentTemplateListItem[] => templates.data?.data ?? [],
    [templates.data?.data]
  );
  // A template that left the list, such as a deleted one, takes its details with it.
  const selected = rows.find((template) => template.id === selectedId);
  const pagination = templates.data?.pagination;
  const isPastEnd = useExistingPage(filters.page, templates, setFilters);
  const isFiltered = hasActiveDocumentTemplateFilter(filters);

  return (
    <div className="flex min-h-0 flex-1">
      <div className="flex min-w-0 flex-1 flex-col">
        <div className="bg-card shrink-0 border-b px-4 pt-3.5 sm:px-6">
          <div className="flex min-h-[42px] flex-wrap items-center gap-x-3 gap-y-2">
            <h1 className="mr-auto text-[21px] leading-tight">{t("title")}</h1>
            <SearchInput
              value={filters.search}
              label={t("filters.searchLabel")}
              clearLabel={searchClearLabel}
              placeholder={t("filters.searchPlaceholder")}
              onSearchChange={(search) => void setFilters({ search: search ?? null, page: 1 })}
              className="[&_input]:bg-field w-full sm:w-60 [&_input]:h-[34px] [&_input]:text-[13px]"
            />
            {isAdmin && (
              <Button
                variant="outline"
                className="h-9 px-3.5 text-[13px]"
                onClick={() => openForm(null)}
              >
                {t("new")}
              </Button>
            )}
          </div>
          <div className="-mx-2.5 mt-1.5 flex items-center gap-2 max-[767px]:flex-wrap">
            <TemplateTypeTabs
              templates={
                counted?.pagination && counted.pagination.totalPages <= 1
                  ? (counted.data ?? [])
                  : null
              }
              type={filters.type}
              onChange={(type) => void setFilters({ type, page: 1 })}
            />
            <FilterPopover
              categories={filterCategories}
              onClear={() => void setFilters(CLEARED_POPOVER_FILTERS)}
              labels={filterLabels}
              // Named beside the tabs, where an icon alone would not say what it narrows.
              className={cn(COMMAND_CLASS, "ml-auto [&>.sr-only]:not-sr-only")}
            />
          </div>
        </div>
        <div className="flex min-h-0 flex-1 flex-col gap-4 overflow-auto px-4 py-4 sm:px-6">
          {templates.isError && templates.data === undefined ? (
            <LoadError
              title={t("loadError")}
              message={documentTemplateErrorText(templates.error, t, "errors.loadHint")}
              retryLabel={tErrors("tryAgain")}
              onRetry={() => void templates.refetch()}
            />
          ) : templates.data === undefined ||
            // Without cards of its own yet, so not known to be empty.
            (rows.length === 0 && (isPastEnd || templates.isPlaceholderData)) ? (
            <TableLoading label={t("loading")} />
          ) : rows.length === 0 ? (
            <ListEmptyState
              filtered={isFiltered}
              onClearFilters={() => void setFilters(CLEARED_FILTERS)}
              create={
                isAdmin && (
                  <Button onClick={() => openForm(null)}>
                    <Plus aria-hidden="true" />
                    {t("new")}
                  </Button>
                )
              }
              labels={{
                emptyTitle: t("empty"),
                emptyDescription: isAdmin ? t("emptyHint") : t("emptyHintMember"),
                filteredTitle: t("emptyFiltered"),
                filteredDescription: t("emptyFilteredHint"),
                clearFilters: t("filters.clear"),
              }}
            />
          ) : (
            <>
              {templates.isError && (
                <p className="text-warning-text flex items-start gap-2 text-sm" role="status">
                  <AlertTriangle className="mt-0.5 size-4 shrink-0" aria-hidden="true" />
                  {t("reloadError")}
                </p>
              )}
              <div className="@container">
                <ul
                  aria-label={t("title")}
                  aria-busy={templates.isFetching && templates.isPlaceholderData}
                  className="grid grid-cols-1 gap-3.5 aria-busy:opacity-60 @md:grid-cols-2 @3xl:grid-cols-3"
                >
                  {rows.map((template) => (
                    <li key={template.id} className="grid">
                      <TemplateCard
                        template={template}
                        selected={template.id === selected?.id}
                        createHref={createHrefOf(template)}
                        onSelect={() => setSelectedId(template.id)}
                      />
                    </li>
                  ))}
                </ul>
              </div>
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
        </div>
      </div>
      {selected && (
        <TemplateDetailsPanel
          key={selected.id}
          template={selected}
          createHref={createHrefOf(selected)}
          onPreview={() => setPreviewId(selected.id)}
          onEdit={isAdmin ? () => openForm(selected.id) : null}
          onDelete={isAdmin ? () => setDeleting(selected) : null}
          onClose={() => setSelectedId(null)}
        />
      )}
      <DocumentTemplatePreviewDialog
        templateId={previewId}
        onOpenChange={(open) => !open && setPreviewId(null)}
      />
      {isAdmin && (
        <>
          <DocumentTemplateFormDialog
            templateId={editingId}
            open={formOpen}
            onOpenChange={setFormOpen}
          />
          <ConfirmDialog
            open={deleting !== null}
            onOpenChange={(open) => !open && setDeleting(null)}
            title={t("deleteTitle")}
            description={t("deleteConfirm", { name: deleting?.name ?? "" })}
            confirmLabel={t("deleteAction")}
            cancelLabel={t("form.cancel")}
            destructive
            onConfirm={async () => {
              if (deleting) await deleteTemplate.mutateAsync(deleting.id);
            }}
            describeError={(error) => documentTemplateErrorText(error, t, "toast.deleteError")}
          />
        </>
      )}
    </div>
  );
}

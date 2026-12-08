"use client";

import {
  useCallback,
  useId,
  useMemo,
  useState,
  type Dispatch,
  type ReactNode,
  type SetStateAction,
} from "react";
import { useTranslations } from "next-intl";
import { ArrowLeft, Info, ListChecks, Plus, X } from "lucide-react";
import { SenseySearchInput } from "@oba/shared/components/sensey-search-input";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { ViewToggle } from "@/components/layout/view-toggle";
import { Button } from "@/components/ui/button";
import { InlineAlert } from "@/components/ui/inline-alert";
import { PageHeader } from "@/components/ui/page-header";
import { isOrganizationAdmin } from "@/features/updates/lib/organization-admin";
import { cn } from "@/lib/utils";
import { useControls, useSetControlOutcome, useSetControlStatus } from "../hooks/use-controls";
import {
  CONTROL_VIEWS,
  UNCATEGORIZED,
  useControlFilterParams,
  type ControlCategoryFilter,
  type ControlView,
} from "../hooks/use-control-filter-params";
import {
  CONTROL_CATEGORIES,
  type ControlListResponse,
  type ControlCategory,
  type ControlOutcome,
  type ControlStatus,
} from "../schemas";
import { ControlCard, ControlCardSkeleton } from "./control-card";
import { ControlDeleteDialog } from "./control-delete-dialog";
import { ControlDialog } from "./control-dialog";
import { ControlFilterPanel } from "./control-filter-panel";
import { ControlKanban } from "./control-kanban";
import { ControlTable } from "./control-table";
import { COMPLIANCE_ROUTES } from "../lib/compliance-routes";
import { ComplianceLoadError } from "./compliance-load-error";

/**
 * The controls of one category (`NONE` for those without one) whose key or
 * name holds the search text, ignoring case; a missing filter keeps every
 * control. `key` keeps the one control with exactly that key (case ignored,
 * as the server compares keys), so a link to KCTL-1 does not also open
 * KCTL-10 to KCTL-19, which a partial search would.
 */
export function filterControls(
  controls: ControlListResponse[],
  {
    category,
    search,
    key,
  }: { category?: ControlCategoryFilter | null; search?: string | null; key?: string | null }
): ControlListResponse[] {
  const needle = search?.trim().toLocaleLowerCase() ?? "";
  const exactKey = key?.trim().toLocaleUpperCase() ?? "";
  return controls.filter(
    (control) =>
      (exactKey === "" || control.key.toLocaleUpperCase() === exactKey) &&
      (!category || (control.category ?? UNCATEGORIZED) === category) &&
      (needle === "" ||
        control.key.toLocaleLowerCase().includes(needle) ||
        control.name.toLocaleLowerCase().includes(needle))
  );
}

/** The controls of one category, or of no category when `category` is null. */
export interface ControlGroup {
  category: ControlCategory | null;
  controls: ControlListResponse[];
}

/**
 * One group per category that has controls, in the category's declared order
 * and with uncategorized controls last, each keeping the server's order.
 */
export function groupControlsByCategory(controls: ControlListResponse[]): ControlGroup[] {
  const order: (ControlCategory | null)[] = [...CONTROL_CATEGORIES, null];
  return order.flatMap((category) => {
    const groupControls = controls.filter((control) => (control.category ?? null) === category);
    return groupControls.length > 0 ? [{ category, controls: groupControls }] : [];
  });
}

/**
 * Marks a control as saving until `save` settles, so its card's selects stay
 * disabled for exactly that save. A mutation reports only its latest call,
 * which would release an earlier row while its save still runs, so every save
 * is tracked by its own control id.
 */
export function trackControlSave(
  setSavingControlIds: Dispatch<SetStateAction<ReadonlySet<string>>>,
  controlId: string,
  save: Promise<unknown>
): void {
  setSavingControlIds((current) => new Set(current).add(controlId));
  void save
    .then(
      () => undefined,
      () => {
        // rule-10-no-op -- reason: the mutation's onError already toasts the
        // server's message; this handler only keeps the rejection from going
        // unhandled, so the row is released either way.
      }
    )
    .finally(() =>
      setSavingControlIds((current) => {
        const next = new Set(current);
        next.delete(controlId);
        return next;
      })
    );
}

interface ControlGroupsProps {
  groups: ControlGroup[];
  isLoading: boolean;
  emptyMessage: ReactNode;
  renderControl: (control: ControlListResponse) => ReactNode;
}

/** One section per category: its heading, then a card per control. */
function ControlGroups({ groups, isLoading, emptyMessage, renderControl }: ControlGroupsProps) {
  if (isLoading) {
    return (
      <div className="flex flex-col gap-3" aria-busy="true">
        <ControlCardSkeleton />
        <ControlCardSkeleton />
        <ControlCardSkeleton />
      </div>
    );
  }
  if (groups.length === 0) return <>{emptyMessage}</>;
  return (
    <div className="flex flex-col gap-8">
      {groups.map((group) => (
        <ControlGroupSection
          key={group.category ?? "NONE"}
          group={group}
          renderControl={renderControl}
        />
      ))}
    </div>
  );
}

function ControlGroupSection({
  group,
  renderControl,
}: {
  group: ControlGroup;
  renderControl: (control: ControlListResponse) => ReactNode;
}) {
  const t = useTranslations("compliance");
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="flex min-w-0 flex-col gap-3">
      <h2 id={headingId} className="kazan-grid-heading">
        {t(`categories.${group.category ?? "NONE"}`)}
      </h2>
      <div className="flex flex-col gap-3">{group.controls.map(renderControl)}</div>
    </section>
  );
}

interface ControlViewsProps {
  view: ControlView;
  groups: ControlGroup[];
  /** The filtered controls in the server's order, for the board. */
  controls: ControlListResponse[];
  isLoading: boolean;
  canManage: boolean;
  savingControlIds: ReadonlySet<string>;
  emptyMessage: ReactNode;
  onEdit: (control: ControlListResponse) => void;
  onDelete: (control: ControlListResponse) => void;
  onOutcomeChange: (control: ControlListResponse, outcome: ControlOutcome) => void;
  onStatusChange: (control: ControlListResponse, status: ControlStatus) => Promise<unknown>;
}

/** The controls in the chosen view; with no control to show, every view shows the same empty state. */
function ControlViews({
  view,
  groups,
  controls,
  isLoading,
  canManage,
  savingControlIds,
  emptyMessage,
  onEdit,
  onDelete,
  onOutcomeChange,
  onStatusChange,
}: ControlViewsProps) {
  if (!isLoading && controls.length === 0) return <>{emptyMessage}</>;
  if (view === "list") {
    return (
      <ControlTable
        groups={groups}
        isLoading={isLoading}
        canManage={canManage}
        savingControlIds={savingControlIds}
        onEdit={onEdit}
        onDelete={onDelete}
        onOutcomeChange={onOutcomeChange}
        onStatusChange={onStatusChange}
      />
    );
  }
  if (view === "kanban") {
    return (
      <ControlKanban
        controls={controls}
        isLoading={isLoading}
        canManage={canManage}
        savingControlIds={savingControlIds}
        onStatusChange={onStatusChange}
      />
    );
  }
  return (
    <ControlGroups
      groups={groups}
      isLoading={isLoading}
      emptyMessage={emptyMessage}
      renderControl={(control) => (
        <ControlCard
          key={control.id}
          control={control}
          canManage={canManage}
          isSaving={savingControlIds.has(control.id)}
          onEdit={onEdit}
          onDelete={onDelete}
          onOutcomeChange={onOutcomeChange}
          onStatusChange={onStatusChange}
        />
      )}
    />
  );
}

/**
 * The organization's controls in one of three views: a card each or a table row
 * each, grouped by category under a heading each in the server's order (sort
 * order, name) within a category, or a board with a column per status. The
 * filters narrow every view alike. Every member may read the controls; only an
 * OWNER or ADMIN of the default organization gets the add, edit, delete and
 * outcome and status selects and may move a card on the board, which the
 * server enforces as well.
 */
export function ControlList() {
  const t = useTranslations("compliance");
  const tErrors = useTranslations("errors");
  const { data: meResponse } = useGetMe();
  const me = meResponse?.data;
  const canManage = isOrganizationAdmin(me, me?.defaultOrganizationId);

  const [filters, setFilters] = useControlFilterParams();
  const status = filters.status ?? undefined;
  const { category, search, key, view } = filters;
  const isNarrowed = Boolean(status || category || search || key);
  const { data: controlsResponse, isPending, isError, isFetching, refetch } = useControls(status);
  const controls = useMemo(
    (): ControlListResponse[] => controlsResponse?.data ?? [],
    [controlsResponse?.data]
  );

  const visibleControls = useMemo(
    () => filterControls(controls, { category, search, key }),
    [controls, category, search, key]
  );
  const groups = useMemo(() => groupControlsByCategory(visibleControls), [visibleControls]);

  const setOutcome = useSetControlOutcome();
  const setStatus = useSetControlStatus();
  const [savingControlIds, setSavingControlIds] = useState<ReadonlySet<string>>(() => new Set());
  const trackSave = useCallback(
    (controlId: string, save: Promise<unknown>) =>
      trackControlSave(setSavingControlIds, controlId, save),
    []
  );

  const [isDialogOpen, setIsDialogOpen] = useState(false);
  const [isDeleteOpen, setIsDeleteOpen] = useState(false);
  // Kept after a dialog closes, so its closing animation still shows the
  // control it was opened for.
  const [editingControl, setEditingControl] = useState<ControlListResponse | undefined>(undefined);
  const [deletingControl, setDeletingControl] = useState<ControlListResponse | undefined>(
    undefined
  );

  const handleAdd = useCallback(() => {
    setEditingControl(undefined);
    setIsDialogOpen(true);
  }, []);
  const handleEdit = useCallback((control: ControlListResponse) => {
    setEditingControl(control);
    setIsDialogOpen(true);
  }, []);
  const handleDelete = useCallback((control: ControlListResponse) => {
    setDeletingControl(control);
    setIsDeleteOpen(true);
  }, []);
  const { mutateAsync: saveOutcome } = setOutcome;
  const { mutateAsync: saveStatus } = setStatus;
  const handleOutcomeChange = useCallback(
    (control: ControlListResponse, outcome: ControlOutcome) =>
      trackSave(control.id, saveOutcome({ controlId: control.id, outcome })),
    [trackSave, saveOutcome]
  );
  const handleStatusChange = useCallback(
    (control: ControlListResponse, nextStatus: ControlStatus) => {
      const save = saveStatus({ controlId: control.id, status: nextStatus });
      trackSave(control.id, save);
      return save;
    },
    [trackSave, saveStatus]
  );

  const handleViewChange = (next: ControlView) => {
    void setFilters({ view: next });
  };
  const handleSearchChange = (value: string | undefined) => {
    void setFilters({ search: value ?? null });
  };
  // Bumped to empty the search box at once; its typed text is held inside it
  // until the debounce runs, so a cleared URL value alone would not reset it.
  const [searchResetSignal, setSearchResetSignal] = useState(0);
  const handleClearFilters = () => {
    setSearchResetSignal((current) => current + 1);
    void setFilters({ status: null, category: null, search: null, key: null });
  };

  const emptyMessage = (
    <div className="border-border flex flex-col items-center gap-2 border border-dashed px-4 py-12 text-center">
      <span
        aria-hidden
        className="border-primary/40 text-primary mb-2 flex size-12 items-center justify-center border border-dashed"
      >
        <ListChecks className="size-6" />
      </span>
      <span className="text-foreground text-sm font-semibold">
        {isNarrowed ? t("controls.emptyFiltered") : t("controls.empty")}
      </span>
      {isNarrowed ? (
        <Button variant="outline" size="sm" className="mt-2" onClick={handleClearFilters}>
          {t("controls.filter.clear")}
        </Button>
      ) : (
        canManage && (
          <span className="text-muted-foreground text-sm">{t("controls.emptyDescription")}</span>
        )
      )}
    </div>
  );

  // The board needs every column side by side, so it takes the full width
  // up to the sidebar; cards and rows read best at the compact width.
  return (
    <div
      className={cn(
        "flex w-full flex-col gap-6 px-4 py-6 sm:px-6 sm:py-8",
        view !== "kanban" && "mx-auto max-w-6xl"
      )}
    >
      <Button variant="ghost" size="sm" className="-ml-2 gap-1.5 self-start" asChild>
        <Link href={COMPLIANCE_ROUTES.score}>
          <ArrowLeft className="h-4 w-4" aria-hidden="true" />
          {t("controls.back")}
        </Link>
      </Button>

      <PageHeader title={t("controls.title")} description={t("controls.subtitle")}>
        {/* Its own row under the heading, search first as on the ticket lists. */}
        <div className="flex w-full flex-wrap items-center gap-2">
          <SenseySearchInput
            value={search}
            onSearchChange={handleSearchChange}
            placeholder={t("controls.filter.search")}
            resetSignal={searchResetSignal}
            className="w-full sm:w-56"
          />
          {/* A linked control opens the list narrowed to its key; the chip shows why and lifts it. */}
          {key && (
            <Button
              variant="outline"
              size="sm"
              className="gap-1.5 font-mono"
              onClick={() => void setFilters({ key: null })}
              aria-label={t("controls.filter.clearKey", { key })}
              title={t("controls.filter.clearKey", { key })}
            >
              {key}
              <X className="h-3.5 w-3.5" aria-hidden="true" />
            </Button>
          )}
          <div className="hidden flex-1 sm:block" />
          <div className="ml-auto flex items-center gap-2">
            <ViewToggle<ControlView>
              view={view}
              onViewChange={handleViewChange}
              modes={CONTROL_VIEWS}
            />
            <ControlFilterPanel />
            {canManage && (
              <Button size="sm" className="shrink-0" onClick={handleAdd}>
                <Plus className="h-4 w-4" />
                {t("controls.add")}
              </Button>
            )}
          </div>
        </div>
      </PageHeader>

      {!canManage && (
        <InlineAlert
          variant="info"
          icon={<Info aria-hidden="true" />}
          description={t("controls.readOnly")}
        />
      )}

      {isError ? (
        <ComplianceLoadError
          message={tErrors("somethingWentWrong")}
          isRetrying={isFetching}
          onRetry={() => void refetch()}
        />
      ) : (
        <ControlViews
          view={view}
          groups={groups}
          controls={visibleControls}
          isLoading={isPending}
          canManage={canManage}
          savingControlIds={savingControlIds}
          emptyMessage={emptyMessage}
          onEdit={handleEdit}
          onDelete={handleDelete}
          onOutcomeChange={handleOutcomeChange}
          onStatusChange={handleStatusChange}
        />
      )}

      {/* A member opens a control read-only, to see its fields and covering policies. */}
      <ControlDialog
        control={editingControl}
        open={isDialogOpen}
        onOpenChange={setIsDialogOpen}
        readOnly={!canManage}
      />
      {canManage && (
        <ControlDeleteDialog
          control={deletingControl}
          open={isDeleteOpen}
          onOpenChange={setIsDeleteOpen}
        />
      )}
    </div>
  );
}

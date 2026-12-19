"use client";

import { Badge } from "@oba/ui/sky/badge";
import { useCallback, useMemo } from "react";
import { useTranslations } from "next-intl";
import {
  DndContext,
  DragOverlay,
  KeyboardSensor,
  PointerSensor,
  useSensor,
  useSensors,
  type DragEndEvent,
  type DragStartEvent,
} from "@dnd-kit/core";
import {
  SortableContext,
  sortableKeyboardCoordinates,
  useSortable,
  verticalListSortingStrategy,
} from "@dnd-kit/sortable";
import { CSS } from "@dnd-kit/utilities";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { cn } from "@/lib/utils";
import { CARD_SURFACE_CLASS } from "@/lib/card-surface";
import {
  KanbanColumnHeader,
  KanbanColumnHeaderSkeleton,
  KanbanEmptyColumn,
} from "@/features/tickets/components/kanban-column";
import {
  DroppableColumn,
  KANBAN_DRAG_ACTIVATION_DISTANCE,
  KANBAN_DROP_ANIMATION,
  kanbanCollisionDetection,
  useDropHandoff,
  type DropSlotResolver,
} from "@/features/tickets/lib/kanban-config";
import {
  CONTROL_STATUSES,
  ControlStatusSchema,
  type ControlListResponse,
  type ControlStatus,
} from "../schemas";
import { controlHref } from "../lib/compliance-routes";
import { ControlOutcomeChip } from "./control-outcome-chip";
import { ControlRequirementChips } from "./control-requirement-chips";

/**
 * The column a drop lands in: the column itself, the column of the card it
 * was dropped on, or null when it was dropped outside every column.
 */
export function resolveDropStatus(
  overId: string,
  overContainerId: unknown,
  controls: ControlListResponse[]
): ControlStatus | null {
  const column = ControlStatusSchema.safeParse(overId);
  if (column.success) return column.data;
  const container = ControlStatusSchema.safeParse(overContainerId);
  if (container.success) return container.data;
  return controls.find((control) => control.id === overId)?.status ?? null;
}

interface ControlKanbanCardProps {
  control: ControlListResponse;
  /** False for a reader who may not change the status, and while this control's save runs. */
  canDrag: boolean;
  isOverlay?: boolean;
}

/**
 * A control on the board, compact: key, category, name, weight and outcome, on the
 * surface and blue hover edge of Kazan's ticket card. A card that can move is
 * picked up with the pointer or, from keyboard focus, with Space or Enter and
 * moved with the arrow keys. The name links to the control's page, and the
 * Annex A requirements it meets show as chips.
 */
function ControlKanbanCard({ control, canDrag, isOverlay = false }: ControlKanbanCardProps) {
  const t = useTranslations("compliance");
  const { attributes, listeners, setNodeRef, transform, transition, isDragging } = useSortable({
    id: control.id,
    disabled: !canDrag || isOverlay,
  });

  // The sortable transition moves the cards around the gap; on the dragged
  // card itself it would fight the transform dnd-kit writes every frame.
  const style = {
    transform: CSS.Transform.toString(transform),
    transition: isDragging ? undefined : (transition ?? undefined),
    willChange: transform ? "transform" : undefined,
  };

  return (
    <div
      ref={isOverlay ? undefined : setNodeRef}
      style={isOverlay ? undefined : style}
      {...(canDrag && !isOverlay ? { ...attributes, ...listeners } : {})}
      className={cn(
        CARD_SURFACE_CLASS,
        "relative flex flex-col gap-3 p-[14px]",
        "transition-[border-color,box-shadow,opacity] duration-150 ease-in-out",
        "hover:border-primary/50 focus-visible:ring-ring outline-none focus-visible:ring-2",
        canDrag && "cursor-grab active:cursor-grabbing",
        isDragging && "opacity-50 shadow-xl"
      )}
    >
      <div className="flex min-w-0 items-center justify-between gap-2">
        <span className="text-foreground shrink-0 font-mono text-xs font-semibold tracking-[0.08em]">
          {control.key}
        </span>
        <span className="text-muted-foreground truncate text-xs font-medium">
          {t(`categories.${control.category ?? "NONE"}`)}
        </span>
      </div>
      <h4 className="text-foreground line-clamp-3 text-sm leading-snug font-medium break-words">
        {isOverlay ? (
          control.name
        ) : (
          <Link
            href={controlHref(control.key)}
            className="hover:text-primary underline-offset-2 hover:underline"
          >
            {control.name}
          </Link>
        )}
      </h4>
      <ControlRequirementChips controlId={control.id} />
      <div className="flex items-center justify-between gap-2">
        <ControlOutcomeChip outcome={control.outcome} />
        <Badge
          variant="muted"
          className="min-w-5 px-1 tabular-nums"
          title={t("controls.columns.weight")}
          aria-label={`${t("controls.columns.weight")}: ${control.weight}`}
        >
          {control.weight}
        </Badge>
      </div>
    </div>
  );
}

interface ControlKanbanProps {
  controls: ControlListResponse[];
  isLoading: boolean;
  canManage: boolean;
  savingControlIds: ReadonlySet<string>;
  /** Saves the new status; the promise settles when the list shows it, or on a failure. */
  onStatusChange: (control: ControlListResponse, status: ControlStatus) => Promise<unknown>;
}

/**
 * The controls as a board with a column per status. An organization admin
 * drags a card to another column to change its status, with the drag and
 * drop of Kazan's ticket boards; every other reader sees the board without
 * drag handles. A card stays in the column it was dropped on while its save
 * runs, and a failure puts it back and toasts.
 */
export function ControlKanban({
  controls,
  isLoading,
  canManage,
  savingControlIds,
  onStatusChange,
}: ControlKanbanProps) {
  const t = useTranslations("compliance");

  const resolveSlot = useCallback<DropSlotResolver<ControlStatus>>(
    (controlId) => controls.find((control) => control.id === controlId)?.status ?? null,
    [controls]
  );
  const { activeCard, pendingDrop, beginDrag, releaseDrag, handOffTo } = useDropHandoff<
    ControlListResponse,
    ControlStatus
  >(resolveSlot);

  const pendingId = pendingDrop?.id;
  const pendingStatus = pendingDrop?.slot;
  const displayControls = useMemo(() => {
    if (!pendingId || !pendingStatus) return controls;
    return controls.map((control) =>
      control.id === pendingId ? { ...control, status: pendingStatus } : control
    );
  }, [controls, pendingId, pendingStatus]);

  const sensors = useSensors(
    useSensor(PointerSensor, {
      activationConstraint: { distance: KANBAN_DRAG_ACTIVATION_DISTANCE },
    }),
    useSensor(KeyboardSensor, { coordinateGetter: sortableKeyboardCoordinates })
  );

  const handleDragStart = (event: DragStartEvent) => {
    beginDrag(controls.find((control) => control.id === event.active.id) ?? null);
  };

  const handleDragEnd = (event: DragEndEvent) => {
    const { active, over } = event;
    const control = controls.find((candidate) => candidate.id === active.id);
    if (!over || !control) {
      releaseDrag();
      return;
    }
    const status = resolveDropStatus(
      String(over.id),
      over.data.current?.sortable?.containerId,
      controls
    );
    if (!status || status === control.status) {
      releaseDrag();
      return;
    }
    handOffTo(control.id, status, onStatusChange(control, status));
  };

  if (isLoading) {
    return (
      <div className="overflow-x-auto">
        <div className="grid min-w-[880px] grid-cols-4 gap-4" aria-busy="true">
          {CONTROL_STATUSES.map((status) => (
            <div key={status} className="flex flex-col gap-3">
              <KanbanColumnHeaderSkeleton />
              <div className="border-border bg-card dark:bg-muted h-28 animate-pulse border" />
              <div className="border-border bg-card dark:bg-muted h-28 animate-pulse border" />
            </div>
          ))}
        </div>
      </div>
    );
  }

  return (
    <DndContext
      sensors={sensors}
      collisionDetection={kanbanCollisionDetection}
      onDragStart={handleDragStart}
      onDragEnd={handleDragEnd}
      onDragCancel={releaseDrag}
    >
      <div className="overflow-x-auto pb-2">
        {/* Each column is as tall as its own cards, so an empty column shows
            its message at the top rather than halfway down the longest one. */}
        <div className="grid min-w-[880px] grid-cols-4 items-start gap-4">
          {CONTROL_STATUSES.map((status, index) => {
            const columnControls = displayControls.filter((control) => control.status === status);
            return (
              <section
                key={status}
                aria-label={t(`statuses.${status}`)}
                className="flex min-h-[480px] min-w-0 flex-col gap-3"
              >
                <KanbanColumnHeader
                  index={index + 1}
                  title={t(`statuses.${status}`)}
                  count={columnControls.length}
                />
                <SortableContext
                  id={status}
                  items={columnControls.map((control) => control.id)}
                  strategy={verticalListSortingStrategy}
                >
                  <DroppableColumn
                    id={status}
                    isOver={activeCard !== null && activeCard.status !== status}
                  >
                    {columnControls.length === 0 ? (
                      <KanbanEmptyColumn message={t("controls.kanban.emptyColumn")} />
                    ) : (
                      columnControls.map((control) => (
                        <ControlKanbanCard
                          key={control.id}
                          control={control}
                          canDrag={canManage && !savingControlIds.has(control.id)}
                        />
                      ))
                    )}
                  </DroppableColumn>
                </SortableContext>
              </section>
            );
          })}
        </div>
      </div>

      <DragOverlay dropAnimation={KANBAN_DROP_ANIMATION}>
        {activeCard ? <ControlKanbanCard control={activeCard} canDrag isOverlay /> : null}
      </DragOverlay>
    </DndContext>
  );
}

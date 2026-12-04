"use client";

import { useState, useCallback, useEffect, useRef, useMemo } from "react";
import { arrayMove } from "@dnd-kit/sortable";
import { useTranslations } from "next-intl";
import { toast } from "sonner";
import { useSession } from "next-auth/react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useUpdateUserPreferences } from "@oba/shared/features/users/hooks/use-update-user-preferences";
import type { UserPreferences } from "@oba/shared/features/users/schema";
import { indexBoardTree } from "@/features/boards/lib/board-tree";
import type {
  BoardListWithChildrenResponse,
  BoardListResponse,
} from "@/features/boards/schemas";

// ── Types ────────────────────────────────────────────────────────────

/**
 * One organization's sidebar, stored at `userPreferences.kazanSidebar[orgId]`.
 * Older versions kept a single record for every organization at
 * `userPreferences.sidebar`; it is still read for an organization without an
 * entry of its own, and never written.
 */
export interface SidebarPreferences {
  /** Ordered array of UNPINNED parent board IDs only */
  boardOrder: string[];
  /** Array of pinned board IDs */
  pinnedBoardIds: string[];
  /** Child board ordering per parent board — UNPINNED children only */
  childBoardOrder: Record<string, string[]>;
  /** Pinned child board IDs per parent board */
  pinnedChildBoardIds: Record<string, string[]>;
  /** Unified display order of ALL pinned items (parent + child board IDs) */
  pinnedDisplayOrder?: string[];
}

/** A pinned board item for the flat pinned section at the top */
export interface PinnedBoardItem {
  id: string;
  name: string;
  slug: string;
  prefix: string;
  color?: string | null;
  icon?: string | null;
  /** If this is a child board, the parent's ID */
  parentBoardId?: string;
  /** Whether this board has child boards, so its pinned row can expand in place */
  hasChildren: boolean;
}

// ── Storage ──────────────────────────────────────────────────────────

/** Key of the per-organization sidebar records in `userPreferences`. */
export const SIDEBAR_BY_ORGANIZATION_KEY = "kazanSidebar";
/** Key of the record older versions shared by every organization. */
export const LEGACY_SIDEBAR_KEY = "sidebar";
/** Key of the personal workspace's record, which has no organization id. */
export const PERSONAL_SIDEBAR_KEY = "personal";

function isRecord(value: unknown): value is Record<string, unknown> {
  return !!value && typeof value === "object" && !Array.isArray(value);
}

/**
 * The sidebar saved for the organization: its own record, else the record
 * older versions shared by every organization, else null.
 */
export function readSidebarPreferences(
  preferences: UserPreferences | null | undefined,
  organizationKey: string,
): SidebarPreferences | null {
  const byOrganization = preferences?.[SIDEBAR_BY_ORGANIZATION_KEY];
  if (isRecord(byOrganization) && isRecord(byOrganization[organizationKey])) {
    return byOrganization[organizationKey] as unknown as SidebarPreferences;
  }
  const legacy = preferences?.[LEGACY_SIDEBAR_KEY];
  return isRecord(legacy) ? (legacy as unknown as SidebarPreferences) : null;
}

/** The preferences with the organization's sidebar record replaced and every other key kept. */
export function withSidebarPreferences(
  preferences: UserPreferences,
  organizationKey: string,
  sidebar: SidebarPreferences,
): UserPreferences {
  const byOrganization = preferences[SIDEBAR_BY_ORGANIZATION_KEY];
  return {
    ...preferences,
    [SIDEBAR_BY_ORGANIZATION_KEY]: {
      ...(isRecord(byOrganization) ? byOrganization : {}),
      [organizationKey]: sidebar,
    },
  };
}

// ── Reconciliation (pure functions) ──────────────────────────────────

/**
 * Reconcile board order against API boards.
 * `savedOrder` should only contain UNPINNED parent board IDs.
 * Only non-pinned API boards are considered.
 */
export function reconcileBoardOrder(
  apiBoards: BoardListWithChildrenResponse[],
  savedOrder: string[],
  savedPinned: string[],
): {
  orderedBoards: BoardListWithChildrenResponse[];
  pinnedIds: string[];
  cleanOrder: string[];
  isDirty: boolean;
} {
  const boardMap = new Map(apiBoards.map((b) => [b.id, b]));
  const pinnedSet = new Set(savedPinned.filter((id) => boardMap.has(id)));

  // Filter saved order to only IDs that exist in API and are NOT pinned,
  // deduplicating to prevent multiplied boards
  const seenIds = new Set<string>();
  const validOrder = savedOrder.filter((id) => {
    if (seenIds.has(id) || !boardMap.has(id) || pinnedSet.has(id)) return false;
    seenIds.add(id);
    return true;
  });

  // Find unpinned boards not in saved order
  const savedSet = new Set(validOrder);
  const newBoardIds = apiBoards
    .filter((b) => !savedSet.has(b.id) && !pinnedSet.has(b.id))
    .map((b) => b.id);

  // Build final order: existing valid order + new boards appended
  const finalOrder = [...validOrder, ...newBoardIds];

  const isDirty =
    validOrder.length !== savedOrder.length ||
    pinnedSet.size !== savedPinned.length ||
    newBoardIds.length > 0;

  // orderedBoards = ALL boards in order (pinned first, then unpinned in order)
  // This is used for drill-down navigation where we need all boards
  const pinnedBoards = apiBoards.filter((b) => pinnedSet.has(b.id));
  const unpinnedBoards = finalOrder
    .map((id) => boardMap.get(id))
    .filter((b): b is BoardListWithChildrenResponse => b !== undefined);
  const orderedBoards = [...pinnedBoards, ...unpinnedBoards];

  return {
    orderedBoards,
    pinnedIds: [...pinnedSet],
    cleanOrder: finalOrder,
    isDirty,
  };
}

/**
 * Reconcile child board order against API children.
 * Only non-pinned children are considered.
 */
export function reconcileChildBoardOrder(
  apiChildren: BoardListResponse[],
  savedOrder: string[],
  pinnedChildIds?: string[],
): { orderedChildren: BoardListResponse[]; cleanOrder: string[]; isDirty: boolean } {
  const childMap = new Map(apiChildren.map((c) => [c.id, c]));
  const pinnedSet = new Set(pinnedChildIds ?? []);

  // Filter saved order to only IDs that exist in API and are NOT pinned,
  // deduplicating to prevent multiplied children
  const seenIds = new Set<string>();
  const validOrder = savedOrder.filter((id) => {
    if (seenIds.has(id) || !childMap.has(id) || pinnedSet.has(id)) return false;
    seenIds.add(id);
    return true;
  });
  const savedSet = new Set(validOrder);
  const newChildIds = apiChildren
    .filter((c) => !savedSet.has(c.id) && !pinnedSet.has(c.id))
    .map((c) => c.id);

  const finalOrder = [...validOrder, ...newChildIds];
  const isDirty = validOrder.length !== savedOrder.length || newChildIds.length > 0;

  const orderedChildren = finalOrder
    .map((id) => childMap.get(id))
    .filter((c): c is BoardListResponse => c !== undefined);

  return { orderedChildren, cleanOrder: finalOrder, isDirty };
}

// ── Hook ──────────────────────────────────────────────────────────────

/**
 * The order and the pins of the sidebar's boards, saved per organization.
 *
 * The board tree lists the boards of the selected organization only, so an id
 * the tree does not hold is not a stale one: it can be a board of another
 * organization in a record older versions shared, or one the tree did not
 * load. Reconciliation therefore only decides what is shown. The saved record
 * changes when the user moves or pins a board, never because of what the
 * tree holds; pruning it used to unpin every board of the other
 * organizations on each switch.
 */
export function useSidebarBoardPreferences(
  apiBoards: BoardListWithChildrenResponse[],
) {
  const t = useTranslations("preferences");
  const { data: meResponse, isFetched: isMeFetched } = useGetMe();
  const preferencesMutation = useUpdateUserPreferences();
  const writeUserPreferences = preferencesMutation.mutateAsync;
  const { data: session, status: sessionStatus } = useSession();
  // Undefined until the session says which organization is selected.
  const organizationKey =
    sessionStatus === "loading"
      ? undefined
      : session?.user?.defaultOrganizationId || PERSONAL_SIDEBAR_KEY;

  const userPreferences = meResponse?.data?.userPreferences;

  const savedPrefs = useMemo(
    (): SidebarPreferences | null =>
      organizationKey ? readSidebarPreferences(userPreferences, organizationKey) : null,
    [userPreferences, organizationKey],
  );

  // ── Local state ─────────────────────────────────────────────────────
  /** Only unpinned parent board IDs */
  const [boardOrder, setBoardOrder] = useState<string[]>([]);
  const [pinnedBoardIds, setPinnedBoardIds] = useState<string[]>([]);
  /** Only unpinned child board IDs per parent */
  const [childBoardOrder, setChildBoardOrder] = useState<Record<string, string[]>>({});
  const [pinnedChildBoardIds, setPinnedChildBoardIds] = useState<Record<string, string[]>>({});
  /** ALL pinned board IDs (parent + child) in display order */
  const [pinnedDisplayOrder, setPinnedDisplayOrder] = useState<string[]>([]);
  const [isInitialized, setIsInitialized] = useState(false);

  // Refs to avoid stale closures in debounced saves
  const boardOrderRef = useRef(boardOrder);
  const pinnedBoardIdsRef = useRef(pinnedBoardIds);
  const childBoardOrderRef = useRef(childBoardOrder);
  const pinnedChildBoardIdsRef = useRef(pinnedChildBoardIds);
  const pinnedDisplayOrderRef = useRef(pinnedDisplayOrder);

  useEffect(() => { boardOrderRef.current = boardOrder; }, [boardOrder]);
  useEffect(() => { pinnedBoardIdsRef.current = pinnedBoardIds; }, [pinnedBoardIds]);
  useEffect(() => { childBoardOrderRef.current = childBoardOrder; }, [childBoardOrder]);
  useEffect(() => { pinnedChildBoardIdsRef.current = pinnedChildBoardIds; }, [pinnedChildBoardIds]);
  useEffect(() => { pinnedDisplayOrderRef.current = pinnedDisplayOrder; }, [pinnedDisplayOrder]);

  // ── Save helpers ────────────────────────────────────────────────────

  const saveTimerRef = useRef<ReturnType<typeof setTimeout>>(undefined);
  /** The save the timer waits to run, so it can run early instead of being dropped. */
  const pendingSaveRef = useRef<(() => void) | null>(null);

  /**
   * The organization the sidebar on screen belongs to. While an organization
   * switch reloads the session the key is unknown, but the sidebar still shows
   * the organization left, so a change made then is saved there.
   */
  const lastOrganizationKeyRef = useRef(organizationKey);
  if (organizationKey) lastOrganizationKeyRef.current = organizationKey;

  /**
   * Each organization's record from a save that has not finished: the cached
   * user still holds the record before it, so a switch back to that
   * organization in the meantime loads this one instead.
   */
  const unsavedSidebarsRef = useRef<Record<string, SidebarPreferences>>({});

  const flushPendingSave = useCallback(() => {
    if (saveTimerRef.current) clearTimeout(saveTimerRef.current);
    saveTimerRef.current = undefined;
    const save = pendingSaveRef.current;
    pendingSaveRef.current = null;
    save?.();
  }, []);

  // A move or a pin is saved after a pause, so a burst of moves costs one
  // save. The record and the organization are taken when the change is made:
  // an organization switch in that pause still saves to the organization the
  // change was made in.
  const debouncedSave = useCallback(
    (
      order: string[],
      pinned: string[],
      childOrder: Record<string, string[]>,
      pinnedChildren?: Record<string, string[]>,
      displayOrder?: string[],
    ) => {
      const key = organizationKey ?? lastOrganizationKeyRef.current;
      if (!key) return;
      const sidebar: SidebarPreferences = {
        boardOrder: order,
        pinnedBoardIds: pinned,
        childBoardOrder: childOrder,
        pinnedChildBoardIds: pinnedChildren ?? pinnedChildBoardIdsRef.current,
        pinnedDisplayOrder: displayOrder ?? pinnedDisplayOrderRef.current,
      };
      const save = () => {
        unsavedSidebarsRef.current[key] = sidebar;
        writeUserPreferences((current) => withSidebarPreferences(current, key, sidebar))
          .catch((error: unknown) => {
            // The new order stays on screen, so without the toast the user would
            // take it for saved and lose it on the next page load.
            console.error("[useSidebarBoardPreferences] sidebar order save failed:", error);
            toast.error(t("sidebarSaveError"));
          })
          .finally(() => {
            // A later save of the same organization keeps its own record.
            if (unsavedSidebarsRef.current[key] === sidebar) delete unsavedSidebarsRef.current[key];
          });
      };
      if (saveTimerRef.current) clearTimeout(saveTimerRef.current);
      pendingSaveRef.current = save;
      saveTimerRef.current = setTimeout(flushPendingSave, 2000);
    },
    [organizationKey, writeUserPreferences, flushPendingSave, t],
  );

  // A change still waiting is saved when the sidebar goes away.
  useEffect(() => flushPendingSave, [flushPendingSave]);

  // Load the organization's record when the user is known, and again on an
  // organization switch, after saving a change still waiting for the one left.
  useEffect(() => {
    if (!isMeFetched || !organizationKey) return;
    flushPendingSave();

    const record = unsavedSidebarsRef.current[organizationKey] ?? savedPrefs;
    setBoardOrder(record?.boardOrder ?? []);
    setPinnedBoardIds(record?.pinnedBoardIds ?? []);
    setChildBoardOrder(record?.childBoardOrder ?? {});
    setPinnedChildBoardIds(record?.pinnedChildBoardIds ?? {});
    setPinnedDisplayOrder(record?.pinnedDisplayOrder ?? []);
    setIsInitialized(true);
  }, [isMeFetched, organizationKey]); // eslint-disable-line react-hooks/exhaustive-deps

  // ── Reconciled boards ───────────────────────────────────────────────
  const { orderedBoards, pinnedIds } = useMemo(() => {
    if (!isInitialized || apiBoards.length === 0) {
      return {
        orderedBoards: apiBoards,
        pinnedIds: [] as string[],
      };
    }
    return reconcileBoardOrder(apiBoards, boardOrder, pinnedBoardIds);
  }, [apiBoards, boardOrder, pinnedBoardIds, isInitialized]);

  const pinnedIdSet = useMemo(() => new Set(pinnedIds), [pinnedIds]);

  // Every board at any depth, because pinned children and child order are
  // keyed by a parent that can sit anywhere in the tree.
  const boardIndex = useMemo(() => indexBoardTree(apiBoards), [apiBoards]);

  // ── Actions ─────────────────────────────────────────────────────────

  /** Reorder unpinned parent boards */
  const reorderBoards = useCallback(
    (activeId: string, overId: string) => {
      if (activeId === overId) return;

      setBoardOrder((prev) => {
        // Reconcile with current API boards — only unpinned
        const { cleanOrder } = reconcileBoardOrder(apiBoards, prev, pinnedBoardIdsRef.current);
        const oldIndex = cleanOrder.indexOf(activeId);
        const newIndex = cleanOrder.indexOf(overId);
        if (oldIndex === -1 || newIndex === -1) return prev;

        const newOrder = arrayMove(cleanOrder, oldIndex, newIndex);
        debouncedSave(newOrder, pinnedBoardIdsRef.current, childBoardOrderRef.current);
        return newOrder;
      });
    },
    [apiBoards, debouncedSave],
  );

  /** Reorder unpinned children of a parent */
  const reorderChildBoards = useCallback(
    (parentId: string, activeId: string, overId: string) => {
      if (activeId === overId) return;

      setChildBoardOrder((prev) => {
        const parentBoard = boardIndex.get(parentId);
        const apiChildren = (parentBoard?.childBoards ?? []) as BoardListResponse[];
        const currentOrder = prev[parentId] ?? [];
        const pinnedForParent = pinnedChildBoardIdsRef.current[parentId] ?? [];

        const { cleanOrder } = reconcileChildBoardOrder(apiChildren, currentOrder, pinnedForParent);
        const oldIndex = cleanOrder.indexOf(activeId);
        const newIndex = cleanOrder.indexOf(overId);
        if (oldIndex === -1 || newIndex === -1) return prev;

        const newOrder = arrayMove(cleanOrder, oldIndex, newIndex);
        const updated = { ...prev, [parentId]: newOrder };

        debouncedSave(boardOrderRef.current, pinnedBoardIdsRef.current, updated);
        return updated;
      });
    },
    [boardIndex, debouncedSave],
  );

  /**
   * Moves a board from the list of `fromParentId` to position `index` of the
   * list of `toParentId` (`null` is the top level) in the saved order, and
   * returns a function that restores both lists. With the same parent on
   * both sides it reorders within that list.
   *
   * The saved lists keep the board's id while the board tree still shows it
   * in its old place; the shown order follows once the tree shows the move.
   */
  const placeBoard = useCallback(
    (
      boardId: string,
      fromParentId: string | null,
      toParentId: string | null,
      index: number,
    ): (() => void) => {
      const previousOrder = boardOrderRef.current;
      const previousChildOrder = childBoardOrderRef.current;
      const pinned = pinnedBoardIdsRef.current;
      const pinnedChildren = pinnedChildBoardIdsRef.current;

      const listOrder = (parentId: string | null): string[] => {
        if (parentId === null) {
          return reconcileBoardOrder(apiBoards, previousOrder, pinned).cleanOrder;
        }
        const apiChildren = (boardIndex.get(parentId)?.childBoards ?? []) as BoardListResponse[];
        return reconcileChildBoardOrder(
          apiChildren,
          previousChildOrder[parentId] ?? [],
          pinnedChildren[parentId] ?? [],
        ).cleanOrder;
      };

      const target = listOrder(toParentId).filter((id) => id !== boardId);
      const at = Math.max(0, Math.min(index, target.length));
      target.splice(at, 0, boardId);

      let nextOrder = previousOrder;
      let nextChildOrder = previousChildOrder;
      const setList = (parentId: string | null, list: string[]) => {
        if (parentId === null) nextOrder = list;
        else nextChildOrder = { ...nextChildOrder, [parentId]: list };
      };
      if (fromParentId !== toParentId) {
        setList(fromParentId, listOrder(fromParentId).filter((id) => id !== boardId));
      }
      setList(toParentId, target);

      const apply = (order: string[], childOrder: Record<string, string[]>) => {
        boardOrderRef.current = order;
        childBoardOrderRef.current = childOrder;
        setBoardOrder(order);
        setChildBoardOrder(childOrder);
        debouncedSave(order, pinned, childOrder);
      };

      apply(nextOrder, nextChildOrder);
      return () => apply(previousOrder, previousChildOrder);
    },
    [apiBoards, boardIndex, debouncedSave],
  );

  /** Toggle pin for a parent board */
  const togglePin = useCallback(
    (boardId: string) => {
      const isPinned = pinnedBoardIds.includes(boardId);

      if (isPinned) {
        // Unpin: remove from pinned lists, add back to boardOrder at the end
        const newPinned = pinnedBoardIds.filter((id) => id !== boardId);
        setPinnedBoardIds(newPinned);

        const newDisplayOrder = pinnedDisplayOrderRef.current.filter((id) => id !== boardId);
        setPinnedDisplayOrder(newDisplayOrder);

        setBoardOrder((prev) => {
          // Add the unpinned board at the end of the unpinned order (only if not already present)
          const newOrder = prev.includes(boardId) ? prev : [...prev, boardId];
          debouncedSave(newOrder, newPinned, childBoardOrderRef.current, undefined, newDisplayOrder);
          return newOrder;
        });
      } else {
        // Pin: remove from boardOrder, add to pinned and display order
        const newPinned = [...pinnedBoardIds, boardId];
        setPinnedBoardIds(newPinned);

        const newDisplayOrder = [...pinnedDisplayOrderRef.current, boardId];
        setPinnedDisplayOrder(newDisplayOrder);

        setBoardOrder((prev) => {
          const newOrder = prev.filter((id) => id !== boardId);
          debouncedSave(newOrder, newPinned, childBoardOrderRef.current, undefined, newDisplayOrder);
          return newOrder;
        });
      }
    },
    [pinnedBoardIds, debouncedSave],
  );

  /** Toggle pin for a child board */
  const toggleChildPin = useCallback(
    (parentId: string, childBoardId: string) => {
      setPinnedChildBoardIds((prev) => {
        const currentPinned = prev[parentId] ?? [];
        const isPinned = currentPinned.includes(childBoardId);

        let newPinned: string[];
        if (isPinned) {
          newPinned = currentPinned.filter((id) => id !== childBoardId);
        } else {
          newPinned = [...currentPinned, childBoardId];
        }

        const updatedPinnedChildren = { ...prev };
        if (newPinned.length > 0) {
          updatedPinnedChildren[parentId] = newPinned;
        } else {
          delete updatedPinnedChildren[parentId];
        }

        if (isPinned) {
          // Unpin: remove from display order, add back to childBoardOrder at end
          const newDisplayOrder = pinnedDisplayOrderRef.current.filter((id) => id !== childBoardId);
          setPinnedDisplayOrder(newDisplayOrder);

          setChildBoardOrder((prevOrder) => {
            const currentOrder = prevOrder[parentId] ?? [];
            // Add the unpinned child at the end (only if not already present)
            const newOrder = currentOrder.includes(childBoardId)
              ? currentOrder
              : [...currentOrder, childBoardId];
            const updatedOrder = { ...prevOrder, [parentId]: newOrder };
            debouncedSave(boardOrderRef.current, pinnedBoardIdsRef.current, updatedOrder, updatedPinnedChildren, newDisplayOrder);
            return updatedOrder;
          });
        } else {
          // Pin: remove from childBoardOrder, add to display order
          const newDisplayOrder = [...pinnedDisplayOrderRef.current, childBoardId];
          setPinnedDisplayOrder(newDisplayOrder);

          setChildBoardOrder((prevOrder) => {
            const currentOrder = prevOrder[parentId] ?? [];
            // Remove the pinned child from unpinned order
            const newOrder = currentOrder.filter((id) => id !== childBoardId);
            const updatedOrder = { ...prevOrder, [parentId]: newOrder };
            debouncedSave(boardOrderRef.current, pinnedBoardIdsRef.current, updatedOrder, updatedPinnedChildren, newDisplayOrder);
            return updatedOrder;
          });
        }

        return updatedPinnedChildren;
      });
    },
    [debouncedSave],
  );

  const isChildPinned = useCallback(
    (parentId: string, childBoardId: string): boolean => {
      return (pinnedChildBoardIds[parentId] ?? []).includes(childBoardId);
    },
    [pinnedChildBoardIds],
  );

  // ── Computed: all pinned boards as flat list ──────────────────────
  const allPinnedBoards = useMemo((): PinnedBoardItem[] => {
    if (!isInitialized || apiBoards.length === 0) return [];

    // Build a set of board IDs that have children by scanning the full tree.
    // This lets us determine hasChildren for boards at any nesting level,
    // even when the child entry itself doesn't carry a childBoards array.
    const parentIds = new Set<string>();
    function collectParentIds(boards: BoardListWithChildrenResponse[]) {
      for (const b of boards) {
        if (b.childBoards && b.childBoards.length > 0) {
          parentIds.add(b.id);
          collectParentIds(b.childBoards as BoardListWithChildrenResponse[]);
        }
      }
    }
    collectParentIds(apiBoards);

    // Build a map of all pinned item IDs to their PinnedBoardItem
    const pinnedItemMap = new Map<string, PinnedBoardItem>();

    // Add pinned parent boards
    for (const id of pinnedIds) {
      const board = boardIndex.get(id);
      if (board) {
        pinnedItemMap.set(id, {
          id: board.id,
          name: board.name,
          slug: board.slug,
          prefix: board.prefix,
          color: board.color,
          icon: board.icon,
          hasChildren: (board.childBoards?.length ?? 0) > 0,
        });
      }
    }

    // Add pinned child boards
    for (const [parentId, childIds] of Object.entries(pinnedChildBoardIds)) {
      const parent = boardIndex.get(parentId);
      if (!parent?.childBoards) continue;
      for (const childId of childIds) {
        const child = parent.childBoards.find((c) => c.id === childId);
        if (child) {
          pinnedItemMap.set(childId, {
            id: child.id,
            name: child.name,
            slug: child.slug,
            prefix: child.prefix,
            color: child.color,
            icon: child.icon,
            parentBoardId: parentId,
            hasChildren: parentIds.has(childId),
          });
        }
      }
    }

    if (pinnedItemMap.size === 0) return [];

    // Use pinnedDisplayOrder if available, fall back to pinned parents then children
    if (pinnedDisplayOrder.length > 0) {
      const validOrder = pinnedDisplayOrder.filter((id) => pinnedItemMap.has(id));
      const orderedSet = new Set(validOrder);
      // Append any pinned items not in the display order (newly pinned)
      const remaining = [...pinnedItemMap.keys()].filter((id) => !orderedSet.has(id));
      return [...validOrder, ...remaining]
        .map((id) => pinnedItemMap.get(id))
        .filter((item): item is PinnedBoardItem => item !== undefined);
    }

    // Default order: pinned parents first (in boardOrder), then pinned children
    return [...pinnedItemMap.values()];
  }, [isInitialized, apiBoards, boardIndex, pinnedIds, pinnedChildBoardIds, pinnedDisplayOrder]);

  // ── Computed: unpinned root boards ────────────────────────────────
  const unpinnedRootBoards = useMemo((): BoardListWithChildrenResponse[] => {
    return orderedBoards.filter((b) => !pinnedIdSet.has(b.id));
  }, [orderedBoards, pinnedIdSet]);

  // ── Get unpinned children for a parent (excludes pinned children) ─
  const getUnpinnedChildren = useCallback(
    (parentId: string, apiChildren: BoardListResponse[]): BoardListResponse[] => {
      const pinned = pinnedChildBoardIds[parentId] ?? [];
      const pinnedSet = new Set(pinned);
      const savedOrder = childBoardOrder[parentId];

      if (!savedOrder || savedOrder.length === 0) {
        return apiChildren.filter((c) => !pinnedSet.has(c.id));
      }

      // reconcileChildBoardOrder already excludes pinned children
      const { orderedChildren } = reconcileChildBoardOrder(apiChildren, savedOrder, pinned);
      return orderedChildren;
    },
    [childBoardOrder, pinnedChildBoardIds],
  );

  // ── Reorder pinned boards (within pinned section) ─────────────────
  const reorderPinnedBoards = useCallback(
    (activeId: string, overId: string) => {
      if (activeId === overId) return;

      setPinnedDisplayOrder((prev) => {
        // Build valid order from current pinned items
        const allPinnedIds = allPinnedBoards.map((b) => b.id);
        let currentOrder: string[];
        if (prev.length > 0) {
          const validOrder = prev.filter((id) => allPinnedIds.includes(id));
          const remaining = allPinnedIds.filter((id) => !validOrder.includes(id));
          currentOrder = [...validOrder, ...remaining];
        } else {
          currentOrder = allPinnedIds;
        }

        const oldIndex = currentOrder.indexOf(activeId);
        const newIndex = currentOrder.indexOf(overId);
        if (oldIndex === -1 || newIndex === -1) return prev;

        const newOrder = arrayMove(currentOrder, oldIndex, newIndex);
        debouncedSave(
          boardOrderRef.current,
          pinnedBoardIdsRef.current,
          childBoardOrderRef.current,
          pinnedChildBoardIdsRef.current,
          newOrder,
        );
        return newOrder;
      });
    },
    [allPinnedBoards, debouncedSave],
  );

  return {
    orderedBoards,
    pinnedBoardIds: pinnedIdSet,
    pinnedChildBoardIds,
    allPinnedBoards,
    unpinnedRootBoards,
    isReady: isInitialized && isMeFetched,
    isSaving: preferencesMutation.isPending,
    reorderBoards,
    reorderChildBoards,
    reorderPinnedBoards,
    placeBoard,
    getUnpinnedChildren,
    togglePin,
    toggleChildPin,
    isChildPinned,
  };
}

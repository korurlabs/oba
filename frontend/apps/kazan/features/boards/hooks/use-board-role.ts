"use client";

import { useMemo } from "react";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import { useBoardMembers, useMultipleBoardMembers } from "./use-board-members";
import { BOARD_TREE_PARAMS, useBoards } from "./use-boards";
import type { BoardMemberRole } from "../schemas";

const MANAGE_ROLES: BoardMemberRole[] = ["OWNER", "ADMIN"];
const EDIT_ROLES: BoardMemberRole[] = ["OWNER", "ADMIN", "MEMBER"];

/**
 * The reader's role as a board list gives it: a role, `null` when the list
 * says the reader is no member, or `undefined` when the list did not say
 * (a board outside the list, or a server from before the field), in which
 * case the board's member list is read.
 */
export type KnownBoardRole = BoardMemberRole | null | undefined;

/**
 * The reader's role on every board of a board-list tree, children included,
 * by board id.
 */
export function boardRolesOfTree(
  boards: readonly {
    id: string;
    currentUserRole?: BoardMemberRole | null;
    childBoards?: readonly { id: string; currentUserRole?: BoardMemberRole | null }[] | null;
  }[]
): Map<string, KnownBoardRole> {
  const roles = new Map<string, KnownBoardRole>();
  const visit = (board: (typeof boards)[number]) => {
    roles.set(board.id, board.currentUserRole);
    for (const child of board.childBoards ?? []) visit(child);
  };
  boards.forEach(visit);
  return roles;
}

/**
 * The reader's roles from the board tree the sidebar keeps in the cache, so
 * reading them costs no request. `settled` turns true once the tree has
 * loaded, failed, or will not load (Kazan closed): until then a board missing
 * from it may yet show up, so no member list is read for it.
 */
function useBoardTreeRoles(): { roles: Map<string, KnownBoardRole>; settled: boolean } {
  const { data, status, fetchStatus } = useBoards(BOARD_TREE_PARAMS);
  const roles = useMemo(() => boardRolesOfTree(data?.data ?? []), [data?.data]);
  return { roles, settled: status !== "pending" || fetchStatus === "idle" };
}

/**
 * The reader's role on each given board, by board id: from the board tree
 * when it holds the board, otherwise from the board's member list, read only
 * for those boards. A board whose role is not known yet, or on which the
 * reader is no member, maps to undefined.
 */
function useBoardRolesOf(boardIds: string[]): Map<string, BoardMemberRole | undefined> {
  const { data: user } = useGetMe();
  const currentUserId = user?.data?.id;
  const tree = useBoardTreeRoles();
  const unknownIds = useMemo(
    () => (tree.settled ? boardIds.filter((id) => tree.roles.get(id) === undefined) : []),
    [boardIds, tree.roles, tree.settled]
  );
  const memberQueries = useMultipleBoardMembers(unknownIds);

  return useMemo(() => {
    const roles = new Map<string, BoardMemberRole | undefined>();
    for (const id of boardIds) roles.set(id, tree.roles.get(id) ?? undefined);
    if (!currentUserId) return roles;
    for (let i = 0; i < unknownIds.length; i++) {
      const members = memberQueries[i]?.data?.data;
      roles.set(unknownIds[i]!, members?.find((m) => m.userId === currentUserId)?.role);
    }
    return roles;
  }, [boardIds, tree.roles, unknownIds, memberQueries, currentUserId]);
}

/**
 * Returns the current user's role on a specific board: the role `knownRole`
 * gives (a board-list row has it), else the board tree's, else the one the
 * board's member list says, read only then.
 *
 * Also provides:
 * - `canManage` boolean (true for OWNER or ADMIN)
 * - `canEdit` boolean (true for OWNER, ADMIN, or MEMBER — i.e. not VIEWER)
 */
export function useBoardRole(boardId: string, knownRole?: KnownBoardRole) {
  const tree = useBoardTreeRoles();
  const listedRole = knownRole !== undefined ? knownRole : tree.roles.get(boardId);
  const roleIsListed = listedRole !== undefined;
  const { data: user } = useGetMe();
  const { data: membersResponse, isLoading: membersLoading } = useBoardMembers(boardId, {
    enabled: !roleIsListed && tree.settled,
  });

  const currentUserRole = useMemo(() => {
    if (roleIsListed) return listedRole ?? undefined;
    const userId = user?.data?.id;
    if (!userId || !membersResponse?.data) return undefined;
    return membersResponse.data.find((m) => m.userId === userId)?.role;
  }, [roleIsListed, listedRole, user?.data?.id, membersResponse?.data]);
  const isLoading = roleIsListed ? false : !tree.settled || membersLoading;

  const isOwner = currentUserRole === "OWNER";
  const canManage = MANAGE_ROLES.includes(currentUserRole as BoardMemberRole);
  const canEdit = EDIT_ROLES.includes(currentUserRole as BoardMemberRole);

  return { currentUserRole, isOwner, canManage, canEdit, isLoading };
}

/**
 * Returns a Set of board IDs where the current user has VIEWER role.
 */
export function useBoardViewerIds(boardIds: string[]) {
  const roles = useBoardRolesOf(boardIds);
  return useMemo(() => {
    const ids = new Set<string>();
    for (const [id, role] of roles) if (role === "VIEWER") ids.add(id);
    return ids;
  }, [roles]);
}

/**
 * Returns a Map of boardId → role for boards where the current user
 * lacks manage permissions (MEMBER or VIEWER). Boards where the user
 * is not a member at all are NOT included.
 */
export function useNonManageableBoardRoles(boardIds: string[]) {
  const roles = useBoardRolesOf(boardIds);
  return useMemo(() => {
    const map = new Map<string, BoardMemberRole>();
    for (const [id, role] of roles) if (role && !MANAGE_ROLES.includes(role)) map.set(id, role);
    return map;
  }, [roles]);
}

/**
 * Returns the ids of the given boards on which the current user is OWNER or
 * ADMIN.
 */
export function useManageableBoardIds(boardIds: string[]) {
  const roles = useBoardRolesOf(boardIds);
  return useMemo(() => {
    const ids = new Set<string>();
    for (const [id, role] of roles) if (isBoardManageRole(role)) ids.add(id);
    return ids;
  }, [roles]);
}

/**
 * Checks whether the given role has manage permissions (OWNER or ADMIN).
 */
export function isBoardManageRole(role: BoardMemberRole | null | undefined): boolean {
  return !!role && MANAGE_ROLES.includes(role);
}

/**
 * Checks whether the given role may contribute (OWNER, ADMIN or MEMBER), the
 * role the server asks of a board that tickets move to.
 */
export function isBoardEditRole(role: BoardMemberRole | null | undefined): boolean {
  return !!role && EDIT_ROLES.includes(role);
}

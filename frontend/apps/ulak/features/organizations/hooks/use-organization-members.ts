"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { toast } from "sonner";
import { useTranslations } from "next-intl";
import { isApiError } from "@oba/shared/api/axios";
import {
  listOrganizationMembers,
  updateMemberRole,
  updateMemberStatus,
  updateMemberGithubLogin,
  updateMember,
  removeMember,
} from "../api";
import type { OrganizationMemberStatus, UpdateMemberRoleRequest } from "@oba/shared/features/organizations/schemas";
import type { MemberGithubLoginRequest, OrganizationMemberUpdateRequest } from "../schemas";
import { APP_ACCESS_KEYS, GROUP_KEYS, MEMBER_KEYS } from "./query-keys";

/**
 * Query keys live in the boundary-safe `./query-keys` module (no "use client").
 * Re-exported here for client consumers.
 */
export { MEMBER_KEYS };

export interface MemberFormMutationOptions {
  /**
   * Error codes that the caller shows on its form or dialog. The hook shows
   * no toast for them, so the user does not read the same error twice.
   */
  formErrorCodes?: readonly string[];
}

function isFormError(error: Error, options: MemberFormMutationOptions | undefined): boolean {
  return options?.formErrorCodes?.some((code) => isApiError(error, code)) ?? false;
}

export function useOrganizationMembers(
  organizationId: string | null | undefined,
) {
  return useQuery({
    queryKey: MEMBER_KEYS.list(organizationId ?? ""),
    queryFn: () => listOrganizationMembers(organizationId!),
    enabled: !!organizationId,
  });
}

export function useUpdateMemberRole(organizationId: string) {
  const t = useTranslations("organization");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({
      userId,
      data,
    }: {
      userId: string;
      data: UpdateMemberRoleRequest;
    }) => updateMemberRole(organizationId, userId, data),
    onSuccess: () => {
      toast.success(t("members.updateRoleSuccess"));
      // Returned so the mutation stays pending until the list has refetched:
      // the row selects are controlled by the list data.
      return invalidateMemberChange(queryClient, organizationId);
    },
    onError: (error: Error) => {
      toast.error(error.message || t("members.updateRoleError"));
    },
  });
}

export function useUpdateMemberStatus(organizationId: string) {
  const t = useTranslations("organization");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({
      userId,
      status,
    }: {
      userId: string;
      status: OrganizationMemberStatus;
    }) => updateMemberStatus(organizationId, userId, status),
    onSuccess: () => {
      toast.success(t("members.updateStatusSuccess"));
      // Returned so the mutation stays pending until the list has refetched:
      // the row selects are controlled by the list data.
      return invalidateMemberChange(queryClient, organizationId);
    },
    onError: (error: Error) => {
      toast.error(error.message || t("members.updateStatusError"));
    },
  });
}

/**
 * Sets or removes a member's GitHub login. Only the member list shows it, so
 * only the list is refetched: groups and app access do not change.
 */
export function useUpdateMemberGithubLogin(
  organizationId: string,
  options?: MemberFormMutationOptions,
) {
  const t = useTranslations("organization");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({ userId, data }: { userId: string; data: MemberGithubLoginRequest }) =>
      updateMemberGithubLogin(organizationId, userId, data),
    onSuccess: () => {
      toast.success(t("members.githubLoginSuccess"));
      // Returned so the mutation stays pending until the list has refetched.
      return queryClient.invalidateQueries({ queryKey: MEMBER_KEYS.list(organizationId) });
    },
    onError: (error: Error) => {
      if (isFormError(error, options)) return;
      toast.error(error.message || t("members.githubLoginError"));
    },
  });
}

/**
 * Replaces a member's positions. Only the member list shows them here, so
 * only the list is refetched: groups and app access do not change.
 */
export function useUpdateMember(
  organizationId: string,
  options?: MemberFormMutationOptions,
) {
  const t = useTranslations("organization");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: ({ userId, data }: { userId: string; data: OrganizationMemberUpdateRequest }) =>
      updateMember(organizationId, userId, data),
    onSuccess: () => {
      toast.success(t("members.positionsSuccess"));
      // Returned so the mutation stays pending until the list has refetched.
      return queryClient.invalidateQueries({ queryKey: MEMBER_KEYS.list(organizationId) });
    },
    onError: (error: Error) => {
      if (isFormError(error, options)) return;
      toast.error(error.message || t("members.positionsError"));
    },
  });
}

export function useRemoveMember(organizationId: string) {
  const t = useTranslations("organization");
  const queryClient = useQueryClient();

  return useMutation({
    mutationFn: (userId: string) => removeMember(organizationId, userId),
    onSuccess: () => {
      toast.success(t("members.removeSuccess"));
      invalidateMemberChange(queryClient, organizationId);
    },
    onError: (error: Error) => {
      toast.error(error.message || t("members.removeError"));
    },
  });
}

/**
 * A member change also alters groups and app access: removal deletes the
 * member's group rows and direct grants, a role change alters the member's
 * effective apps, and only ACTIVE members appear in "Everyone" and in the
 * effective access list.
 */
function invalidateMemberChange(
  queryClient: ReturnType<typeof useQueryClient>,
  organizationId: string,
) {
  return Promise.all([
    queryClient.invalidateQueries({
      queryKey: MEMBER_KEYS.list(organizationId),
    }),
    queryClient.invalidateQueries({
      queryKey: GROUP_KEYS.organization(organizationId),
    }),
    queryClient.invalidateQueries({
      queryKey: APP_ACCESS_KEYS.organization(organizationId),
    }),
  ]);
}

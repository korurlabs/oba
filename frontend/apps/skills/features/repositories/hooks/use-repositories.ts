"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { useIdentity } from "@/lib/identity/identity-context";
import { VERSIONED_KEYS } from "@/lib/versioned-keys";

import { createRepository, getRepository, listAllRepositories, updateRepository } from "../api";
import type { RepositoryCreateRequest, RepositoryUpdateRequest } from "../schemas";

const KEYS = {
  /** The wall's repository select shares this prefix, so an edit renames it there too. */
  repositories: (organizationId: string) => ["repositories", organizationId] as const,
  /** Under the list's prefix, so an edit that reloads the lists reloads the repository page too. */
  detail: (organizationId: string, id: string) =>
    [...KEYS.repositories(organizationId), "detail", id] as const,
};

/** Every repository of the organization, archived ones included. */
export function useAllRepositories() {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: [...KEYS.repositories(organization.organizationId), "all"],
    queryFn: listAllRepositories,
  });
}

/** One repository, for its page. */
export function useRepository(id: string) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: KEYS.detail(organization.organizationId, id),
    queryFn: () => getRepository(id),
    enabled: id !== "",
  });
}

/**
 * Connects a repository. Its first release adds it to the scope tree, so the
 * repository list and the owners' pack lists both reload.
 */
export function useCreateRepository() {
  const queryClient = useQueryClient();
  const { organization } = useIdentity();
  return useMutation({
    mutationFn: (data: RepositoryCreateRequest) => createRepository(data),
    onSuccess: async () => {
      await queryClient.invalidateQueries({
        queryKey: KEYS.repositories(organization.organizationId),
      });
      await queryClient.invalidateQueries({
        queryKey: VERSIONED_KEYS.owners(organization.organizationId),
      });
      // A chosen pack's folder changes that pack's mount paths.
      await queryClient.invalidateQueries({
        queryKey: VERSIONED_KEYS.packs(organization.organizationId),
      });
    },
    onError: (error: unknown) => console.warn("[repositories] Repository connect refused", error),
  });
}

export function useUpdateRepository() {
  const queryClient = useQueryClient();
  const { organization } = useIdentity();
  return useMutation({
    mutationFn: ({ id, data }: { id: string; data: RepositoryUpdateRequest }) =>
      updateRepository(id, data),
    onSuccess: async () => {
      await queryClient.invalidateQueries({
        queryKey: KEYS.repositories(organization.organizationId),
      });
      // Sessions show the repository's name.
      await queryClient.invalidateQueries({ queryKey: ["sessions", organization.organizationId] });
    },
    onError: (error: unknown) => console.warn("[repositories] Repository change refused", error),
  });
}

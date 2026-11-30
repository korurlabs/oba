"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { useIdentity } from "@/lib/identity/identity-context";
import { invalidatePeopleQueries } from "@/lib/invalidate-related-queries";

import {
  createMachine,
  getMachine,
  listAgents,
  listMachines,
  retireMachine,
  revokeMachineToken,
  rotateMachineToken,
} from "../api";
import type { MachineCreateRequest, MachineQueryRequest } from "../schemas";

/** The machine list reloads every minute while the page is visible, so usage stays current. */
export const MACHINES_REFETCH_MS = 60_000;

const KEYS = {
  all: (organizationId: string) => ["machines", organizationId] as const,
  list: (organizationId: string, params: MachineQueryRequest) =>
    [...KEYS.all(organizationId), "list", params] as const,
  detail: (organizationId: string, id: string) =>
    [...KEYS.all(organizationId), "detail", id] as const,
  agents: (organizationId: string) => [...KEYS.all(organizationId), "agents"] as const,
};

export function useMachines(params: MachineQueryRequest = {}) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: KEYS.list(organization.organizationId, params),
    queryFn: () => listMachines(params),
    // TanStack Query pauses an interval while the tab is hidden.
    refetchInterval: MACHINES_REFETCH_MS,
  });
}

export function useMachine(id: string) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: KEYS.detail(organization.organizationId, id),
    queryFn: () => getMachine(id),
    enabled: id !== "",
    refetchInterval: MACHINES_REFETCH_MS,
  });
}

/**
 * The organization's agents: the choice of agent for a new cloud key, and,
 * for a machine that leaves out its user's kind, whether it is a cloud key.
 * The platform lists them to an OWNER or ADMIN only, so for anyone else the
 * query never runs; `enabled` holds the read until it is needed.
 */
export function useAgents(options: { enabled?: boolean } = {}) {
  const { organization, can } = useIdentity();
  return useQuery({
    queryKey: KEYS.agents(organization.organizationId),
    queryFn: () => listAgents(organization.organizationId),
    enabled: (options.enabled ?? true) && can("ADMIN"),
  });
}

/**
 * Every machine change can change user counts and what sessions show, so each
 * mutation reloads users, machines and sessions. Errors are shown by the dialog
 * that ran the mutation, from its `error`.
 */
function useMachineMutation<TArgs, TResult>(
  mutationFn: (args: TArgs) => Promise<TResult>,
  options: { gcTime?: number } = {}
) {
  const queryClient = useQueryClient();
  const { organization } = useIdentity();
  return useMutation({
    mutationFn,
    gcTime: options.gcTime,
    onSuccess: () => invalidatePeopleQueries(queryClient, organization.organizationId),
    onError: (error: unknown) => console.warn("[machines] Change refused", error),
  });
}

/**
 * A mutation that answers with a plaintext token leaves the mutation cache as
 * soon as no component observes it, instead of after the default five minutes.
 * Its caller resets it once the reveal holds the token, so the reveal keeps the
 * only copy and closing it lets the value go.
 */
const TOKEN_ANSWER = { gcTime: 0 } as const;

export function useCreateMachine() {
  return useMachineMutation((data: MachineCreateRequest) => createMachine(data), TOKEN_ANSWER);
}

export function useRotateMachineToken() {
  return useMachineMutation((id: string) => rotateMachineToken(id), TOKEN_ANSWER);
}

export function useRevokeMachineToken() {
  return useMachineMutation((id: string) => revokeMachineToken(id));
}

export function useRetireMachine() {
  return useMachineMutation((id: string) => retireMachine(id));
}

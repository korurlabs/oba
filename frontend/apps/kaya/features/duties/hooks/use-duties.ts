"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";

import { AGENT_RUN_KEYS } from "@/features/agent-runs/hooks/use-agent-runs";
import { useIdentity } from "@/lib/identity/identity-context";

import {
  createDuty,
  getDuty,
  listDuties,
  listDutyJournal,
  startDuty,
  stopDuty,
  updateDuty,
} from "../api";
import type {
  DutyCreateRequest,
  DutyDetailResponse,
  DutyJournalQueryRequest,
  DutyQueryRequest,
} from "../schemas";

export const DUTIES_PAGE_SIZE = 25;

export type DutyAction = "start" | "stop";

/** Every key starts with the organization, so answers of one never show under another. */
export const DUTY_KEYS = {
  all: (organizationId: string) => ["duties", organizationId] as const,
  list: (organizationId: string, params: DutyQueryRequest) =>
    [...DUTY_KEYS.all(organizationId), "list", params] as const,
  detail: (organizationId: string, dutyId: string) =>
    [...DUTY_KEYS.all(organizationId), "detail", dutyId] as const,
  journal: (organizationId: string, dutyId: string, params: DutyJournalQueryRequest) =>
    [...DUTY_KEYS.all(organizationId), "journal", dutyId, params] as const,
};

export function useDuties(params: DutyQueryRequest) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: DUTY_KEYS.list(organization.organizationId, params),
    queryFn: () => listDuties(params),
    // A new page keeps the current rows until its answer arrives,
    // but never the rows of the organization the user just left.
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === organization.organizationId ? previous : undefined,
  });
}

export function useDuty(dutyId: string) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: DUTY_KEYS.detail(organization.organizationId, dutyId),
    queryFn: () => getDuty(dutyId),
    enabled: dutyId !== "",
  });
}

export function useDutyJournal(dutyId: string, params: DutyJournalQueryRequest) {
  const { organization } = useIdentity();
  return useQuery({
    queryKey: DUTY_KEYS.journal(organization.organizationId, dutyId, params),
    queryFn: () => listDutyJournal(dutyId, params),
    enabled: dutyId !== "",
    // A new page keeps the current entries until its answer arrives,
    // but never the entries of another duty or organization.
    placeholderData: (previous, previousQuery) =>
      previousQuery?.queryKey[1] === organization.organizationId &&
      previousQuery.queryKey[3] === dutyId
        ? previous
        : undefined,
  });
}

/**
 * Starts or stops a duty. The duties are read again after a refusal too,
 * because it usually means that another person changed the duty. A stop also
 * cancels the duty's open run, so it reloads the runs. The dialog that sent the
 * action shows the refusal, so the hook only logs it.
 */
export function useDutyAction() {
  const queryClient = useQueryClient();
  const { organization } = useIdentity();

  const refresh = (action: DutyAction) => {
    const keys: (readonly string[])[] = [DUTY_KEYS.all(organization.organizationId)];
    if (action === "stop") keys.push(AGENT_RUN_KEYS.all(organization.organizationId));
    return Promise.all(keys.map((queryKey) => queryClient.invalidateQueries({ queryKey })));
  };

  return useMutation({
    mutationFn: ({ action, duty }: { action: DutyAction; duty: DutyDetailResponse }) =>
      action === "start" ? startDuty(duty.id, { version: duty.version }) : stopDuty(duty.id),
    onSuccess: (_result, { action }) => refresh(action),
    onError: (error: unknown, { action }) => {
      console.warn(`[duties] ${action} refused`, error);
      return refresh(action);
    },
  });
}

/**
 * Creates a duty, or changes the one it is given. The version sent is that of the
 * given duty, so the server refuses the change when another person saved first. The
 * duties are read again after a refusal too, to show what that person saved. The
 * form that sent the save shows the refusal, so the hook only logs it.
 */
export function useSaveDuty() {
  const queryClient = useQueryClient();
  const { organization } = useIdentity();

  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: DUTY_KEYS.all(organization.organizationId) });

  return useMutation({
    mutationFn: ({ duty, data }: { duty?: DutyDetailResponse; data: DutyCreateRequest }) =>
      duty === undefined
        ? createDuty(data)
        : updateDuty(duty.id, { ...data, version: duty.version }),
    onSuccess: refresh,
    onError: (error: unknown, { duty }) => {
      console.warn(`[duties] ${duty === undefined ? "create" : "update"} refused`, error);
      return refresh();
    },
  });
}

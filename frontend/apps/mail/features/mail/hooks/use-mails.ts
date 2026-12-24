"use client";

import { useQuery } from "@tanstack/react-query";
import { useOrganizationId } from "@oba/shared/features/organizations/hooks/use-organization-id";
import { getMail, getMailCounts, listMails } from "../api";
import type { MailListRequest } from "../schemas";
import { MAIL_KEYS } from "./query-keys";

/** The mail of a folder or shared mailbox; waits for the organization. */
export function useMails(request: MailListRequest) {
  const organizationId = useOrganizationId();
  return useQuery({
    queryKey: MAIL_KEYS.list(organizationId ?? "", request),
    queryFn: () => listMails(request),
    enabled: !!organizationId,
    // A new search keeps the rows of the same view until its answer arrives,
    // never those of another folder or of an organization the user just left.
    placeholderData: (previous, previousQuery) => {
      const [, previousOrganization, , previousRequest] = previousQuery?.queryKey ?? [];
      return previousOrganization === organizationId && previousRequest?.view === request.view
        ? previous
        : undefined;
    },
  });
}

/** One whole mail; waits for the organization and a chosen mail. */
export function useMail(mailId: string | null) {
  const organizationId = useOrganizationId();
  return useQuery({
    queryKey: MAIL_KEYS.detail(organizationId ?? "", mailId ?? ""),
    queryFn: () => getMail(mailId ?? ""),
    enabled: !!organizationId && !!mailId,
  });
}

/** The numbers beside the menu's folders; waits for the organization. */
export function useMailCounts() {
  const organizationId = useOrganizationId();
  return useQuery({
    queryKey: MAIL_KEYS.counts(organizationId ?? ""),
    queryFn: getMailCounts,
    enabled: !!organizationId,
  });
}

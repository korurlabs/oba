import type { QueryClient, QueryKey } from "@tanstack/react-query";
import { auth } from "@oba/shared/libs/auth";
import {
  getEmailPolicy,
  getOrganization,
  listAppGrants,
  listInvitations,
  listLegalEntities,
  listMemberAppAccess,
  listOrganizationGroups,
  listOrganizationMembers,
} from "@/features/organizations/api";
import {
  APP_ACCESS_KEYS,
  EMAIL_POLICY_KEYS,
  GROUP_KEYS,
  INVITATION_KEYS,
  LEGAL_ENTITY_KEYS,
  MEMBER_KEYS,
  ORGANIZATION_KEYS,
} from "@/features/organizations/hooks/query-keys";
import { listAgents } from "@/features/agents/api";
import { getKeyPrefixes } from "@/features/app-settings/api";
import { APP_SETTING_KEYS } from "@/features/app-settings/hooks/query-keys";
import { AGENT_KEYS } from "@/features/agents/hooks/query-keys";
import {
  listAppleConnections,
  listAzureConnections,
  listCloudflareConnections,
} from "@/features/integrations/api";
import {
  APPLE_CONNECTION_KEYS,
  AZURE_CONNECTION_KEYS,
  CLOUDFLARE_CONNECTION_KEYS,
} from "@/features/integrations/hooks/query-keys";
import { getDeviceBaseline } from "@/features/devices/api";
import { DEVICE_KEYS } from "@/features/devices/hooks/query-keys";
import type { OrganizationSection } from "@/features/organizations/components/current-organization-page";

interface OrganizationQuery {
  queryKey: QueryKey;
  queryFn: () => Promise<unknown>;
}

/** The organization's key prefixes, which Kazan's settings show. */
function kazanSettingsQueries(organizationId: string): OrganizationQuery[] {
  return [
    {
      queryKey: APP_SETTING_KEYS.keyPrefixes(organizationId),
      queryFn: () => getKeyPrefixes(organizationId),
    },
  ];
}

function azureConnectionsQuery(organizationId: string): OrganizationQuery {
  return {
    queryKey: AZURE_CONNECTION_KEYS.list(organizationId),
    queryFn: () => listAzureConnections(organizationId),
  };
}

/** The Apple connection holds no secret in its answer, so it may be prefetched. */
function appleConnectionsQuery(organizationId: string): OrganizationQuery {
  return {
    queryKey: APPLE_CONNECTION_KEYS.list(organizationId),
    queryFn: () => listAppleConnections(organizationId),
  };
}

/** The Cloudflare connection holds only public identifiers, so it may be prefetched. */
function cloudflareConnectionsQuery(organizationId: string): OrganizationQuery {
  return {
    queryKey: CLOUDFLARE_CONNECTION_KEYS.list(organizationId),
    queryFn: () => listCloudflareConnections(organizationId),
  };
}

/**
 * Only an OWNER or ADMIN may read the e-mail policy. The prefetch does not
 * know the role, so for anyone else the API refuses it and the failure is
 * logged and left out, like any other refused prefetch.
 */
function emailPolicyQuery(organizationId: string): OrganizationQuery {
  return {
    queryKey: EMAIL_POLICY_KEYS.detail(organizationId),
    queryFn: () => getEmailPolicy(organizationId),
  };
}

function membersQuery(organizationId: string): OrganizationQuery {
  return {
    queryKey: MEMBER_KEYS.list(organizationId),
    queryFn: () => listOrganizationMembers(organizationId),
  };
}

/** The lists each section's view queries on mount, besides the organization. */
function sectionQueries(organizationId: string, section: OrganizationSection): OrganizationQuery[] {
  switch (section) {
    case "agents":
      return [
        {
          queryKey: AGENT_KEYS.list(organizationId),
          queryFn: () => listAgents(organizationId),
        },
      ];
    case "humans":
      return [membersQuery(organizationId)];
    case "groups":
      return [
        {
          queryKey: GROUP_KEYS.list(organizationId),
          queryFn: () => listOrganizationGroups(organizationId),
        },
      ];
    case "legalEntities":
      return [
        {
          queryKey: LEGAL_ENTITY_KEYS.list(organizationId),
          queryFn: () => listLegalEntities(organizationId),
        },
      ];
    case "access":
      return [
        {
          queryKey: APP_ACCESS_KEYS.grants(organizationId),
          queryFn: () => listAppGrants(organizationId),
        },
        {
          queryKey: APP_ACCESS_KEYS.members(organizationId),
          queryFn: () => listMemberAppAccess(organizationId),
        },
      ];
    case "invitations":
      return [
        {
          queryKey: INVITATION_KEYS.list(organizationId),
          queryFn: () => listInvitations(organizationId),
        },
        emailPolicyQuery(organizationId),
      ];
    // The provider index shows each provider's connections, so it reads the
    // lists that the provider pages read.
    case "integrations":
      return [
        azureConnectionsQuery(organizationId),
        appleConnectionsQuery(organizationId),
        cloudflareConnectionsQuery(organizationId),
      ];
    case "azureIntegration":
      return [azureConnectionsQuery(organizationId)];
    case "appleIntegration":
      return [appleConnectionsQuery(organizationId)];
    case "cloudflareIntegration":
      return [cloudflareConnectionsQuery(organizationId)];
    // The device page prefetches its list itself, because the list's key
    // carries the filters, sort and page of the URL. The members fill the
    // owner filter.
    case "devices":
      return [membersQuery(organizationId)];
    // The device and its commands are prefetched by its page, which knows the
    // device id; the members fill the owner dialog.
    case "device":
      return [membersQuery(organizationId)];
    case "devicePolicy":
      return [
        {
          queryKey: DEVICE_KEYS.baseline(organizationId),
          queryFn: () => getDeviceBaseline(organizationId),
        },
      ];
    case "settings":
      return [emailPolicyQuery(organizationId)];
    case "appSettings":
      return [
        {
          queryKey: APP_ACCESS_KEYS.grants(organizationId),
          queryFn: () => listAppGrants(organizationId),
        },
        ...kazanSettingsQueries(organizationId),
      ];
    case "kazanSettings":
      return kazanSettingsQueries(organizationId);
  }
}

/**
 * Best-effort prefetch of what a section page of the current organization
 * reads on mount: the organization and the section's lists, under the keys of
 * the client hooks, for the session's default organization (the one the shell
 * and the API client use). Nothing is fetched without a default organization,
 * as the hooks wait for one. A refused or failed request is logged and left
 * out of the cache: the client then fetches it, and the organization gate and
 * the page's role rules decide what the user sees.
 */
export async function prefetchCurrentOrganization(
  queryClient: QueryClient,
  section: OrganizationSection
): Promise<void> {
  const organizationId = (await auth())?.user?.defaultOrganizationId;
  if (!organizationId) return;

  const queries: OrganizationQuery[] = [
    {
      queryKey: ORGANIZATION_KEYS.detail(organizationId),
      queryFn: () => getOrganization(organizationId),
    },
    ...sectionQueries(organizationId, section),
  ];

  await Promise.all(
    queries.map(async ({ queryKey, queryFn }) => {
      try {
        queryClient.setQueryData(queryKey, await queryFn());
      } catch (error) {
        console.error(
          `[${section}-page] prefetch of ${queryKey.join("/")} failed, client will refetch:`,
          error
        );
      }
    })
  );
}

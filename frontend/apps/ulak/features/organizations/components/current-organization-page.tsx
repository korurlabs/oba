"use client";

import { useTranslations } from "next-intl";
import { Link } from "@oba/shared/libs/i18n/navigation";
import { PageHeading } from "@oba/ui/sky/page-heading";
import { EmptyState, TableLoading } from "@oba/ui/sky/page-states";
import { useGetMe } from "@oba/shared/features/users/hooks/use-get-me";
import type { OrganizationDetail } from "@oba/shared/features/organizations/schemas";
import { useGetOrganization } from "@/features/organizations/hooks/use-organizations";
import { OrganizationDetailForm } from "@/features/organizations/components/organization-detail-form";
import { OrganizationEmailPolicyCard } from "@/features/organizations/components/organization-email-policy-card";
import { MembersTab } from "@/features/organizations/components/organization-members-tab";
import { InvitationsTab } from "@/features/organizations/components/organization-invitations-tab";
import { LegalEntitiesTab } from "@/features/organizations/components/organization-legal-entities-tab";
import { GroupsTab } from "@/features/organizations/components/organization-groups-tab";
import { AccessTab } from "@/features/organizations/components/organization-access-tab";
import { AgentsTab } from "@/features/agents/components/organization-agents-tab";
import { DevicesTab } from "@/features/devices/components/devices-tab";
import { DeviceDetailView } from "@/features/devices/components/device-detail-view";
import { DeviceBaselineForm } from "@/features/devices/components/device-baseline-form";
import { DevicesTabs } from "@/features/devices/components/devices-tabs";
import { IntegrationsTab } from "@/features/integrations/components/integrations-tab";
import { AzureConnectionsTab } from "@/features/integrations/components/azure-connections-tab";
import { AppleConnectionTab } from "@/features/integrations/components/apple-connection-tab";
import { CloudflareConnectionTab } from "@/features/integrations/components/cloudflare-connection-tab";
import { OrganizationLoadError } from "@/features/organizations/components/organization-load-error";
import { AppSettingsOverview } from "@/features/app-settings/components/app-settings-overview";
import { KazanSettingsSection } from "@/features/app-settings/components/kazan-settings-section";
import { SettingsTabs } from "@/components/layout/settings-tabs";
import { useOrganizationId } from "@/hooks/use-organization-id";

/** The Ulak pages that administer one part of the current organization. */
export type OrganizationSection =
  | "agents"
  | "humans"
  | "groups"
  | "legalEntities"
  | "devices"
  | "device"
  | "devicePolicy"
  | "access"
  | "invitations"
  | "integrations"
  | "azureIntegration"
  | "appleIntegration"
  | "cloudflareIntegration"
  | "settings"
  | "appSettings"
  | "kazanSettings";

/** Menu label of each section, under the `sidebar` messages. */
const SECTION_TITLE_KEYS = {
  agents: "agents",
  humans: "humans",
  groups: "groups",
  legalEntities: "legalEntities",
  devices: "devices",
  device: "devices",
  devicePolicy: "devices",
  access: "access",
  invitations: "invitations",
  integrations: "integrations",
  azureIntegration: "azureIntegration",
  appleIntegration: "appleIntegration",
  cloudflareIntegration: "cloudflareIntegration",
  settings: "organizationSettings",
  appSettings: "organizationSettings",
  kazanSettings: "organizationSettings",
} as const satisfies Record<OrganizationSection, string>;

/** The sections whose data the API lets only an OWNER or ADMIN read. */
const ADMIN_ONLY_SECTIONS: readonly OrganizationSection[] = [
  "agents",
  "groups",
  "devices",
  "device",
  "devicePolicy",
  "access",
  "appSettings",
  "integrations",
  "azureIntegration",
  "appleIntegration",
  "cloudflareIntegration",
];

/**
 * The line on what the section holds, for the sections whose purpose the
 * menu label alone does not tell.
 */
const SECTION_DESCRIPTION_KEYS: Partial<
  Record<
    OrganizationSection,
    "agents.description" | "organization.access.description" | "appSettings.overview.description"
  >
> = {
  agents: "agents.description",
  access: "organization.access.description",
  appSettings: "appSettings.overview.description",
};

/**
 * The heading of a section that is one page below its menu entry, in place of
 * the menu label, such as one app's settings below Organization settings.
 */
const SECTION_HEADING_KEYS: Partial<
  Record<OrganizationSection, "appSettings.kazan.title" | "devices.detail.title">
> = {
  kazanSettings: "appSettings.kazan.title",
  device: "devices.detail.title",
};

/** The page a section below its menu entry leads back to, and the back link's text. */
const SECTION_BACK: Partial<
  Record<
    OrganizationSection,
    { href: string; labelKey: "appSettings.back" | "devices.detail.back" }
  >
> = {
  kazanSettings: { href: "/settings/apps", labelKey: "appSettings.back" },
  device: { href: "/devices", labelKey: "devices.detail.back" },
};

/** The sections under the Organization settings tab row, one tab each. */
const TABBED_SECTIONS: ReadonlySet<OrganizationSection> = new Set(["settings", "appSettings"]);

/** The sections under the Devices tab row, one tab each. */
const DEVICES_TABBED_SECTIONS: ReadonlySet<OrganizationSection> = new Set([
  "devices",
  "devicePolicy",
]);

/**
 * One section of the organization chosen in the header, under a heading with
 * the page's name, the organization's name, and for some sections a line on
 * what the section holds.
 *
 * OWNER and ADMIN get edit controls. Agents, Groups, Devices, a device, the device policy, Access,
 * App settings and the integrations
 * answer not found to anyone else, and Legal entities to a GUEST, because the API lets only those
 * roles read them. The role comes from the current-user ("me") query: while it
 * loads the skeleton shows, and when no user could be loaded an error with a
 * retry replaces the section, so "role unknown" never renders as "read-only".
 * A failed background refetch keeps the cached user, whose role is still known.
 *
 * The page's server component prefetches the organization and the section's
 * lists, so the first paint needs no client request.
 */
export function CurrentOrganizationPage({
  section,
  deviceId,
}: {
  section: OrganizationSection;
  /** The Mac the device section shows. */
  deviceId?: string;
}) {
  const t = useTranslations();
  const organizationId = useOrganizationId();
  const {
    data: meResponse,
    isPending: isMePending,
    isError: isMeError,
    refetch: refetchMe,
  } = useGetMe();
  const {
    data: organizationResponse,
    isLoading: isOrganizationLoading,
    isError: isOrganizationError,
  } = useGetOrganization(organizationId);

  const currentRole = meResponse?.data?.organizations?.find(
    (organization) => organization.id === organizationId
  )?.role;
  const canEdit = currentRole === "OWNER" || currentRole === "ADMIN";
  const canReadLegalEntities = canEdit || currentRole === "MEMBER";
  const organization = organizationResponse?.data;
  const hasNoUser = isMeError && !meResponse;

  if (isOrganizationLoading || isMePending) {
    return <TableLoading label={t("organization.loadingOrganization")} />;
  }

  // Deleted, or the user lost access to it since the header chose it.
  if (!organizationId || isOrganizationError || !organization) {
    return (
      <EmptyState
        title={t("organization.notFound")}
        description={t("organization.notFoundDescription")}
      />
    );
  }

  const isHidden =
    !hasNoUser &&
    ((ADMIN_ONLY_SECTIONS.includes(section) && !canEdit) ||
      (section === "legalEntities" && !canReadLegalEntities));

  const descriptionKey = SECTION_DESCRIPTION_KEYS[section];
  const headingKey = SECTION_HEADING_KEYS[section];
  const back = SECTION_BACK[section];
  const showsBody = !hasNoUser && !isHidden;

  return (
    <div className="flex flex-col gap-6">
      <PageHeading
        title={headingKey ? t(headingKey) : t(`sidebar.${SECTION_TITLE_KEYS[section]}`)}
        back={back ? { href: back.href, label: t(back.labelKey) } : undefined}
        linkComponent={Link}
        description={
          <div className="flex flex-col gap-1">
            {organization.name && <p className="text-muted-foreground">{organization.name}</p>}
            {descriptionKey && showsBody && (
              <p className="text-muted-foreground text-sm">{t(descriptionKey)}</p>
            )}
          </div>
        }
      />

      {TABBED_SECTIONS.has(section) && <SettingsTabs />}
      {DEVICES_TABBED_SECTIONS.has(section) && <DevicesTabs />}

      {hasNoUser ? (
        <OrganizationLoadError onRetry={() => void refetchMe()} />
      ) : isHidden ? (
        <EmptyState
          title={t("errors.notFound.title")}
          description={t("errors.notFound.description")}
        />
      ) : (
        <SectionBody
          section={section}
          organizationId={organizationId}
          canEdit={canEdit}
          isOwner={currentRole === "OWNER"}
          organization={organization}
          deviceId={deviceId}
        />
      )}
    </div>
  );
}

function SectionBody({
  section,
  organizationId,
  canEdit,
  isOwner,
  organization,
  deviceId,
}: {
  section: OrganizationSection;
  organizationId: string;
  canEdit: boolean;
  isOwner: boolean;
  organization: OrganizationDetail;
  deviceId?: string;
}) {
  switch (section) {
    case "agents":
      return <AgentsTab organizationId={organizationId} />;
    case "humans":
      return <MembersTab organizationId={organizationId} canEdit={canEdit} />;
    case "groups":
      return <GroupsTab organizationId={organizationId} />;
    case "legalEntities":
      return <LegalEntitiesTab organizationId={organizationId} canEdit={canEdit} />;
    case "devices":
      return <DevicesTab organizationId={organizationId} />;
    case "device":
      return deviceId ? (
        <DeviceDetailView organizationId={organizationId} deviceId={deviceId} isOwner={isOwner} />
      ) : null;
    case "devicePolicy":
      return <DeviceBaselineForm organizationId={organizationId} isOwner={isOwner} />;
    case "access":
      return <AccessTab organizationId={organizationId} />;
    case "invitations":
      return (
        <InvitationsTab organizationId={organizationId} canEdit={canEdit} />
      );
    case "integrations":
      return <IntegrationsTab organizationId={organizationId} />;
    case "azureIntegration":
      return <AzureConnectionsTab organizationId={organizationId} />;
    case "appleIntegration":
      return <AppleConnectionTab organizationId={organizationId} />;
    case "cloudflareIntegration":
      return <CloudflareConnectionTab organizationId={organizationId} />;
    case "settings":
      return (
        <div className="flex flex-col gap-6">
          <OrganizationDetailForm
            organizationId={organizationId}
            orgData={organization}
            canEdit={canEdit}
          />
          {canEdit && <OrganizationEmailPolicyCard organizationId={organizationId} />}
        </div>
      );
    case "appSettings":
      return <AppSettingsOverview organizationId={organizationId} />;
    case "kazanSettings":
      return <KazanSettingsSection organizationId={organizationId} canEdit={canEdit} />;
  }
}

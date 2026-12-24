import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { renderToStaticMarkup } from "react-dom/server";
import en from "@/locales/en.json";
import type { OrganizationSection } from "./current-organization-page";

// The current organization, the current user, the organization detail and the
// section bodies are fixed values or stand-ins that show which props they got;
// the page's own rules, its heading and the messages are real.
type Role = "OWNER" | "ADMIN" | "MEMBER" | "GUEST";
type MeState = {
  data?: { data?: { organizations?: Array<{ id: string; role: Role }> } };
  isPending: boolean;
  isError: boolean;
};
type OrganizationState = {
  data?: { data?: { name: string | null } };
  isLoading: boolean;
  isError: boolean;
};

let organizationId: string | null;
let pathname: string;
let me: MeState;
let organization: OrganizationState;

const actualId = { ...(await import("@/hooks/use-organization-id")) };
const actualGetMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualOrganizations = {
  ...(await import("@/features/organizations/hooks/use-organizations")),
};
const actualMembers = { ...(await import("./organization-members-tab")) };
const actualGroups = { ...(await import("./organization-groups-tab")) };
const actualLegal = { ...(await import("./organization-legal-entities-tab")) };
const actualAccess = { ...(await import("./organization-access-tab")) };
const actualInvitations = { ...(await import("./organization-invitations-tab")) };
const actualDetail = { ...(await import("./organization-detail-form")) };
const actualEmailPolicy = { ...(await import("./organization-email-policy-card")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualOverview = {
  ...(await import("@/features/app-settings/components/app-settings-overview")),
};
const actualKazanSettings = {
  ...(await import("@/features/app-settings/components/kazan-settings-section")),
};
const actualAgents = {
  ...(await import("@/features/agents/components/organization-agents-tab")),
};
const actualIntegrations = {
  ...(await import("@/features/integrations/components/integrations-tab")),
};
const actualAzure = {
  ...(await import("@/features/integrations/components/azure-connections-tab")),
};
const actualCloudflare = {
  ...(await import("@/features/integrations/components/cloudflare-connection-tab")),
};
const actualApple = {
  ...(await import("@/features/integrations/components/apple-connection-tab")),
};
const actualDeviceDetail = {
  ...(await import("@/features/devices/components/device-detail-view")),
};
const actualDevicesTab = {
  ...(await import("@/features/devices/components/devices-tab")),
};
const actualBaselineForm = {
  ...(await import("@/features/devices/components/device-baseline-form")),
};

function body(name: string) {
  return function Body(props: { canEdit?: boolean; currentUserRole?: string }) {
    return (
      <div
        data-body={name}
        data-can-edit={String(props.canEdit)}
        data-role={props.currentUserRole}
      />
    );
  };
}

// The settings tab row reads the path and pushes on the router, which a
// static render has not mounted.
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  usePathname: () => pathname,
  useRouter: () => ({ push: () => undefined }),
}));
mock.module("@/hooks/use-organization-id", () => ({
  ...actualId,
  useOrganizationId: () => organizationId,
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualGetMe,
  useGetMe: () => ({ ...me, refetch: async () => undefined }),
}));
mock.module("@/features/organizations/hooks/use-organizations", () => ({
  ...actualOrganizations,
  useGetOrganization: () => organization,
}));
mock.module("./organization-members-tab", () => ({ ...actualMembers, MembersTab: body("humans") }));
mock.module("./organization-groups-tab", () => ({ ...actualGroups, GroupsTab: body("groups") }));
mock.module("./organization-legal-entities-tab", () => ({
  ...actualLegal,
  LegalEntitiesTab: body("legalEntities"),
}));
mock.module("./organization-access-tab", () => ({ ...actualAccess, AccessTab: body("access") }));
mock.module("./organization-invitations-tab", () => ({
  ...actualInvitations,
  InvitationsTab: body("invitations"),
}));
mock.module("./organization-detail-form", () => ({
  ...actualDetail,
  OrganizationDetailForm: body("settings"),
}));
mock.module("./organization-email-policy-card", () => ({
  ...actualEmailPolicy,
  OrganizationEmailPolicyCard: body("emailPolicy"),
}));
mock.module("@/features/agents/components/organization-agents-tab", () => ({
  ...actualAgents,
  AgentsTab: body("agents"),
}));
mock.module("@/features/integrations/components/integrations-tab", () => ({
  ...actualIntegrations,
  IntegrationsTab: body("integrations"),
}));
mock.module("@/features/integrations/components/azure-connections-tab", () => ({
  ...actualAzure,
  AzureConnectionsTab: body("azureIntegration"),
}));
mock.module("@/features/integrations/components/apple-connection-tab", () => ({
  ...actualApple,
  AppleConnectionTab: body("appleIntegration"),
}));
mock.module("@/features/integrations/components/cloudflare-connection-tab", () => ({
  ...actualCloudflare,
  CloudflareConnectionTab: body("cloudflareIntegration"),
}));
mock.module("@/features/devices/components/device-detail-view", () => ({
  ...actualDeviceDetail,
  DeviceDetailView: (props: { deviceId: string; isOwner?: boolean }) => (
    <div data-body="device" data-device-id={props.deviceId} data-is-owner={String(props.isOwner)} />
  ),
}));
mock.module("@/features/devices/components/devices-tab", () => ({
  ...actualDevicesTab,
  DevicesTab: body("devices"),
}));
mock.module("@/features/devices/components/device-baseline-form", () => ({
  ...actualBaselineForm,
  DeviceBaselineForm: (props: { isOwner: boolean }) => (
    <div data-body="devicePolicy" data-is-owner={String(props.isOwner)} />
  ),
}));
mock.module("@/features/app-settings/components/app-settings-overview", () => ({
  ...actualOverview,
  AppSettingsOverview: body("appSettings"),
}));
mock.module("@/features/app-settings/components/kazan-settings-section", () => ({
  ...actualKazanSettings,
  KazanSettingsSection: body("kazanSettings"),
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@/hooks/use-organization-id", () => actualId);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualGetMe);
  mock.module("@/features/organizations/hooks/use-organizations", () => actualOrganizations);
  mock.module("./organization-members-tab", () => actualMembers);
  mock.module("./organization-groups-tab", () => actualGroups);
  mock.module("./organization-legal-entities-tab", () => actualLegal);
  mock.module("./organization-access-tab", () => actualAccess);
  mock.module("./organization-invitations-tab", () => actualInvitations);
  mock.module("./organization-detail-form", () => actualDetail);
  mock.module("./organization-email-policy-card", () => actualEmailPolicy);
  mock.module("@/features/agents/components/organization-agents-tab", () => actualAgents);
  mock.module("@/features/integrations/components/integrations-tab", () => actualIntegrations);
  mock.module("@/features/integrations/components/azure-connections-tab", () => actualAzure);
  mock.module("@/features/integrations/components/apple-connection-tab", () => actualApple);
  mock.module(
    "@/features/integrations/components/cloudflare-connection-tab",
    () => actualCloudflare
  );
  mock.module("@/features/devices/components/device-detail-view", () => actualDeviceDetail);
  mock.module("@/features/devices/components/devices-tab", () => actualDevicesTab);
  mock.module("@/features/devices/components/device-baseline-form", () => actualBaselineForm);
  mock.module("@/features/app-settings/components/app-settings-overview", () => actualOverview);
  mock.module(
    "@/features/app-settings/components/kazan-settings-section",
    () => actualKazanSettings
  );
});

const { CurrentOrganizationPage } = await import("./current-organization-page");

const SECTIONS: Array<{ section: OrganizationSection; title: string }> = [
  { section: "agents", title: en.sidebar.agents },
  { section: "humans", title: en.sidebar.humans },
  { section: "groups", title: en.sidebar.groups },
  { section: "legalEntities", title: en.sidebar.legalEntities },
  { section: "access", title: en.sidebar.access },
  { section: "invitations", title: en.sidebar.invitations },
  { section: "integrations", title: en.sidebar.integrations },
  { section: "azureIntegration", title: en.sidebar.azureIntegration },
  { section: "appleIntegration", title: en.sidebar.appleIntegration },
  { section: "cloudflareIntegration", title: en.sidebar.cloudflareIntegration },
  { section: "settings", title: en.sidebar.organizationSettings },
  { section: "appSettings", title: en.sidebar.organizationSettings },
  { section: "kazanSettings", title: en.appSettings.kazan.title },
];

function render(section: OrganizationSection, deviceId?: string): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <CurrentOrganizationPage section={section} deviceId={deviceId} />
    </NextIntlClientProvider>
  );
}

function asRole(role: Role | null): MeState {
  return {
    data: { data: { organizations: role ? [{ id: "org-1", role }] : [] } },
    isPending: false,
    isError: false,
  };
}

const NOT_FOUND = en.errors.notFound.title;

beforeEach(() => {
  organizationId = "org-1";
  pathname = "/settings";
  me = asRole("OWNER");
  organization = { data: { data: { name: "Korur" } }, isLoading: false, isError: false };
});

describe("CurrentOrganizationPage sections", () => {
  for (const { section, title } of SECTIONS) {
    test(`${section} shows its heading, the organization name and its body to an OWNER`, () => {
      const html = render(section);
      expect(html).toContain(`<h1 class="break-words">${title}</h1>`);
      expect(html).toContain("Korur");
      expect(html).toContain(`data-body="${section}"`);
      expect(html).not.toContain(NOT_FOUND);
    });
  }

  test("agents and access say in the heading what the section holds, under the organization", () => {
    const agents = render("agents");
    expect(agents).toMatch(/<h1[^>]*>[^<]*<\/h1><div[^>]*><p[^>]*>Korur<\/p><p[^>]*>/);
    expect(agents).toContain(en.agents.description);
    expect(render("access")).toContain(en.organization.access.description);
    expect(render("humans")).not.toContain(en.agents.description);
  });

  test("a hidden section keeps the organization name but not the section's description", () => {
    me = asRole("MEMBER");
    const html = render("agents");
    expect(html).toContain("Korur");
    expect(html).not.toContain(en.agents.description);
  });

  for (const section of [
    "agents",
    "groups",
    "access",
    "appSettings",
    "integrations",
    "azureIntegration",
    "appleIntegration",
    "cloudflareIntegration",
  ] as const) {
    test(`${section} answers not found for a MEMBER and a GUEST, without its body`, () => {
      for (const role of ["MEMBER", "GUEST"] as const) {
        me = asRole(role);
        const html = render(section);
        expect(html).toContain(NOT_FOUND);
        expect(html).not.toContain("data-body");
      }
    });

    test(`${section} shows to an ADMIN`, () => {
      me = asRole("ADMIN");
      expect(render(section)).toContain(`data-body="${section}"`);
    });
  }

  test("legal entities show to a MEMBER, read-only, and are not found for a GUEST", () => {
    me = asRole("MEMBER");
    const member = render("legalEntities");
    expect(member).toContain('data-body="legalEntities"');
    expect(member).toContain('data-can-edit="false"');
    me = asRole("GUEST");
    const guest = render("legalEntities");
    expect(guest).toContain(NOT_FOUND);
    expect(guest).not.toContain("data-body");
  });

  for (const section of ["humans", "invitations", "settings", "kazanSettings"] as const) {
    test(`${section} shows read-only to a MEMBER`, () => {
      me = asRole("MEMBER");
      const html = render(section);
      expect(html).toContain(`data-body="${section}"`);
      expect(html).toContain('data-can-edit="false"');
    });
  }

  test("the e-mail policy card shows in settings to an OWNER and an ADMIN, never to a MEMBER or GUEST", () => {
    for (const role of ["OWNER", "ADMIN"] as const) {
      me = asRole(role);
      expect(render("settings")).toContain('data-body="emailPolicy"');
    }
    for (const role of ["MEMBER", "GUEST"] as const) {
      me = asRole(role);
      expect(render("settings")).not.toContain('data-body="emailPolicy"');
    }
  });

  test("only an OWNER gets the device actions; an ADMIN sees the Mac without them", () => {
    const owner = render("device", "device-1");
    expect(owner).toContain('data-device-id="device-1"');
    expect(owner).toContain('data-is-owner="true"');
    me = asRole("ADMIN");
    const admin = render("device", "device-1");
    expect(admin).toContain('data-device-id="device-1"');
    expect(admin).toContain('data-is-owner="false"');
  });

  test("the device policy is editable only for an OWNER, read-only for an ADMIN, hidden for a MEMBER", () => {
    expect(render("devicePolicy")).toContain('data-is-owner="true"');
    me = asRole("ADMIN");
    expect(render("devicePolicy")).toContain('data-is-owner="false"');
    me = asRole("MEMBER");
    const member = render("devicePolicy");
    expect(member).toContain(NOT_FOUND);
    expect(member).not.toContain('data-body="devicePolicy"');
  });

  test("an OWNER or ADMIN gets edit controls", () => {
    expect(render("humans")).toContain('data-can-edit="true"');
    me = asRole("ADMIN");
    expect(render("humans")).toContain('data-can-edit="true"');
  });

  test("the invitations body needs no role: an invitation never offers OWNER, whoever invites", () => {
    me = asRole("OWNER");
    const html = render("invitations");
    expect(html).toContain('data-can-edit="true"');
    expect(html).not.toContain("data-role=");
  });

  test("a user without a role in the organization sees hidden sections as not found", () => {
    me = asRole(null);
    expect(render("groups")).toContain(NOT_FOUND);
    expect(render("legalEntities")).toContain(NOT_FOUND);
  });
});

describe("CurrentOrganizationPage devices tab row", () => {
  const TAB_ROW = `aria-label="${en.devices.tabs.label}"`;

  test("the device list shows the Devices and Policy tabs with Devices marked", () => {
    pathname = "/devices";
    const html = render("devices");
    expect(html).toContain('data-body="devices"');
    expect(html).toContain(TAB_ROW);
    expect(html).toMatch(/aria-selected="true"[^>]*>Devices</);
    expect(html).toMatch(/aria-selected="false"[^>]*>Policy</);
  });

  test("the policy page shows the Devices and Policy tabs with Policy marked", () => {
    pathname = "/devices/policy";
    const html = render("devicePolicy");
    expect(html).toContain(TAB_ROW);
    expect(html).toMatch(/aria-selected="false"[^>]*>Devices</);
    expect(html).toMatch(/aria-selected="true"[^>]*>Policy</);
  });

  test("a device page and the settings sections show no devices tab row", () => {
    for (const section of ["device", "settings", "access"] as const) {
      expect(render(section, "device-1")).not.toContain(TAB_ROW);
    }
  });
});

describe("CurrentOrganizationPage settings tab row and back link", () => {
  const TAB_ROW = `aria-label="${en.settingsTabs.label}"`;

  test("settings and app settings show the tab row, with the page in view marked", () => {
    const settings = render("settings");
    expect(settings).toContain(TAB_ROW);
    expect(settings).toContain(en.settingsTabs.organization);
    expect(settings).toContain(en.settingsTabs.apps);
    expect(settings).toMatch(/aria-selected="true"[^>]*>Organization</);

    pathname = "/settings/apps";
    const apps = render("appSettings");
    expect(apps).toContain(TAB_ROW);
    expect(apps).toMatch(/aria-selected="true"[^>]*>Apps</);
  });

  test("the other sections and the Kazan page show no tab row", () => {
    for (const section of ["agents", "humans", "access", "kazanSettings"] as const) {
      expect(render(section)).not.toContain(TAB_ROW);
    }
  });

  test("app settings answer not found to a MEMBER under the same tab row", () => {
    me = asRole("MEMBER");
    const html = render("appSettings");
    expect(html).toContain(NOT_FOUND);
    expect(html).toContain(TAB_ROW);
  });

  test("the Kazan page leads back to App settings above its own heading", () => {
    const html = render("kazanSettings");
    expect(html).toContain('href="/settings/apps"');
    expect(html).toContain(en.appSettings.back);
    expect(html.indexOf(en.appSettings.back)).toBeLessThan(html.indexOf("<h1"));
  });

  test("no other section has a back link", () => {
    for (const section of ["settings", "appSettings", "access"] as const) {
      expect(render(section)).not.toContain(en.appSettings.back);
    }
  });

  test("app settings describe themselves under the organization name", () => {
    expect(render("appSettings")).toContain(en.appSettings.overview.description);
    expect(render("kazanSettings")).not.toContain(en.appSettings.overview.description);
  });
});

describe("CurrentOrganizationPage states", () => {
  test("shows the loading state while the organization loads", () => {
    organization = { isLoading: true, isError: false };
    const html = render("humans");
    expect(html).toContain(en.organization.loadingOrganization);
    expect(html).not.toContain("data-body");
  });

  test("shows the loading state while the user loads, so a role is never guessed", () => {
    me = { isPending: true, isError: false };
    const html = render("groups");
    expect(html).toContain(en.organization.loadingOrganization);
    expect(html).not.toContain(NOT_FOUND);
  });

  test("answers organization not found without an organization id", () => {
    organizationId = null;
    organization = { isLoading: false, isError: false };
    const html = render("humans");
    expect(html).toContain(en.organization.notFound);
    expect(html).not.toContain("data-body");
  });

  test("answers organization not found when the organization failed to load", () => {
    organization = { isLoading: false, isError: true };
    expect(render("humans")).toContain(en.organization.notFound);
  });

  test("replaces the section with a load error and retry when no user could be loaded", () => {
    me = { isPending: false, isError: true };
    const html = render("groups");
    expect(html).toContain(en.errors.somethingWentWrong);
    expect(html).toContain(en.errors.tryAgain);
    expect(html).not.toContain("data-body");
    expect(html).not.toContain(NOT_FOUND);
  });

  test("keeps the section when a refetch of the cached user failed", () => {
    me = { ...asRole("OWNER"), isError: true };
    expect(render("groups")).toContain('data-body="groups"');
  });
});

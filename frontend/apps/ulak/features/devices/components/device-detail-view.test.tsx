import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import type { DeviceDetail } from "../schemas";

// The device hook is replaced by a fixed answer; the profile status, the
// command history and the owner dialog are stubs, so the test reads the view's
// states and details. The findings panel is a stub as well.
type DeviceResult = { data?: { data: DeviceDetail }; isLoading: boolean; error: Error | null };
let result: DeviceResult;

const actualIntl = { ...(await import("next-intl")) };
const actualHooks = { ...(await import("../hooks/use-device")) };
const actualCommands = { ...(await import("./device-commands")) };
const actualProfiles = { ...(await import("./device-profiles")) };
const actualFindings = { ...(await import("./device-findings")) };
const actualDialog = { ...(await import("./device-owner-dialog")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };
const actualLoadError = {
  ...(await import("@/features/organizations/components/organization-load-error")),
};

mock.module("next-intl", () => ({
  ...actualIntl,
  useLocale: () => "en",
  useTranslations: () => (key: string, values?: Record<string, string>) =>
    values ? `${key}:${JSON.stringify(values)}` : key,
}));
mock.module("../hooks/use-device", () => ({
  ...actualHooks,
  useDevice: () => ({ ...result, refetch: () => undefined }),
}));
mock.module("./device-commands", () => ({
  ...actualCommands,
  DeviceCommands: () => <p>commands</p>,
}));
mock.module("./device-profiles", () => ({
  ...actualProfiles,
  DeviceProfiles: () => <p>profiles</p>,
}));
mock.module("./device-findings", () => ({
  ...actualFindings,
  DeviceFindings: () => <p>findings</p>,
}));
mock.module("./device-owner-dialog", () => ({
  ...actualDialog,
  DeviceOwnerDialog: () => null,
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDateFormat,
  useDateFormat: () => ({
    formatDateTime: (value: string) => `at(${value})`,
    formatDate: (value: string) => `on(${value})`,
  }),
}));
mock.module("@/features/organizations/components/organization-load-error", () => ({
  ...actualLoadError,
  OrganizationLoadError: () => <p>load-error</p>,
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("../hooks/use-device", () => actualHooks);
  mock.module("./device-commands", () => actualCommands);
  mock.module("./device-profiles", () => actualProfiles);
  mock.module("./device-findings", () => actualFindings);
  mock.module("./device-owner-dialog", () => actualDialog);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
  mock.module("@/features/organizations/components/organization-load-error", () => actualLoadError);
});

const { DeviceDetailView } = await import("./device-detail-view");

const device: DeviceDetail = {
  id: "dev-1",
  serialNumber: "C02XG2JHJG5J",
  udid: "00008112-000A1C2E3F4B5C6D",
  name: "Design MacBook",
  model: "Mac14,2",
  osVersion: "15.2",
  osBuild: "24C101",
  owner: null,
  suggestedOwnerEmail: "ada@example.com",
  status: "ENROLLED",
  lastCheckInAt: "2026-12-20T09:15:00Z",
  createdAt: "2026-12-19T10:00:00Z",
  activeEnrollment: {
    id: "enr-1",
    enrolledAt: "2026-12-20T08:00:00Z",
    certificateNotAfter: "2027-12-20T00:00:00Z",
    awaitingConfiguration: false,
  },
  security: {
    fileVaultEnabled: true,
    firewallEnabled: false,
    systemIntegrityProtectionEnabled: null,
    collectedAt: "2026-12-20T09:01:05Z",
  },
  belowMinimumMacos: false,
  fileVaultKeyMissing: false,
  update: null,
};

const render = () =>
  renderToStaticMarkup(<DeviceDetailView organizationId="org-1" deviceId="dev-1" />);

beforeEach(() => {
  result = { data: { data: device }, isLoading: false, error: null };
});

describe("DeviceDetailView", () => {
  test("shows the details, the suggested owner, the enrollment and the history", () => {
    const html = render();

    expect(html).toContain("C02XG2JHJG5J");
    expect(html).toContain(
      "detail.osVersionBuild:{&quot;version&quot;:&quot;15.2&quot;,&quot;build&quot;:&quot;24C101&quot;}"
    );
    expect(html).toContain("suggestedOwner:{&quot;email&quot;:&quot;ada@example.com&quot;}");
    expect(html).toContain("detail.assignOwner");
    expect(html).toContain("at(2026-12-20T09:15:00Z)");
    expect(html).toContain("on(2027-12-20T00:00:00Z)");
    expect(html).toContain("findings");
    expect(html).toContain("profiles");
    expect(html).toContain("commands");
  });

  test("shows the security state the Mac reported", () => {
    const html = render();
    expect(html).toContain("items.fileVault");
    expect(html).toContain("at(2026-12-20T09:01:05Z)");
  });

  test("shows the update state beside the security state", () => {
    expect(render()).toContain("device-update-title");
  });

  test("flags a macOS version below the minimum, and only then", () => {
    expect(render()).not.toContain("detail.belowMinimumMacos");

    result.data = { data: { ...device, belowMinimumMacos: true } };
    expect(render()).toContain("detail.belowMinimumMacos");

    result.data = { data: { ...device, belowMinimumMacos: null } };
    expect(render()).not.toContain("detail.belowMinimumMacos");
  });

  test("names the assigned owner and offers to change it", () => {
    result.data = {
      data: {
        ...device,
        owner: { id: "user-1", firstName: "Ada", lastName: "Lovelace", email: "ada@example.com" },
      },
    };

    const html = render();
    expect(html).toContain("Ada Lovelace");
    expect(html).toContain("detail.changeOwner");
  });

  test("reads a Mac without inventory or enrollment as not reported", () => {
    result.data = {
      data: {
        ...device,
        name: null,
        osVersion: null,
        osBuild: null,
        lastCheckInAt: null,
        activeEnrollment: null,
      },
    };

    const html = render();
    expect(html).toContain("notReported");
    expect(html).toContain("neverCheckedIn");
    expect(html).toContain("detail.noEnrollment");
    expect(html).not.toContain("detail.certificateNotAfter");
  });

  test("shows the loading, not-found and error states", () => {
    result = { isLoading: true, error: null };
    expect(render()).toContain("detail.loading");

    result = {
      isLoading: false,
      error: new ApiError("Not found", { status: 404, code: "DEV_NOT_001" }),
    };
    expect(render()).toContain("detail.notFound");

    result = { isLoading: false, error: new ApiError("Boom", { status: 500 }) };
    expect(render()).toContain("load-error");
  });

  test("warns when FileVault is on and Ulak holds no recovery key", () => {
    result.data = { data: { ...device, fileVaultKeyMissing: true } };

    const html = render();
    // The translator stub drops the namespace, so the notice's keys read bare.
    expect(html).toContain(">title<");
    expect(html).toContain(">description<");
  });

  test("shows no key warning when the key is held or FileVault is not reported", () => {
    expect(render()).not.toContain(">description<");

    result.data = { data: { ...device, fileVaultKeyMissing: null } };
    expect(render()).not.toContain(">description<");
  });

  test("offers the device actions to an owner only", () => {
    expect(render()).not.toContain("reveal.button");

    const html = renderToStaticMarkup(
      <DeviceDetailView organizationId="org-1" deviceId="dev-1" isOwner />
    );
    expect(html).toContain("reveal.button");
  });
});

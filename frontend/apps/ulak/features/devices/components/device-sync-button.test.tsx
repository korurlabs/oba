import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceDetail } from "../schemas";

// The translator echoes its key and the mutation is a still one, so the test
// reads the label and whether the button can be pressed.
const actualIntl = { ...(await import("next-intl")) };
const actualHooks = { ...(await import("../hooks/use-device-actions")) };
let isPending = false;

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("../hooks/use-device-actions", () => ({
  ...actualHooks,
  useSyncDevice: () => ({ isPending, mutate: () => undefined }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("../hooks/use-device-actions", () => actualHooks);
});

const { DeviceSyncButton } = await import("./device-sync-button");

const device: DeviceDetail = {
  id: "dev-1",
  serialNumber: "C02XG2JHJG5J",
  udid: null,
  name: null,
  model: null,
  osVersion: null,
  osBuild: null,
  owner: null,
  suggestedOwnerEmail: null,
  status: "ENROLLED",
  lastCheckInAt: null,
  createdAt: "2026-12-19T10:00:00Z",
  activeEnrollment: {
    id: "enr-1",
    enrolledAt: null,
    certificateNotAfter: "2027-12-20T00:00:00Z",
    awaitingConfiguration: false,
  },
};

const render = (shown: DeviceDetail) =>
  renderToStaticMarkup(<DeviceSyncButton organizationId="org-1" device={shown} />);

describe("DeviceSyncButton", () => {
  test("offers a sync to an enrolled Mac without a confirmation", () => {
    isPending = false;
    const html = render(device);

    expect(html).toContain("button");
    expect(html).not.toContain(`disabled=""`);
  });

  test("holds the sync back for a Mac without an active enrollment", () => {
    isPending = false;
    const html = render({ ...device, activeEnrollment: null });

    expect(html).toContain(`disabled=""`);
    expect(html).toContain("needsEnrollment");
  });

  test("shows the request in flight and blocks a second press", () => {
    isPending = true;
    const html = render(device);

    expect(html).toContain("sending");
    expect(html).toContain(`disabled=""`);
  });
});

import { afterAll, describe, expect, mock, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceDetail } from "../schemas";

// The translator echoes its key, so the test reads which actions are offered.
const actualIntl = { ...(await import("next-intl")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
});

const { DeviceActions } = await import("./device-actions");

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
  security: null,
  belowMinimumMacos: null,
  fileVaultKeyMissing: false,
  update: null,
};

const render = (shown: DeviceDetail) =>
  renderToStaticMarkup(<DeviceActions organizationId="org-1" device={shown} />);

describe("DeviceActions", () => {
  test("offers every action to an enrolled Mac with no dialog open", () => {
    const html = render(device);

    for (const label of ["lock.button", "erase.button", "retire.button", "reveal.button"]) {
      expect(html).toContain(label);
    }
    expect(html).not.toContain(`disabled=""`);
    expect(html).not.toContain("needsEnrollment");
  });

  test("holds back the commands of a Mac without an active enrollment but still reveals", () => {
    const html = render({ ...device, activeEnrollment: null });

    expect(html.match(/disabled=""/g)?.length).toBe(3);
    expect(html).toContain("needsEnrollment");
    expect(html).toContain("reveal.button");
  });
});

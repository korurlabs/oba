import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceDetail } from "../schemas";

// A static render cannot click. The translator echoes its key, the button
// keeps its props so the test can press it, the dialog is a marker, and the
// open state is recorded when set and can be started open, so the test reads
// both the press and what an open state renders.
type ButtonProps = { children?: ReactNode; disabled?: boolean; onClick?: () => void };

const buttons: ButtonProps[] = [];
const openRequests: unknown[] = [];
let startOpen: boolean | undefined;

const actualReact = { ...(await import("react")) };
const actualIntl = { ...(await import("next-intl")) };
const actualButton = { ...(await import("@oba/ui/sky/button")) };
const actualDialog = { ...(await import("./device-sync-dialog")) };

mock.module("react", () => ({
  ...actualReact,
  useState: <T,>(initial: T) => {
    const [value] = actualReact.useState(startOpen ?? initial);
    return [value, (next: unknown) => void openRequests.push(next)];
  },
}));
mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("@oba/ui/sky/button", () => ({
  ...actualButton,
  Button: (props: ButtonProps) => {
    buttons.push(props);
    return <button disabled={props.disabled}>{props.children}</button>;
  },
}));
mock.module("./device-sync-dialog", () => ({
  ...actualDialog,
  DeviceSyncDialog: () => <div>sync-dialog</div>,
}));

afterAll(() => {
  mock.module("react", () => actualReact);
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/ui/sky/button", () => actualButton);
  mock.module("./device-sync-dialog", () => actualDialog);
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
  security: null,
  belowMinimumMacos: null,
  fileVaultKeyMissing: false,
  update: null,
};

const render = (shown: DeviceDetail) =>
  renderToStaticMarkup(<DeviceSyncButton organizationId="org-1" device={shown} />);

beforeEach(() => {
  buttons.length = 0;
  openRequests.length = 0;
  startOpen = undefined;
});

describe("DeviceSyncButton", () => {
  test("offers a sync to an enrolled Mac with the confirmation closed", () => {
    const html = render(device);

    expect(html).toContain("button");
    expect(html).not.toContain(`disabled=""`);
    expect(html).not.toContain("needsEnrollment");
    expect(html).not.toContain("sync-dialog");
  });

  test("pressing the button opens the confirmation", () => {
    render(device);

    buttons[0]?.onClick?.();

    expect(openRequests).toEqual([true]);
  });

  test("an open state shows the confirmation", () => {
    startOpen = true;
    const html = render(device);

    expect(html).toContain("sync-dialog");
  });

  test("a Mac without an active enrollment shows why the sync is unavailable", () => {
    const html = render({ ...device, activeEnrollment: null });

    expect(html).toContain(`disabled=""`);
    expect(html).toContain(`<p class="text-muted-foreground text-sm">needsEnrollment</p>`);
    expect(html).not.toContain("title=");
  });
});

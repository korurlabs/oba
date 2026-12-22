import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import messages from "../../../locales/en.json";
import type { DeviceDetail } from "../schemas";

// A static render cannot click. The buttons keep their props so the test can
// press them, the mutation records each refresh and runs its success callback,
// and the translator reads the English messages under the namespace asked for.
type ButtonProps = {
  children?: ReactNode;
  variant?: string;
  disabled?: boolean;
  onClick?: () => void;
};

const buttons: ButtonProps[] = [];
let refreshes = 0;
let closes = 0;
let isPending = false;

function translate(path: string, values?: Record<string, string>): string {
  let node: unknown = messages;
  for (const part of path.split(".")) {
    node = (node as Record<string, unknown> | undefined)?.[part];
  }
  if (typeof node !== "string") return path;
  return node.replace(/\{(\w+)\}/g, (_, name: string) => values?.[name] ?? name);
}

const actualIntl = { ...(await import("next-intl")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualButton = { ...(await import("@oba/ui/sky/button")) };
const actualActionHooks = { ...(await import("../hooks/use-device-actions")) };

const passThrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: (namespace: string) => (key: string, values?: Record<string, string>) =>
    translate(`${namespace}.${key}`, values),
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: passThrough,
  DialogContent: passThrough,
  DialogHeader: passThrough,
  DialogFooter: passThrough,
  DialogTitle: ({ children }: { children?: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children?: ReactNode }) => <p>{children}</p>,
}));
mock.module("@oba/ui/sky/button", () => ({
  ...actualButton,
  Button: (props: ButtonProps) => {
    buttons.push(props);
    return <button disabled={props.disabled}>{props.children}</button>;
  },
}));
mock.module("../hooks/use-device-actions", () => ({
  ...actualActionHooks,
  useSyncDevice: () => ({
    isPending,
    mutate: (_data: undefined, options?: { onSuccess?: () => void }) => {
      refreshes += 1;
      options?.onSuccess?.();
    },
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@oba/ui/sky/button", () => actualButton);
  mock.module("../hooks/use-device-actions", () => actualActionHooks);
});

const { DeviceSyncDialog } = await import("./device-sync-dialog");

const texts = messages.devices.actions;

const device = { id: "dev-1", serialNumber: "C02XG2JHJG5J" } as DeviceDetail;

const render = () =>
  renderToStaticMarkup(
    <DeviceSyncDialog organizationId="org-1" device={device} onClose={() => void (closes += 1)} />
  );

const buttonLabelled = (label: string) => buttons.find((button) => button.children === label);

beforeEach(() => {
  buttons.length = 0;
  refreshes = 0;
  closes = 0;
  isPending = false;
});

describe("DeviceSyncDialog", () => {
  test("says what the Mac is asked for, without a serial or reason field", () => {
    const html = render();

    expect(html).toContain(texts.sync.title);
    expect(html).toContain(texts.sync.description.replace("{serial}", device.serialNumber));
    expect(html).not.toContain("<input");
    expect(html).not.toContain("<textarea");
    expect(refreshes).toBe(0);
  });

  test("confirming asks for the refresh and closes", () => {
    render();

    buttonLabelled(texts.sync.confirm)?.onClick?.();

    expect(refreshes).toBe(1);
    expect(closes).toBe(1);
  });

  test("cancelling closes without asking for anything", () => {
    render();

    buttonLabelled(texts.cancel)?.onClick?.();

    expect(refreshes).toBe(0);
    expect(closes).toBe(1);
  });

  test("a running refresh says so and blocks both buttons", () => {
    isPending = true;
    const html = render();

    expect(html).toContain(texts.sync.sending);
    expect(html.match(/disabled=""/g)?.length).toBe(2);
  });
});

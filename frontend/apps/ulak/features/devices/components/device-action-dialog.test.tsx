import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import messages from "../../../locales/en.json";
import type { DeviceAction } from "../api";
import type { DeviceActionFormValues, DeviceDetail } from "../schemas";

// A static render cannot click. The dialog is driven through its seams:
// `useForm` is wrapped to keep the form and the submit the dialog binds, and
// the mutation hook records what it is asked to send and for which action.
// The translator reads the English messages under the namespace asked for.
type FormLike = {
  setValue: (name: keyof DeviceActionFormValues, value: string) => void;
  control: { _formState: { errors: Record<string, { message?: string }> } };
};

let form: FormLike;
let submit: () => Promise<void>;
const sent: { action: DeviceAction; data: unknown }[] = [];

function translate(path: string, values?: Record<string, string>): string {
  let node: unknown = messages;
  for (const part of path.split(".")) {
    node = (node as Record<string, unknown> | undefined)?.[part];
  }
  if (typeof node !== "string") return path;
  return node.replace(/\{(\w+)\}/g, (_, name: string) => values?.[name] ?? name);
}

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualActionHooks = { ...(await import("../hooks/use-device-actions")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: (namespace: string) => (key: string, values?: Record<string, string>) =>
    translate(`${namespace}.${key}`, values),
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (...args: Parameters<typeof actualHookForm.useForm>) => {
    const createdForm = actualHookForm.useForm(...args);
    form = createdForm as unknown as FormLike;
    const handleSubmit = createdForm.handleSubmit;
    createdForm.handleSubmit = ((onValid: (values: DeviceActionFormValues) => void) => {
      submit = handleSubmit(onValid as never) as () => Promise<void>;
      return submit;
    }) as typeof handleSubmit;
    return createdForm;
  },
}));
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogContent: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogHeader: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogFooter: ({ children }: { children: ReactNode }) => <div>{children}</div>,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("../hooks/use-device-actions", () => ({
  ...actualActionHooks,
  useDeviceAction: (_organizationId: string, _deviceId: string, action: DeviceAction) => ({
    isPending: false,
    mutate: (data: unknown) => void sent.push({ action, data }),
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-device-actions", () => actualActionHooks);
});

const { DeviceActionDialog } = await import("./device-action-dialog");

const device: DeviceDetail = {
  id: "dev-1",
  serialNumber: "C02XG2JHJG5J",
  udid: null,
  name: "Design MacBook",
  model: "Mac14,2",
  osVersion: "15.2",
  osBuild: "24C101",
  owner: null,
  suggestedOwnerEmail: null,
  status: "ENROLLED",
  lastCheckInAt: "2026-12-20T09:15:00Z",
  createdAt: "2026-12-19T10:00:00Z",
  activeEnrollment: {
    id: "enr-1",
    enrolledAt: "2026-12-20T08:00:00Z",
    certificateNotAfter: "2027-12-20T00:00:00Z",
    awaitingConfiguration: false,
  },
  security: null,
  belowMinimumMacos: null,
  fileVaultKeyMissing: false,
  update: null,
};

function render(action: DeviceAction): string {
  return renderToStaticMarkup(
    <DeviceActionDialog
      organizationId="org-1"
      device={device}
      action={action}
      onClose={() => undefined}
    />
  );
}

beforeEach(() => {
  sent.length = 0;
});

describe("DeviceActionDialog", () => {
  test("lock: a wrong serial and a missing reason are refused and nothing is sent", async () => {
    render("lock");
    form.setValue("serialNumber", "C02XG2JHJG5K");

    await submit();

    const errors = form.control._formState.errors;
    expect(errors.serialNumber?.message).toBe("Type the serial number of this Mac");
    expect(errors.reason?.message).toBe("Give a reason");
    expect(sent).toEqual([]);
  });

  test("lock: the serial is compared like the API does and the message is sent", async () => {
    const html = render("lock");
    expect(html).toContain("Lock this Mac");
    expect(html).toContain("Message on the locked screen");
    form.setValue("serialNumber", " c02xg2jhjg5j ");
    form.setValue("reason", " Reported stolen ");
    form.setValue("message", "Call the office");

    await submit();

    expect(sent).toEqual([
      {
        action: "lock",
        data: {
          serialNumber: "c02xg2jhjg5j",
          reason: "Reported stolen",
          message: "Call the office",
        },
      },
    ]);
  });

  test("lock: an empty message is left out", async () => {
    render("lock");
    form.setValue("serialNumber", device.serialNumber);
    form.setValue("reason", "Lost on the train");

    await submit();

    expect(sent).toEqual([
      { action: "lock", data: { serialNumber: device.serialNumber, reason: "Lost on the train" } },
    ]);
  });

  test("erase: warns that it cannot be undone, asks no message and requires the reason", async () => {
    const html = render("erase");
    expect(html).toContain("This cannot be cancelled or undone");
    expect(html).not.toContain("Message on the locked screen");
    form.setValue("serialNumber", device.serialNumber);

    await submit();
    expect(sent).toEqual([]);

    form.setValue("reason", "Stolen and not recovered");
    await submit();
    expect(sent).toEqual([
      {
        action: "erase",
        data: { serialNumber: device.serialNumber, reason: "Stolen and not recovered" },
      },
    ]);
  });

  test("retire: names what it removes and sends the serial and reason", async () => {
    const html = render("retire");
    expect(html).toContain("Retire this Mac");
    expect(html).toContain("The Mac stays assigned in Apple Business");
    form.setValue("serialNumber", device.serialNumber);
    form.setValue("reason", "Owner left the company");

    await submit();

    expect(sent).toEqual([
      {
        action: "retire",
        data: { serialNumber: device.serialNumber, reason: "Owner left the company" },
      },
    ]);
  });
});

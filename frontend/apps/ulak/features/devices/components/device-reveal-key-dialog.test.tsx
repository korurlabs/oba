import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import messages from "../../../locales/en.json";
import type { DeviceDetail, DeviceFileVaultKey, DeviceRevealFormValues } from "../schemas";

// A static render cannot click. The dialog is driven through its seams:
// `useForm` is wrapped to keep the form and its submit, and the reveal hook is
// a recorder whose answer the test sets. The translator reads the English
// messages under the namespace asked for.
type FormLike = {
  setValue: (name: keyof DeviceRevealFormValues, value: string) => void;
  control: { _formState: { errors: Record<string, { message?: string }> } };
};

let form: FormLike;
let submit: () => Promise<void>;
let answer: { data: DeviceFileVaultKey } | undefined;
const requested: unknown[] = [];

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
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };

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
    createdForm.handleSubmit = ((onValid: (values: DeviceRevealFormValues) => void) => {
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
  useRevealFileVaultKey: () => ({
    isPending: false,
    data: answer,
    mutate: (data: unknown) => void requested.push(data),
    reset: () => undefined,
  }),
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDateFormat,
  useDateFormat: () => ({ formatDateTime: (value: string) => `at(${value})` }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-device-actions", () => actualActionHooks);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
});

const { DeviceRevealKeyDialog } = await import("./device-reveal-key-dialog");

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
  activeEnrollment: null,
  security: null,
  belowMinimumMacos: null,
  fileVaultKeyMissing: false,
  update: null,
};

const render = () =>
  renderToStaticMarkup(
    <DeviceRevealKeyDialog organizationId="org-1" device={device} onClose={() => undefined} />
  );

beforeEach(() => {
  answer = undefined;
  requested.length = 0;
});

describe("DeviceRevealKeyDialog", () => {
  test("asks for a reason first and reveals nothing without one", async () => {
    const html = render();
    expect(html).toContain("Reveal the FileVault recovery key");
    expect(html).toContain("Reveal key");
    expect(html).not.toContain("Recovery key");

    await submit();

    expect(form.control._formState.errors.reason?.message).toBe("Give a reason");
    expect(requested).toEqual([]);
  });

  test("sends the trimmed reason", async () => {
    render();
    form.setValue("reason", " Ayse is locked out of her Mac ");

    await submit();

    expect(requested).toEqual([{ reason: "Ayse is locked out of her Mac" }]);
  });

  test("shows the key and when it was escrowed only after the confirmed reveal", () => {
    answer = {
      data: {
        deviceId: device.id,
        serialNumber: device.serialNumber,
        recoveryKey: "plain-words-standing-in-for-a-key",
        escrowedAt: "2026-12-20T09:30:00Z",
      },
    };

    const html = render();

    expect(html).toContain("plain-words-standing-in-for-a-key");
    expect(html).toContain("Escrowed at(2026-12-20T09:30:00Z)");
    expect(html).not.toContain("Reveal key");
  });
});

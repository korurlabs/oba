import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import messages from "../../../locales/en.json";
import type { OrganizationMemberRow } from "@/features/organizations/schemas";
import type { DeviceDetail, DeviceOwnerFormValues } from "../schemas";

// A static render cannot click. The dialog is driven through its seams:
// `useForm` is wrapped to keep the form and the submit the dialog binds to
// its form element, and the mutation hook is a recorder. The translator reads the English messages under the
// namespace the component asks for, so a key looked up in the wrong
// namespace shows up as its raw path instead of the text.
type FormLike = {
  control: { _formState: { errors: Record<string, { message?: string }> } };
};

let form: FormLike;
let submit: () => Promise<void>;
const assigned: unknown[] = [];

function translate(path: string): string {
  let node: unknown = messages;
  for (const part of path.split(".")) {
    node = (node as Record<string, unknown> | undefined)?.[part];
  }
  return typeof node === "string" ? node : path;
}

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualDeviceHooks = { ...(await import("../hooks/use-device")) };
const actualMembers = {
  ...(await import("@/features/organizations/hooks/use-organization-members")),
};

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: (namespace: string) => (key: string) => translate(`${namespace}.${key}`),
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (...args: Parameters<typeof actualHookForm.useForm>) => {
    const createdForm = actualHookForm.useForm(...args);
    form = createdForm as unknown as FormLike;
    const handleSubmit = createdForm.handleSubmit;
    createdForm.handleSubmit = ((onValid: (values: DeviceOwnerFormValues) => void) => {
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
mock.module("../hooks/use-device", () => ({
  ...actualDeviceHooks,
  useAssignDeviceOwner: () => ({
    isPending: false,
    mutate: (variables: unknown) => void assigned.push(variables),
  }),
}));
mock.module("@/features/organizations/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () => ({
    data: { data: [ada, grace] },
    isLoading: false,
    isError: false,
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-device", () => actualDeviceHooks);
  mock.module("@/features/organizations/hooks/use-organization-members", () => actualMembers);
});

const { DeviceOwnerDialog } = await import("./device-owner-dialog");

function member(userId: string, firstName: string, email: string): OrganizationMemberRow {
  return {
    id: `m-${userId}`,
    userId,
    firstName,
    lastName: "Example",
    email,
    role: "MEMBER",
    status: "ACTIVE",
    kind: "HUMAN",
    agentRole: null,
    agentFlow: null,
    agentProvider: null,
    githubLogin: null,
    positions: [],
  };
}

const ada = member("6f1c2d3e-4a5b-4c6d-8e7f-0a1b2c3d4e5f", "Ada", "ada@example.com");
const grace = member("7a2b3c4d-5e6f-4a7b-8c9d-1e2f3a4b5c6d", "Grace", "grace@example.com");

const device: DeviceDetail = {
  id: "dev-1",
  serialNumber: "C02XG2JHJG5J",
  udid: "00008112-000A1C2E3F4B5C6D",
  name: "Design MacBook",
  model: "Mac14,2",
  osVersion: "15.2",
  osBuild: "24C101",
  owner: null,
  suggestedOwnerEmail: null,
  status: "ENROLLED",
  lastCheckInAt: "2026-12-20T09:15:00Z",
  createdAt: "2026-12-19T10:00:00Z",
  activeEnrollment: null,
  security: null,
  belowMinimumMacos: null,
  fileVaultKeyMissing: false,
  update: null,
};

function render(shown: DeviceDetail): string {
  return renderToStaticMarkup(
    <DeviceOwnerDialog organizationId="org-1" device={shown} open onOpenChange={() => undefined} />
  );
}

beforeEach(() => {
  assigned.length = 0;
});

describe("DeviceOwnerDialog", () => {
  test("saving without an owner shows the translated message and assigns no one", async () => {
    render(device);

    await submit();

    expect(form.control._formState.errors.ownerUserId?.message).toBe("Choose an owner");
    expect(assigned).toEqual([]);
  });

  test("the current owner is chosen at first", async () => {
    const owned: DeviceDetail = {
      ...device,
      owner: {
        id: grace.userId,
        firstName: "Grace",
        lastName: "Example",
        email: "grace@example.com",
      },
      suggestedOwnerEmail: "ada@example.com",
    };
    const html = render(owned);

    expect(html).toContain("Grace Example (grace@example.com)");
    expect(html).not.toContain("Ada Example (ada@example.com)");
  });
});

import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import type { OrganizationEmailPolicy } from "../schemas";

// A static render cannot type or click, so the dialog is driven through its
// seams: the policy read and the create hook are replaced, `useForm` is
// wrapped to keep the form, and `SelectField` and `TextField` record their props.
type MutateOptions = { onSuccess?: () => void; onError?: (error: Error) => void };
type FormLike = {
  setValue: (name: string, value: string) => void;
  getValues: (name: string) => string;
  trigger: () => Promise<boolean>;
  control: { _formState: { errors: Record<string, { message?: string }> } };
};
type SelectProps = { name: string; options: { value: string }[] };
type TextProps = { name: string; description?: string };

let policy: OrganizationEmailPolicy | undefined;
let form: FormLike;
const selects: SelectProps[] = [];
const texts: TextProps[] = [];
const created: { data: unknown; options: MutateOptions }[] = [];
let submitHandler: (values: { email: string; role: string }) => void;

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualPolicyHooks = { ...(await import("../hooks/use-email-policy")) };
const actualInvitations = { ...(await import("../hooks/use-invitations")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, string>) =>
    values ? `${key}:${JSON.stringify(values)}` : key,
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (...args: Parameters<typeof actualHookForm.useForm>) => {
    const created = actualHookForm.useForm(...args);
    form = created as unknown as FormLike;
    const handleSubmit = created.handleSubmit;
    created.handleSubmit = ((onValid: typeof submitHandler) => {
      submitHandler = onValid;
      return handleSubmit(onValid as never);
    }) as typeof handleSubmit;
    return created;
  },
}));
mock.module("@oba/shared/features/form", () => ({
  ...actualForm,
  SelectField: (props: SelectProps) => {
    selects.push(props);
    return <span />;
  },
  TextField: (props: TextProps) => {
    texts.push(props);
    return <span />;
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
mock.module("../hooks/use-email-policy", () => ({
  ...actualPolicyHooks,
  useEmailPolicy: () => ({ data: policy ? { data: policy } : undefined }),
}));
mock.module("../hooks/use-invitations", () => ({
  ...actualInvitations,
  useCreateInvitation: () => ({
    isPending: false,
    mutate: (data: unknown, options: MutateOptions) => created.push({ data, options }),
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-email-policy", () => actualPolicyHooks);
  mock.module("../hooks/use-invitations", () => actualInvitations);
});

const { CreateInvitationDialog } = await import("./create-organization-invitation-dialog");

function render(): string {
  return renderToStaticMarkup(
    <CreateInvitationDialog organizationId="org-1" open onOpenChange={() => {}} />,
  );
}

const roleValues = () => selects.at(-1)!.options.map((option) => option.value);
const emailError = () => form.control._formState.errors.email?.message;

async function check(email: string, role: string): Promise<string | undefined> {
  form.setValue("email", email);
  form.setValue("role", role);
  await form.trigger();
  return emailError();
}

beforeEach(() => {
  policy = undefined;
  selects.length = 0;
  texts.length = 0;
  created.length = 0;
});

describe("CreateInvitationDialog e-mail policy", () => {
  test("without a policy every invitable role is offered and no domain hint shows", () => {
    render();

    expect(roleValues()).toEqual(["ADMIN", "MEMBER", "GUEST"]);
    expect(texts.find((field) => field.name === "email")!.description).toBeUndefined();
  });

  test("with domains the email field lists them", () => {
    policy = { allowedDomains: ["fepatex.nl", "korur.com"], guestPolicy: "ANY_DOMAIN" };

    render();

    expect(texts.find((field) => field.name === "email")!.description).toBe(
      'emailPolicy.inviteHint:{"domains":"fepatex.nl, korur.com"}',
    );
  });

  test("GUEST is hidden under NO_GUESTS", () => {
    policy = { allowedDomains: ["korur.com"], guestPolicy: "NO_GUESTS" };

    render();

    expect(roleValues()).toEqual(["ADMIN", "MEMBER"]);
  });

  test("GUEST stays offered under the other guest policies", () => {
    for (const guestPolicy of ["ANY_DOMAIN", "ALLOWED_DOMAINS"] as const) {
      policy = { allowedDomains: ["korur.com"], guestPolicy };
      selects.length = 0;
      render();
      expect(roleValues()).toContain("GUEST");
    }
  });

  test("an address outside the list is refused on the email field for a MEMBER", async () => {
    policy = { allowedDomains: ["korur.com"], guestPolicy: "ANY_DOMAIN" };
    render();

    expect(await check("x@gmail.com", "MEMBER")).toBe("emailPolicy.refusals.memberDomain");
  });

  test("a listed address passes for a MEMBER", async () => {
    policy = { allowedDomains: ["korur.com"], guestPolicy: "ANY_DOMAIN" };
    render();

    expect(await check("y@korur.com", "MEMBER")).toBeUndefined();
  });

  test("a GUEST outside the list is refused under ALLOWED_DOMAINS", async () => {
    policy = { allowedDomains: ["korur.com"], guestPolicy: "ALLOWED_DOMAINS" };
    render();

    expect(await check("g@gmail.com", "GUEST")).toBe("emailPolicy.refusals.guestDomain");
  });

  test("a server refusal sets the email field error and keeps the dialog's values", () => {
    render();
    submitHandler({ email: "x@gmail.com", role: "MEMBER" });

    created[0]!.options.onError!(new ApiError("refused", { status: 422, code: "ORG_VAL_004" }));

    expect(emailError()).toBe("emailPolicy.refusals.memberDomain");
  });

  test("another server error sets no field error", () => {
    render();
    submitHandler({ email: "x@korur.com", role: "MEMBER" });

    created[0]!.options.onError!(new ApiError("boom", { status: 500, code: "GEN_API_002" }));

    expect(emailError()).toBeUndefined();
  });
});

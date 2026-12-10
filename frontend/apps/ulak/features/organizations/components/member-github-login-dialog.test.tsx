import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import type { MemberGithubLoginFormValues, OrganizationMemberRow } from "../schemas";

// A static render cannot type or click. The dialog is driven through its
// seams: `useForm` is wrapped to keep the form and the submit handler the
// dialog registers, and the mutation hook is a recorder that keeps the options
// the dialog passes to `mutate` and returns the error of the last save.
type MutateOptions = { onSuccess?: () => void; onError?: (error: Error) => void };
type FormLike = {
  control: { _formState: { errors: Record<string, { message?: string }> } };
};

let form: FormLike;
let submitHandler: (values: MemberGithubLoginFormValues) => void;
let lastError: Error | null;
const hookOptions: unknown[] = [];
const saved: { variables: unknown; options: MutateOptions }[] = [];
const openChanges: boolean[] = [];

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualMembers = { ...(await import("../hooks/use-organization-members")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (...args: Parameters<typeof actualHookForm.useForm>) => {
    const createdForm = actualHookForm.useForm(...args);
    form = createdForm as unknown as FormLike;
    const handleSubmit = createdForm.handleSubmit;
    createdForm.handleSubmit = ((onValid: typeof submitHandler) => {
      submitHandler = onValid;
      return handleSubmit(onValid as never);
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
mock.module("../hooks/use-organization-members", () => ({
  ...actualMembers,
  useUpdateMemberGithubLogin: (_: string, options: unknown) => {
    hookOptions.push(options);
    return {
      isPending: false,
      error: lastError,
      reset: () => undefined,
      mutate: (variables: unknown, mutateOptions: MutateOptions) =>
        saved.push({ variables, options: mutateOptions }),
    };
  },
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../hooks/use-organization-members", () => actualMembers);
});

const { MemberGithubLoginDialog } = await import("./member-github-login-dialog");

const ada: OrganizationMemberRow = {
  id: "m-ada",
  userId: "u-ada",
  firstName: "Ada",
  lastName: "Lovelace",
  email: "ada@example.com",
  role: "ADMIN",
  status: "ACTIVE",
  kind: "HUMAN",
  agentRole: null,
  agentFlow: null,
  agentProvider: null,
  githubLogin: "ada-l",
  positions: [],
};

function render(member: OrganizationMemberRow | null = ada): string {
  return renderToStaticMarkup(
    <MemberGithubLoginDialog
      organizationId="org-1"
      member={member}
      open
      onOpenChange={(open) => void openChanges.push(open)}
    />
  );
}

function save(githubLogin: string): MutateOptions {
  submitHandler({ githubLogin });
  return saved.at(-1)!.options;
}

beforeEach(() => {
  lastError = null;
  hookOptions.length = 0;
  saved.length = 0;
  openChanges.length = 0;
});

describe("MemberGithubLoginDialog", () => {
  test("starts from the person's current login", () => {
    expect(render()).toContain('value="ada-l"');
  });

  test("the hook skips its toast for the codes the dialog shows", () => {
    render();

    expect(hookOptions).toEqual([
      {
        formErrorCodes: [
          "ORG_STA_007",
          "GEN_VAL_001",
          "GEN_API_001",
          "AGT_SEC_002",
          "ORG_SEC_003",
          "GEN_SEC_003",
          "ORG_SEC_001",
        ],
      },
    ]);
  });

  test("saves the trimmed login for the person", () => {
    render();

    save("  octocat ");

    expect(saved[0]!.variables).toEqual({ userId: "u-ada", data: { githubLogin: "octocat" } });
  });

  test("an empty login removes it", () => {
    render();

    save("");

    expect(saved[0]!.variables).toEqual({ userId: "u-ada", data: { githubLogin: null } });
  });

  test("a saved login closes the dialog", () => {
    render();

    save("octocat").onSuccess!();

    expect(openChanges).toEqual([false]);
  });

  test("a 409 says the login is already used in this organization, on the field", () => {
    render();

    save("octocat").onError!(new ApiError("taken", { status: 409, code: "ORG_STA_007" }));

    expect(form.control._formState.errors.githubLogin?.message).toBe("members.githubLoginTaken");
    expect(openChanges).toEqual([]);
  });

  test("a 422 shows the format message on the field", () => {
    render();

    save("octocat").onError!(new ApiError("invalid", { status: 422, code: "GEN_VAL_001" }));

    expect(form.control._formState.errors.githubLogin?.message).toBe("members.githubLoginFormat");
  });

  test.each(["AGT_SEC_002", "ORG_SEC_003", "GEN_SEC_003", "ORG_SEC_001"])(
    "the 403 %s is shown as the dialog's error, not on the field",
    (code) => {
      lastError = new ApiError("forbidden", { status: 403, code });
      const html = render();

      save("octocat").onError!(lastError);

      expect(html).toContain('role="alert"');
      expect(html).toContain("members.githubLoginForbidden");
      expect(form.control._formState.errors.githubLogin).toBeUndefined();
    }
  );

  test("a 400 is shown as the dialog's error", () => {
    lastError = new ApiError("malformed", { status: 400, code: "GEN_API_001" });
    const html = render();

    expect(html).toContain('role="alert"');
    expect(html).toContain("members.githubLoginBadRequest");
  });

  test("another failure is left to the toast: no field error and no dialog error", () => {
    lastError = new ApiError("boom", { status: 500, code: "GEN_API_002" });
    const html = render();

    save("octocat").onError!(lastError);

    expect(html).not.toContain('role="alert"');
    expect(form.control._formState.errors.githubLogin).toBeUndefined();
  });
});

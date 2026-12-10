import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import type { MemberPositionsFormValues, OrganizationMemberRow } from "../schemas";

// A static render cannot pick or click. The dialog is driven through its
// seams: `useForm` is wrapped to keep the form and the submit handler the
// dialog registers, and the mutation hook is a recorder that keeps the options
// the dialog passes to `mutate` and returns the error of the last save.
type MutateOptions = { onSuccess?: () => void; onError?: (error: Error) => void };
type FormLike = {
  control: { _formState: { errors: Record<string, { message?: string }> } };
};

let form: FormLike;
let submitHandler: (values: MemberPositionsFormValues) => void;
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
  useUpdateMember: (_: string, options: unknown) => {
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

const { MemberPositionsDialog } = await import("./member-positions-dialog");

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
  githubLogin: null,
  positions: ["CTO", "CISO"],
};

function render(member: OrganizationMemberRow | null = ada): string {
  return renderToStaticMarkup(
    <MemberPositionsDialog
      organizationId="org-1"
      member={member}
      open
      onOpenChange={(open: boolean) => void openChanges.push(open)}
    />
  );
}

function save(positions: MemberPositionsFormValues["positions"]): MutateOptions {
  submitHandler({ positions });
  return saved.at(-1)!.options;
}

beforeEach(() => {
  lastError = null;
  hookOptions.length = 0;
  saved.length = 0;
  openChanges.length = 0;
});

describe("MemberPositionsDialog", () => {
  test("starts from the person's current positions", () => {
    const html = render();

    // The picker shows the first position and how many more are picked.
    expect(html).toContain('<span class="truncate">CTO</span>');
    expect(html).toContain("+1");
  });

  test("the hook skips its toast for the codes the dialog shows", () => {
    render();

    expect(hookOptions).toEqual([
      {
        formErrorCodes: [
          "GEN_VAL_001",
          "AGT_VAL_001",
          "GEN_API_001",
          "AGT_SEC_002",
          "ORG_SEC_003",
          "GEN_SEC_003",
          "ORG_SEC_001",
        ],
      },
    ]);
  });

  test("saves the picked positions for the person, in enum order", () => {
    render();

    save(["INTERNAL_AUDITOR", "CEO"]);

    expect(saved[0]!.variables).toEqual({
      userId: "u-ada",
      data: { positions: ["CEO", "INTERNAL_AUDITOR"] },
    });
  });

  test("picking none removes every position", () => {
    render();

    save([]);

    expect(saved[0]!.variables).toEqual({ userId: "u-ada", data: { positions: [] } });
  });

  test("saved positions close the dialog", () => {
    render();

    save(["CTO"]).onSuccess!();

    expect(openChanges).toEqual([false]);
  });

  test("a 422 on the list is shown on the field", () => {
    render();

    save(["CTO"]).onError!(new ApiError("invalid", { status: 422, code: "GEN_VAL_001" }));

    expect(form.control._formState.errors.positions?.message).toBe("members.positionsInvalid");
    expect(openChanges).toEqual([]);
  });

  test("an agent member is shown as the dialog's error, not on the field", () => {
    lastError = new ApiError("agent", { status: 422, code: "AGT_VAL_001" });
    const html = render();

    save(["CTO"]).onError!(lastError);

    expect(html).toContain('role="alert"');
    expect(html).toContain("members.positionsAgent");
    expect(form.control._formState.errors.positions).toBeUndefined();
  });

  test.each(["AGT_SEC_002", "ORG_SEC_003", "GEN_SEC_003", "ORG_SEC_001"])(
    "the 403 %s is shown as the dialog's error, not on the field",
    (code) => {
      lastError = new ApiError("forbidden", { status: 403, code });
      const html = render();

      save(["CTO"]).onError!(lastError);

      expect(html).toContain('role="alert"');
      expect(html).toContain("members.positionsForbidden");
      expect(form.control._formState.errors.positions).toBeUndefined();
    }
  );

  test("a 400 is shown as the dialog's error", () => {
    lastError = new ApiError("malformed", { status: 400, code: "GEN_API_001" });
    const html = render();

    expect(html).toContain('role="alert"');
    expect(html).toContain("members.positionsBadRequest");
  });

  test("another failure is left to the toast: no field error and no dialog error", () => {
    lastError = new ApiError("boom", { status: 500, code: "GEN_API_002" });
    const html = render();

    save(["CTO"]).onError!(lastError);

    expect(html).not.toContain('role="alert"');
    expect(form.control._formState.errors.positions).toBeUndefined();
  });
});

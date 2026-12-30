import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { ApiError } from "@oba/shared/api/axios";
import type { OrganizationMemberRow } from "@/features/organizations/schemas";
import type { Agent, AgentFormValues } from "../schemas";

// A static render cannot pick options or click, runs no effect, and the
// options of a select sit in a closed popover. The dialog is driven through
// its seams: `useForm` is wrapped to keep the form and the submit handler the
// dialog registers, and to start from `heldValues`, the values an admin's
// picks or the dialog's effects would have left in the form; the select
// prints what it was given, and the two mutation hooks are recorders that
// keep the options the dialog passes to `mutate`.
type MutateOptions = { onSuccess?: () => void; onError?: (error: Error) => void };
type FormLike = {
  control: { _formState: { errors: Record<string, { message?: string }> } };
};
type SelectProps = {
  name: string;
  options: { value: string; label: string }[];
  placeholder?: string;
  description?: string;
  required?: boolean;
  clearable?: boolean;
  disabled?: boolean;
};

let form: FormLike;
let submitHandler: (values: AgentFormValues) => void;
let heldValues: Partial<AgentFormValues>;
let members: OrganizationMemberRow[];
let membersError: boolean;
const hookOptions: unknown[] = [];
const created: { data: unknown; options: MutateOptions }[] = [];
const updated: { variables: unknown; options: MutateOptions }[] = [];

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const actualAgents = { ...(await import("../hooks/use-agents")) };
const actualMembers = {
  ...(await import("@/features/organizations/hooks/use-organization-members")),
};

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (...args: Parameters<typeof actualHookForm.useForm>) => {
    const [props] = args;
    const createdForm = actualHookForm.useForm({
      ...props,
      defaultValues: { ...(props?.defaultValues as Partial<AgentFormValues>), ...heldValues },
    });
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
mock.module("@oba/shared/features/form", () => ({
  ...actualForm,
  SelectField: ({
    name,
    options,
    placeholder,
    description,
    required,
    clearable,
    disabled,
  }: SelectProps) => (
    <p>
      {`select:${name}|options:${options.map((option) => option.label).join(";")}` +
        `|placeholder:${placeholder ?? ""}|description:${description ?? ""}` +
        `|required:${!!required}|clearable:${!!clearable}|disabled:${!!disabled}`}
    </p>
  ),
}));
mock.module("../hooks/use-agents", () => ({
  ...actualAgents,
  useAgentOptions: () => ({
    data: { data: { flows: [{ flow: "ROUTINE", providers: ["ANTHROPIC"] }] } },
    isLoading: false,
    isError: false,
  }),
  useCreateAgent: (_: string, options: unknown) => {
    hookOptions.push(options);
    return {
      isPending: false,
      mutate: (data: unknown, mutateOptions: MutateOptions) =>
        created.push({ data, options: mutateOptions }),
    };
  },
  useUpdateAgent: (_: string, options: unknown) => {
    hookOptions.push(options);
    return {
      isPending: false,
      mutate: (variables: unknown, mutateOptions: MutateOptions) =>
        updated.push({ variables, options: mutateOptions }),
    };
  },
}));
mock.module("@/features/organizations/hooks/use-organization-members", () => ({
  ...actualMembers,
  useOrganizationMembers: () =>
    membersError
      ? { data: undefined, isLoading: false, isError: true }
      : { data: { data: members }, isLoading: false, isError: false },
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("../hooks/use-agents", () => actualAgents);
  mock.module("@/features/organizations/hooks/use-organization-members", () => actualMembers);
});

const { AgentFormDialog } = await import("./agent-form-dialog");

const ADA_ID = "b0000000-0000-0000-0000-000000000001";

function member(overrides: Partial<OrganizationMemberRow>): OrganizationMemberRow {
  return {
    id: "m-ada",
    userId: ADA_ID,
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
    positions: [],
    ...overrides,
  };
}

const ada = member({});
const grace = member({
  id: "m-grace",
  userId: "b0000000-0000-0000-0000-000000000002",
  firstName: "Grace",
  lastName: "Hopper",
  email: "grace@example.com",
  status: "DISABLED",
});
const scout = member({
  id: "m-scout",
  userId: "b0000000-0000-0000-0000-000000000003",
  firstName: "Scout",
  lastName: "Agent",
  email: "scout@agents.example.com",
  kind: "AGENT",
  agentRole: "CYBERSECURITY_ENGINEER",
  agentFlow: "API",
  agentProvider: "OPENAI",
});

const routineAgent = {
  id: "a-routine",
  name: "Pentest agent",
  flow: "ROUTINE",
  provider: "ANTHROPIC",
  role: "CYBERSECURITY_ENGINEER",
  ownerUserId: ADA_ID,
  apps: ["KAZAN"],
} as Agent;

const apiAgent = {
  id: "a-api",
  name: "Sales agent",
  flow: "API",
  provider: "OPENAI",
  role: "SALES_ENGINEER",
  ownerUserId: null,
  apps: ["KAZAN"],
} as Agent;

function render(agent: Agent | null): string {
  return renderToStaticMarkup(
    <AgentFormDialog organizationId="org-1" agent={agent} open onOpenChange={() => undefined} />
  );
}

/** The line the select of `name` printed. */
function selectOf(html: string, name: string): string {
  return html.match(new RegExp(`select:${name}\\|[^<]*`))?.[0] ?? "";
}

const routineValues: AgentFormValues = {
  name: "Pentest agent",
  flow: "ROUTINE",
  provider: "ANTHROPIC",
  role: "CYBERSECURITY_ENGINEER",
  apps: ["KAZAN"],
  ownerUserId: ADA_ID,
};

beforeEach(() => {
  heldValues = {};
  members = [ada, grace, scout];
  membersError = false;
  hookOptions.length = 0;
  created.length = 0;
  updated.length = 0;
});

describe("AgentFormDialog apps", () => {
  test("offers every grantable app except Mail, whose grant would let an agent read people's mail", () => {
    const apps = selectOf(render(null), "apps");

    expect(apps).toContain(
      "options:kazan.name;kaya.name;kalkan.name;otak.name;drive.name;chat.name|"
    );
    expect(apps).not.toContain("mail.name");
  });
});

describe("AgentFormDialog owner", () => {
  test("the picker offers only the active people of the organization", () => {
    const owner = selectOf(render(null), "ownerUserId");

    expect(owner).toContain("options:Ada Lovelace (ada@example.com)|");
    expect(owner).not.toContain("Grace");
    expect(owner).not.toContain("Scout");
  });

  test("a ROUTINE agent needs an owner that cannot be cleared", () => {
    const owner = selectOf(render(routineAgent), "ownerUserId");

    expect(owner).toContain("required:true");
    expect(owner).toContain("clearable:false");
    expect(owner).toContain("description:form.ownerRoutineHint");
  });

  test("an API agent may go without an owner", () => {
    const owner = selectOf(render(apiAgent), "ownerUserId");

    expect(owner).toContain("required:false");
    expect(owner).toContain("clearable:true");
    expect(owner).toContain("description:form.ownerOptionalHint");
  });

  test("an organization without active people says so in the picker", () => {
    members = [grace, scout];

    expect(selectOf(render(null), "ownerUserId")).toContain("placeholder:form.noOwners");
  });

  test("members that fail to load disable the picker and say so", () => {
    membersError = true;

    const owner = selectOf(render(null), "ownerUserId");

    expect(owner).toContain("placeholder:form.ownersLoadError");
    expect(owner).toContain("disabled:true");
  });

  test("both mutations skip the toast for a taken name and a refused owner", () => {
    render(null);

    expect(hookOptions).toEqual([
      { formErrorCodes: ["AGT_STA_001", "AGT_VAL_004"] },
      { formErrorCodes: ["AGT_STA_001", "AGT_VAL_004"] },
    ]);
  });

  test("create sends the picked owner", () => {
    render(null);

    submitHandler(routineValues);

    expect(created).toHaveLength(1);
    expect(created[0]!.data).toMatchObject({ flow: "ROUTINE", ownerUserId: ADA_ID });
  });

  test("an update sends the owner, and null for an API agent left without one", () => {
    render(apiAgent);

    submitHandler({ ...routineValues, flow: "API", provider: "OPENAI", ownerUserId: "" });

    expect(updated).toHaveLength(1);
    expect(updated[0]!.variables).toEqual({
      agentId: "a-api",
      data: {
        name: "Pentest agent",
        role: "CYBERSECURITY_ENGINEER",
        apps: ["KAZAN"],
        ownerUserId: null,
      },
    });
  });

  test("AGT_VAL_004 sets the owner field error", () => {
    render(null);
    submitHandler(routineValues);

    created[0]!.options.onError!(new ApiError("refused", { status: 422, code: "AGT_VAL_004" }));

    expect(form.control._formState.errors.ownerUserId?.message).toBe("form.ownerInvalid");
    expect(form.control._formState.errors.name).toBeUndefined();
  });

  test("another error sets no field error", () => {
    render(routineAgent);
    submitHandler(routineValues);

    updated[0]!.options.onError!(new ApiError("boom", { status: 500, code: "GEN_API_002" }));

    expect(form.control._formState.errors.ownerUserId).toBeUndefined();
  });
});

describe("AgentFormDialog owner who is no longer an active member", () => {
  const routineOfGrace = { ...routineAgent, ownerUserId: grace.userId } as Agent;
  const apiOfGrace = { ...apiAgent, ownerUserId: grace.userId } as Agent;

  /** The notice the dialog shows below the owner picker, or "" without one. */
  function noticeOf(html: string): string {
    return html.match(/<p [^>]*role="alert"[^>]*>([^<]*)<\/p>/)?.[1] ?? "";
  }

  test("a ROUTINE agent says that its owner must be replaced", () => {
    expect(noticeOf(render(routineOfGrace))).toBe("form.ownerLeftRoutine");
  });

  test("an API agent says that saving without a new owner removes it", () => {
    expect(noticeOf(render(apiOfGrace))).toBe("form.ownerLeftApi");
  });

  test("an owner removed from the organization gets the same notice", () => {
    members = [grace, scout];

    expect(noticeOf(render(routineAgent))).toBe("form.ownerLeftRoutine");
  });

  test("the notice stays once the form has dropped the owner", () => {
    heldValues = { ownerUserId: "" };

    expect(noticeOf(render(routineOfGrace))).toBe("form.ownerLeftRoutine");
    expect(noticeOf(render(apiOfGrace))).toBe("form.ownerLeftApi");
  });

  test("a new owner picked in its place ends the notice", () => {
    heldValues = { ownerUserId: ADA_ID };

    expect(noticeOf(render(routineOfGrace))).toBe("");
    expect(noticeOf(render(apiOfGrace))).toBe("");
  });

  test("an active owner, an agent without owner and a new agent get no notice", () => {
    expect(noticeOf(render(routineAgent))).toBe("");
    expect(noticeOf(render(apiAgent))).toBe("");
    expect(noticeOf(render(null))).toBe("");
  });

  test("members that fail to load leave the owner unjudged", () => {
    membersError = true;

    expect(noticeOf(render(routineOfGrace))).toBe("");
  });

  test("an API agent saved after the notice sends no owner", () => {
    heldValues = { ownerUserId: "" };
    render(apiOfGrace);

    submitHandler({ ...routineValues, flow: "API", provider: "OPENAI", ownerUserId: "" });

    expect(updated[0]!.variables).toMatchObject({ data: { ownerUserId: null } });
  });
});

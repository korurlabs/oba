import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { OrganizationEmailPolicy } from "../schemas";

// A static render cannot type or click, so the card is driven through its
// seams: the policy hooks are replaced (the read result and a `mutate`
// recorder), `useForm` is wrapped to apply the loaded policy at once and keep
// the submit handler, and `SelectField` records the options it is given.
type SelectProps = {
  name: string;
  options: { value: string; disabled?: boolean }[];
};

let policyResult: {
  data?: { data: OrganizationEmailPolicy };
  isPending: boolean;
  isError: boolean;
};
let updatePending = false;
let submitHandler: (values: OrganizationEmailPolicy) => void;
const mutated: unknown[] = [];
const selects: SelectProps[] = [];

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const actualHooks = { ...(await import("../hooks/use-email-policy")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string) => key,
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (options: Parameters<typeof actualHookForm.useForm>[0]) => {
    const form = actualHookForm.useForm({
      ...options,
      defaultValues: options?.values ?? options?.defaultValues,
    });
    const handleSubmit = form.handleSubmit;
    form.handleSubmit = ((onValid: typeof submitHandler) => {
      submitHandler = onValid;
      return handleSubmit(onValid as never);
    }) as typeof handleSubmit;
    return form;
  },
}));
mock.module("@oba/shared/features/form", () => ({
  ...actualForm,
  SelectField: (props: SelectProps) => {
    selects.push(props);
    return <span data-select={props.name} />;
  },
}));
mock.module("../hooks/use-email-policy", () => ({
  ...actualHooks,
  useEmailPolicy: () => policyResult,
  useUpdateEmailPolicy: () => ({
    isPending: updatePending,
    mutate: (values: unknown) => mutated.push(values),
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("../hooks/use-email-policy", () => actualHooks);
});

const { OrganizationEmailPolicyCard } = await import("./organization-email-policy-card");

function render(): string {
  return renderToStaticMarkup(
    (<OrganizationEmailPolicyCard organizationId="org-1" />) as ReactNode as never,
  );
}

const loaded = (policy: OrganizationEmailPolicy) => ({
  data: { data: policy },
  isPending: false,
  isError: false,
});

beforeEach(() => {
  policyResult = loaded({ allowedDomains: [], guestPolicy: "ANY_DOMAIN" });
  updatePending = false;
  mutated.length = 0;
  selects.length = 0;
});

describe("OrganizationEmailPolicyCard", () => {
  test("shows the loading state while the policy loads", () => {
    policyResult = { isPending: true, isError: false };

    const html = render();

    expect(html).toContain("emailPolicy.loading");
    expect(html).not.toContain("emailPolicy.addDomain");
  });

  test("shows an alert when the policy cannot be read", () => {
    policyResult = { isPending: false, isError: true };

    const html = render();

    expect(html).toContain('role="alert"');
    expect(html).toContain("emailPolicy.loadError");
  });

  test("an empty list shows the hint and disables both restricted guest options", () => {
    const html = render();

    expect(html).toContain("emailPolicy.noDomains");
    expect(selects).toHaveLength(1);
    expect(selects[0]!.name).toBe("guestPolicy");
    expect(
      selects[0]!.options.map((option) => [option.value, option.disabled]),
    ).toEqual([
      ["ANY_DOMAIN", false],
      ["ALLOWED_DOMAINS", true],
      ["NO_GUESTS", true],
    ]);
  });

  test("a listed domain shows as a chip with a remove button and enables every guest option", () => {
    policyResult = loaded({ allowedDomains: ["fepatex.nl", "korur.com"], guestPolicy: "NO_GUESTS" });

    const html = render();

    expect(html).toContain("fepatex.nl");
    expect(html).toContain("korur.com");
    expect(html).toContain('aria-label="emailPolicy.removeDomain"');
    expect(html).not.toContain("emailPolicy.noDomains");
    expect(selects[0]!.options.every((option) => option.disabled === false)).toBe(true);
  });

  test("Save is disabled until the rule changes", () => {
    policyResult = loaded({ allowedDomains: ["korur.com"], guestPolicy: "ANY_DOMAIN" });

    expect(render()).toMatch(/<button[^>]*type="submit"[^>]*disabled/);
  });

  test("a running save disables the controls and says so", () => {
    updatePending = true;

    const html = render();

    expect(html).toContain("saving");
    expect(html).toMatch(/<button[^>]*type="button"[^>]*disabled/);
  });

  test("submitting sends the whole rule as the form holds it", () => {
    policyResult = loaded({ allowedDomains: ["fepatex.nl", "korur.com"], guestPolicy: "ALLOWED_DOMAINS" });
    render();

    submitHandler({ allowedDomains: ["fepatex.nl", "korur.com"], guestPolicy: "ALLOWED_DOMAINS" });

    expect(mutated).toEqual([
      { allowedDomains: ["fepatex.nl", "korur.com"], guestPolicy: "ALLOWED_DOMAINS" },
    ]);
  });
});

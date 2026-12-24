import { afterAll, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import type { DeviceBaseline, DeviceBaselineFormValues } from "../schemas";

// A static render cannot type or click, so the form is driven through its
// seams: the baseline hooks are replaced (the read result and a `mutate`
// recorder), `useForm` is wrapped to apply the loaded baseline at once and
// keep the submit handler, and dates format to a marker.
let baselineResult: {
  data?: { data: DeviceBaseline };
  isPending: boolean;
  isError: boolean;
  refetch: () => void;
};
let updatePending = false;
let submitHandler: ((values: DeviceBaselineFormValues) => void) | undefined;
const mutated: unknown[] = [];

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };
const actualHooks = { ...(await import("../hooks/use-device-baseline")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, unknown>) =>
    values ? `${key}(${Object.values(values).join(",")})` : key,
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (options: Parameters<typeof actualHookForm.useForm>[0]) => {
    const form = actualHookForm.useForm({ ...options, defaultValues: options?.values });
    const handleSubmit = form.handleSubmit;
    form.handleSubmit = ((onValid: (values: DeviceBaselineFormValues) => void) => {
      submitHandler = onValid;
      return handleSubmit(onValid as never);
    }) as typeof handleSubmit;
    return form;
  },
}));
mock.module("@oba/shared/i18n/use-date-format", () => ({
  ...actualDateFormat,
  useDateFormat: () => ({
    formatDate: (value: string) => `date:${value}`,
    formatDateTime: (value: string) => `time:${value}`,
  }),
}));
mock.module("../hooks/use-device-baseline", () => ({
  ...actualHooks,
  useDeviceBaseline: () => baselineResult,
  useUpdateDeviceBaseline: () => ({
    isPending: updatePending,
    mutate: (values: unknown) => mutated.push(values),
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/shared/i18n/use-date-format", () => actualDateFormat);
  mock.module("../hooks/use-device-baseline", () => actualHooks);
});

const { DeviceBaselineForm } = await import("./device-baseline-form");

const SETTINGS: DeviceBaselineFormValues = {
  fileVaultRequired: true,
  firewallEnabled: false,
  screenLockSeconds: 300,
  minimumPasswordLength: 12,
  updateDeadlineDays: 14,
  minimumMacosVersion: "14.0",
};

const DEFAULTS: DeviceBaseline = {
  ...SETTINGS,
  updatedAt: null,
  updatedById: null,
  updatedByFirstName: null,
  updatedByLastName: null,
  version: 0,
};

function loaded(baseline: DeviceBaseline) {
  return { data: { data: baseline }, isPending: false, isError: false, refetch: () => {} };
}

function render(isOwner: boolean): string {
  return renderToStaticMarkup(
    (<DeviceBaselineForm organizationId="org-1" isOwner={isOwner} />) as ReactNode as never
  );
}

/**
 * The number of controls the markup renders disabled, leaving out the hidden
 * input each checkbox carries for native form posts.
 */
function disabledControls(html: string): number {
  return (html.match(/<(input(?![^>]*aria-hidden)|button)[^>]*disabled=""/g) ?? []).length;
}

beforeEach(() => {
  baselineResult = loaded(DEFAULTS);
  updatePending = false;
  submitHandler = undefined;
  mutated.length = 0;
});

describe("DeviceBaselineForm", () => {
  test("shows the loading state, then an error with a retry when nothing loaded", () => {
    baselineResult = { isPending: true, isError: false, refetch: () => {} };
    expect(render(true)).toContain("policy.loading");

    baselineResult = { isPending: false, isError: true, refetch: () => {} };
    const html = render(true);
    expect(html).not.toContain("policy.settingsTitle");
    expect(html).toContain("<button");
  });

  test("says what a change does: re-signed for every Mac, the minimum's major version decides the macOS release, owners emailed", () => {
    const html = render(false);
    expect(html).toContain("policy.effectDelivery");
    expect(html).toContain("policy.effectMacosVersion");
    expect(html).toContain("policy.effectEmail");
  });

  test("an admin sees every setting read-only, with no save", () => {
    const html = render(false);
    expect(html).toContain('value="300"');
    expect(html).toContain('value="14.0"');
    // Two checkboxes and four inputs.
    expect(disabledControls(html)).toBe(6);
    expect(html).toContain("policy.readOnly");
    expect(html).not.toContain("policy.save");
  });

  test("an owner can edit every setting and saves with the version the form was loaded from", () => {
    baselineResult = loaded({ ...DEFAULTS, version: 3, updatedAt: "2026-12-22T09:30:00Z" });
    const html = render(true);
    expect(html).toContain("policy.save");
    expect(html).not.toContain("policy.readOnly");
    // Only the save stays disabled until something changes.
    expect(disabledControls(html)).toBe(1);

    submitHandler?.({ ...SETTINGS, screenLockSeconds: 600 });
    expect(mutated).toEqual([{ ...SETTINGS, screenLockSeconds: 600, version: 3 }]);
  });

  test("a save in flight locks the owner's form", () => {
    updatePending = true;
    const html = render(true);
    expect(html).toContain("policy.saving");
    expect(disabledControls(html)).toBe(7);
  });

  test("names the defaults, or who changed the baseline last and when", () => {
    expect(render(false)).toContain("policy.defaults");

    baselineResult = loaded({
      ...DEFAULTS,
      version: 2,
      updatedAt: "2026-12-22T09:30:00Z",
      updatedById: "user-1",
      updatedByFirstName: "Ada",
      updatedByLastName: "Lovelace",
    });
    expect(render(false)).toContain("policy.changedBy(time:2026-12-22T09:30:00Z,Ada Lovelace)");

    baselineResult = loaded({ ...DEFAULTS, version: 2, updatedAt: "2026-12-22T09:30:00Z" });
    expect(render(false)).toContain("policy.changedAt(time:2026-12-22T09:30:00Z)");
  });
});

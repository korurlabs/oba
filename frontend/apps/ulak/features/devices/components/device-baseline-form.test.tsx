import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import { ApiError } from "@oba/shared/api/axios";
import { BASELINE_VERSION_OUTDATED } from "../lib/device-errors";
import type { DeviceBaseline, DeviceBaselineFormValues } from "../schemas";

// A static render cannot type or click, so the form is driven through its
// seams: the baseline hooks are replaced (the read result and a `mutate`
// recorder that keeps the save's callbacks), `useForm` is wrapped to apply the
// loaded baseline at once and keep the submit handler, and dates format to a
// marker. The tests of an open form use a live render instead, so the form
// stays mounted while the baseline data changes.
let baselineResult: {
  data?: { data: DeviceBaseline };
  isPending: boolean;
  isError: boolean;
  refetch: () => void;
};
let updatePending = false;
let submitHandler: ((values: DeviceBaselineFormValues) => void) | undefined;
const mutated: unknown[] = [];
let mutateCallbacks: { onSuccess?: () => void; onError?: (error: Error) => void } | undefined;

const actualIntl = { ...(await import("next-intl")) };
const actualHookForm = { ...(await import("react-hook-form")) };
const actualDateFormat = { ...(await import("@oba/shared/i18n/use-date-format")) };
const actualHooks = { ...(await import("../hooks/use-device-baseline")) };
const actualFormFields = { ...(await import("@oba/shared/features/form")) };

mock.module("next-intl", () => ({
  ...actualIntl,
  useTranslations: () => (key: string, values?: Record<string, unknown>) =>
    values ? `${key}(${Object.values(values).join(",")})` : key,
}));
mock.module("react-hook-form", () => ({
  ...actualHookForm,
  useForm: (options: Parameters<typeof actualHookForm.useForm>[0]) => {
    const form = actualHookForm.useForm({
      ...options,
      defaultValues: options?.values ?? options?.defaultValues,
    });
    const handleSubmit = form.handleSubmit;
    form.handleSubmit = ((onValid: (values: DeviceBaselineFormValues) => void) => {
      submitHandler = onValid;
      return handleSubmit(onValid as never);
    }) as typeof handleSubmit;
    return form;
  },
}));
// The checkbox is a plain input here: the Radix one asks the DOM for its
// enclosing form, which the live render's stand-in DOM does not answer.
mock.module("@oba/shared/features/form", () => ({
  ...actualFormFields,
  CheckboxField: ({
    name,
    label,
    disabled,
  }: {
    name: string;
    label: string;
    disabled?: boolean;
  }) => (
    <label>
      <input type="checkbox" name={name} disabled={disabled} />
      {label}
    </label>
  ),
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
    mutate: (values: unknown, callbacks?: typeof mutateCallbacks) => {
      mutated.push(values);
      mutateCallbacks = callbacks;
    },
  }),
}));

afterAll(() => {
  mock.module("next-intl", () => actualIntl);
  mock.module("react-hook-form", () => actualHookForm);
  mock.module("@oba/shared/features/form", () => actualFormFields);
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
  mutateCallbacks = undefined;
});

afterEach(async () => {
  await cleanup();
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

describe("DeviceBaselineForm while it stays open", () => {
  test("an untouched form follows a newer baseline: shows its settings and saves with its version", async () => {
    baselineResult = loaded({ ...DEFAULTS, version: 1 });
    const screen = await renderLive(<DeviceBaselineForm organizationId="org-1" isOwner />);
    expect(screen.byAttribute("name", "minimumMacosVersion")[0]?.value).toBe("14.0");

    // The cached baseline was older; the refetch brings version 2 with other settings.
    baselineResult = loaded({ ...DEFAULTS, minimumMacosVersion: "15.1", version: 2 });
    await screen.rerender(<DeviceBaselineForm organizationId="org-1" isOwner />);

    expect(screen.byAttribute("name", "minimumMacosVersion")[0]?.value).toBe("15.1");
    await screen.act(() => submitHandler?.({ ...SETTINGS, minimumMacosVersion: "15.1" }));
    expect(mutated).toEqual([{ ...SETTINGS, minimumMacosVersion: "15.1", version: 2 }]);
  });

  test("a refetch while the form is open does not move the version a save sends", async () => {
    baselineResult = loaded({ ...DEFAULTS, version: 1 });
    const element = <DeviceBaselineForm organizationId="org-1" isOwner />;
    const screen = await renderLive(element);
    await screen.byAttribute("name", "minimumMacosVersion")[0]?.change("15.0");

    // Another owner saved meanwhile; the background refetch brings version 2.
    baselineResult = loaded({ ...DEFAULTS, minimumPasswordLength: 16, version: 2 });
    await screen.rerender(<DeviceBaselineForm organizationId="org-1" isOwner />);

    expect(screen.byAttribute("name", "minimumMacosVersion")[0]?.value).toBe("15.0");
    await screen.act(() => submitHandler?.({ ...SETTINGS, screenLockSeconds: 600 }));
    expect(mutated).toEqual([{ ...SETTINGS, screenLockSeconds: 600, version: 1 }]);
  });

  test("after a save, or a save refused as stale, the next save starts from the refetched version", async () => {
    baselineResult = loaded({ ...DEFAULTS, version: 1 });
    const screen = await renderLive(<DeviceBaselineForm organizationId="org-1" isOwner />);

    baselineResult = loaded({ ...DEFAULTS, version: 2 });
    await screen.act(() => submitHandler?.(SETTINGS));
    await screen.act(() => mutateCallbacks?.onSuccess?.());
    await screen.act(() => submitHandler?.(SETTINGS));

    baselineResult = loaded({ ...DEFAULTS, version: 5 });
    await screen.act(() =>
      mutateCallbacks?.onError?.(
        new ApiError("outdated", { status: 409, code: BASELINE_VERSION_OUTDATED })
      )
    );
    await screen.act(() => submitHandler?.(SETTINGS));

    expect(mutated.map((save: unknown) => (save as { version: number }).version)).toEqual([
      1, 2, 5,
    ]);
  });

  test("switching the organization shows the new organization's settings and saves with its version", async () => {
    baselineResult = loaded({ ...DEFAULTS, version: 1 });
    const screen = await renderLive(<DeviceBaselineForm organizationId="org-1" isOwner />);
    await screen.byAttribute("name", "minimumMacosVersion")[0]?.change("15.0");
    expect(screen.byAttribute("name", "minimumMacosVersion")[0]?.value).toBe("15.0");

    baselineResult = loaded({ ...DEFAULTS, minimumMacosVersion: "13.0", version: 4 });
    await screen.rerender(<DeviceBaselineForm organizationId="org-2" isOwner />);

    expect(screen.byAttribute("name", "minimumMacosVersion")[0]?.value).toBe("13.0");
    await screen.act(() => submitHandler?.({ ...SETTINGS, minimumMacosVersion: "13.0" }));
    expect(mutated).toEqual([{ ...SETTINGS, minimumMacosVersion: "13.0", version: 4 }]);
  });
});

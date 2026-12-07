import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider, createTranslator } from "next-intl";
import { zodResolver } from "@hookform/resolvers/zod";
import en from "@/locales/en.json";
import { createApplicabilityFormSchema, type RequirementListResponse } from "../schemas";

// The dialog's content sits in a portal that a static render leaves out, so the
// dialog shows it in place; the save hook is replaced. The form body is real.
const actualDialog = { ...(await import("@/components/ui/dialog")) };
const actualSoa = { ...(await import("../hooks/use-statement-of-applicability")) };
const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;

mock.module("@/components/ui/dialog", () => ({
  ...actualDialog,
  Dialog: passthrough,
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: ({ children }: { children: ReactNode }) => <h2>{children}</h2>,
  DialogDescription: ({ children }: { children: ReactNode }) => <p>{children}</p>,
}));
mock.module("../hooks/use-statement-of-applicability", () => ({
  ...actualSoa,
  useSetRequirementApplicability: () => ({ isPending: false, mutate: () => undefined }),
}));
afterAll(() => {
  mock.module("@/components/ui/dialog", () => actualDialog);
  mock.module("../hooks/use-statement-of-applicability", () => actualSoa);
});

const { ApplicabilityDialog } = await import("./applicability-dialog");

const dialog = en.compliance.soa.dialog;

function makeRequirement(
  overrides: Partial<RequirementListResponse> = {}
): RequirementListResponse {
  return {
    id: "r-1",
    key: "ISO27001:2022/A.8.13",
    frameworkKey: "ISO27001:2022",
    code: "A.8.13",
    title: "Information backup",
    description: "Keep copies you can restore.",
    guidance: "Daily immutable backups.",
    theme: "TECHNOLOGICAL",
    applicable: true,
    justification: null,
    applicabilityUpdatedAt: null,
    applicabilityUpdatedById: null,
    applicabilityUpdatedByFirstName: null,
    applicabilityUpdatedByLastName: null,
    status: "IMPLEMENTED",
    controls: [],
    ...overrides,
  };
}

function render(requirement: RequirementListResponse): string {
  return renderToStaticMarkup(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <ApplicabilityDialog requirement={requirement} open onOpenChange={() => undefined} />
    </NextIntlClientProvider>
  );
}

/** The text of the justification field's label. */
const fieldLabel = (html: string): string | undefined =>
  html
    .match(/<label[^>]*for="[^"]*-form-item"[^>]*>([^<]*)<\/label>/g)
    ?.at(-1)
    ?.replace(/<[^>]*>/g, "");

describe("ApplicabilityDialog justification field", () => {
  test("an applicable requirement asks for an optional reason for inclusion", () => {
    const html = render(makeRequirement({ justification: "Customer contracts require it" }));
    expect(fieldLabel(html)).toBe(dialog.inclusionReason);
    expect(html).toContain(dialog.justificationOptionalHint);
    expect(html).not.toContain('<span class="text-destructive text-sm">*</span>');
    expect(html).toContain("Customer contracts require it");
  });

  test("a not applicable requirement asks for a required justification", () => {
    const html = render(makeRequirement({ applicable: false, justification: "No offices" }));
    expect(fieldLabel(html)).toBe(dialog.justification);
    expect(html).toContain(dialog.justificationRequiredHint);
    expect(html).toContain('<span class="text-destructive text-sm">*</span>');
    expect(html).toContain("No offices");
  });
});

describe("ApplicabilityDialog validation", () => {
  const t = createTranslator({ locale: "en", messages: en, namespace: "compliance" });
  const resolver = zodResolver(createApplicabilityFormSchema((key) => t(key as never)));
  const resolve = (values: { applicable: "yes" | "no"; justification: string }) =>
    resolver(values, undefined, { fields: {}, shouldUseNativeValidation: false });

  test("not applicable without a justification is refused with the form's message", async () => {
    const result = await resolve({ applicable: "no", justification: "  " });
    expect(result.errors.justification?.message).toBe(
      en.compliance.soa.errors.justificationRequired
    );
  });

  test("applicable saves with and without a reason for inclusion", async () => {
    expect((await resolve({ applicable: "yes", justification: "" })).errors).toEqual({});
    expect((await resolve({ applicable: "yes", justification: "Contract" })).values).toEqual({
      applicable: "yes",
      justification: "Contract",
    });
  });
});

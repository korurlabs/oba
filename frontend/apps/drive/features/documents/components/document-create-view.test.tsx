import { afterAll, afterEach, beforeEach, describe, expect, mock, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import type { ReactNode } from "react";
import { useController, useFormContext } from "react-hook-form";
import { ApiError } from "@oba/shared/api/axios";
import type { DocumentTemplateDetail } from "@oba/shared/features/document-templates/schemas";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import en from "@/locales/en.json";
import type { DocumentCreateViewProps } from "./document-create-view";

// The page with its own form and steps. The queries, the router and the select
// fields, which are portals that need a browser, are stand-ins: a select shows
// its options as buttons.
let template: { data?: { data: DocumentTemplateDetail }; isError: boolean; error?: unknown };
let refusal: unknown;
const requests: unknown[] = [];
const pushed: string[] = [];

const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualForm = { ...(await import("@oba/shared/features/form")) };
const actualTemplates = {
  ...(await import("@oba/shared/features/document-templates/hooks/use-document-templates")),
};
const actualDocuments = { ...(await import("@oba/shared/features/documents/hooks/use-documents")) };
const actualLegalEntities = {
  ...(await import("@oba/shared/features/documents/hooks/use-legal-entities")),
};
const actualFields = {
  ...(await import("@oba/shared/features/documents/components/document-form-fields")),
};
const actualFolders = {
  ...(await import("@/features/document-folders/hooks/use-document-folders")),
};
const actualRelations = { ...(await import("../hooks/use-relation-options")) };

function Choice({ name, options }: { name: string; options: { value: string; label: string }[] }) {
  const { field } = useController({ name, control: useFormContext().control });
  return (
    <div data-field={name}>
      {options.map(({ value, label }) => (
        <button key={value} type="button" onClick={() => field.onChange(value)}>
          {field.value === value ? `[${label}]` : label}
        </button>
      ))}
    </div>
  );
}

mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children, ...props }: { href: string; children: ReactNode }) => (
    <a href={href} {...props}>
      {children}
    </a>
  ),
  useRouter: () => ({ push: (href: string) => pushed.push(href) }),
}));
mock.module("@oba/shared/features/form", () => ({ ...actualForm, SelectField: Choice }));
mock.module("@oba/shared/features/documents/components/document-form-fields", () => ({
  ...actualFields,
  DocumentDetailFields: ({
    legalEntities,
  }: {
    legalEntities: { id: string; shortName: string }[];
  }) => {
    const { getFieldState, getValues, formState } = useFormContext<{ title: string }>();
    return (
      <>
        <Choice
          name="legalEntityId"
          options={legalEntities.map(({ id, shortName }) => ({ value: id, label: shortName }))}
        />
        <p>{`title: ${getValues("title")}`}</p>
        <p>{getFieldState("title", formState).error?.message}</p>
      </>
    );
  },
}));
mock.module("@oba/shared/features/document-templates/hooks/use-document-templates", () => ({
  ...actualTemplates,
  useDocumentTemplate: (id: string) => ({
    ...(id === "" ? { isError: false } : template),
    refetch: () => Promise.resolve(),
  }),
}));
mock.module("@oba/shared/features/documents/hooks/use-documents", () => ({
  ...actualDocuments,
  useCreateDocument: () => ({
    isPending: false,
    mutate: (
      request: unknown,
      handlers: {
        onSuccess: (response: { data: { id: string } }) => void;
        onError: (error: unknown) => void;
      }
    ) => {
      requests.push(request);
      if (refusal) handlers.onError(refusal);
      else handlers.onSuccess({ data: { id: "d-new" } });
    },
  }),
}));
mock.module("@oba/shared/features/documents/hooks/use-legal-entities", () => ({
  ...actualLegalEntities,
  useLegalEntities: () => ({
    data: {
      data: [
        { id: "le-1", shortName: "Korur" },
        { id: "le-2", shortName: "Korurays" },
      ],
    },
    isError: false,
  }),
}));
mock.module("@/features/document-folders/hooks/use-document-folders", () => ({
  ...actualFolders,
  useDocumentFolders: () => ({
    data: {
      data: [
        { id: "f-1", name: "Sales", parentId: null },
        { id: "f-2", name: "Contracts", parentId: "f-1" },
      ],
    },
    isError: false,
    isFetching: false,
  }),
}));
mock.module("../hooks/use-relation-options", () => ({
  ...actualRelations,
  useRelationOptions: () => ({
    options: [{ value: "rel-1", label: "Acme BV" }],
    isLoading: false,
    error: null,
    onSearchChange: () => undefined,
  }),
}));

afterAll(() => {
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/features/form", () => actualForm);
  mock.module("@oba/shared/features/documents/components/document-form-fields", () => actualFields);
  mock.module(
    "@oba/shared/features/document-templates/hooks/use-document-templates",
    () => actualTemplates
  );
  mock.module("@oba/shared/features/documents/hooks/use-documents", () => actualDocuments);
  mock.module("@oba/shared/features/documents/hooks/use-legal-entities", () => actualLegalEntities);
  mock.module("@/features/document-folders/hooks/use-document-folders", () => actualFolders);
  mock.module("../hooks/use-relation-options", () => actualRelations);
});

const { DocumentCreateView } = await import("./document-create-view");
const tr = en.documents.create;

const TEMPLATE: DocumentTemplateDetail = {
  id: "t-1",
  name: "Service agreement",
  type: "CONTRACT",
  language: "NL",
  legalEntityId: "le-2",
  legalEntityShortName: "Korurays",
  ready: true,
  updatedAt: "2026-12-01T09:00:00Z",
  createdAt: "2026-12-01T09:00:00Z",
  pdfUrl: null,
  htmlUrl: null,
} as DocumentTemplateDetail;

const render = (props: Partial<DocumentCreateViewProps> = {}) =>
  renderLive(
    <NextIntlClientProvider locale="en" messages={en} timeZone="UTC">
      <DocumentCreateView templateId="t-1" folderId={null} relationId={null} {...props} />
    </NextIntlClientProvider>
  );

const submit = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};

/** The name of the step the page marks as the current one. */
const currentStep = (screen: Screen) => screen.byAttribute("aria-current", "step")[0]?.text;

beforeEach(() => {
  template = { data: { data: TEMPLATE }, isError: false };
  refusal = undefined;
  requests.length = 0;
  pushed.length = 0;
});
afterEach(cleanup);

describe("DocumentCreateView", () => {
  test("a template fills its fields, and only its own legal entity can issue the document", async () => {
    const screen = await render();

    expect(screen.byTag("h1")[0]?.text).toBe("Service agreement");
    expect(screen.text()).toContain("title: Service agreement");
    expect(screen.byText("[Korurays]")).not.toBeNull();
    expect(screen.byText("Korur")).toBeNull();
    // The relation alone is still to fill.
    expect(screen.byAttribute("role", "status")[0]?.text).toBe("1 field is still empty");
  });

  test("an empty field keeps the page on its first step", async () => {
    const screen = await render();
    await submit(screen);

    expect(currentStep(screen)).toContain(tr.steps.fields);
    expect(requests).toEqual([]);
  });

  test("makes the document in the chosen folder, then opens its page", async () => {
    const screen = await render({ folderId: "f-1", relationId: "rel-1" });

    await submit(screen);
    expect(currentStep(screen)).toContain(tr.steps.place);
    expect(screen.text()).toContain("Acme BV");
    // Another template starts in the same folder, for the same relation.
    expect(screen.byAttribute("href", "/templates?folder=f-1&relation=rel-1")).toHaveLength(2);
    expect(screen.byText("[Sales]")).not.toBeNull();
    expect(requests).toEqual([]);

    await screen.byText("Sales / Contracts")?.click();
    await submit(screen);
    expect(requests).toHaveLength(1);
    expect(requests[0]).toMatchObject({
      templateId: "t-1",
      folderId: "f-2",
      legalEntityId: "le-2",
      title: "Service agreement",
      type: "CONTRACT",
      language: "NL",
    });
    expect(pushed).toEqual(["/documents/d-new"]);
  });

  test("Back returns to the fields with what was filled in", async () => {
    const screen = await render();
    await screen.byText("Acme BV")?.click();
    await submit(screen);
    await screen.byText(tr.back)?.click();

    expect(currentStep(screen)).toContain(tr.steps.fields);
    expect(screen.byText("[Acme BV]")).not.toBeNull();
  });

  test("a field the server refuses brings back the step that holds it", async () => {
    refusal = new ApiError("gone", { status: 404, code: "LGE_NOT_001" });
    const screen = await render({ relationId: "rel-1" });
    await submit(screen);
    await submit(screen);

    expect(requests).toHaveLength(1);
    expect(currentStep(screen)).toContain(tr.steps.fields);
  });

  test("a template that cannot load says so instead of showing the form", async () => {
    template = { isError: true, error: new Error("Network Error") };
    const screen = await render();

    expect(screen.text()).toContain(en.documentTemplates.loadOneError);
    expect(screen.byTag("form")).toHaveLength(0);
  });

  test("without a template the document starts empty, and a single choice is left to make", async () => {
    const screen = await render({ templateId: null });

    expect(screen.byTag("h1")[0]?.text).toBe(en.documents.newTitle);
    expect(screen.byText("Korur")).not.toBeNull();
    expect(screen.text()).toContain(tr.startsEmpty);
  });
});

import { afterAll, afterEach, beforeEach, describe, expect, mock, spyOn, test } from "bun:test";
import { NextIntlClientProvider } from "next-intl";
import { useState, type ReactNode } from "react";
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
let me: { data?: object; isError: boolean };
let canReadRelations: boolean;
let relationGone: boolean;
let folderRetries = 0;
let folders: { data?: { data: object[] }; isError: boolean; error?: unknown };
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
const actualRelationOptions = { ...(await import("../hooks/use-relation-options")) };
const actualRelations = { ...(await import("@/features/relations/hooks/use-relations")) };
const actualAccess = { ...(await import("@/features/relations/hooks/use-can-read-relations")) };
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };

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
  useCreateDocument: () => {
    const [isSuccess, setIsSuccess] = useState(false);
    return {
      isPending: false,
      isSuccess,
      mutate: (
        request: unknown,
        handlers: {
          onSuccess: (response: { data: { id: string } }) => void;
          onError: (error: unknown) => void;
        }
      ) => {
        requests.push(request);
        if (refusal) return handlers.onError(refusal);
        setIsSuccess(true);
        handlers.onSuccess({ data: { id: "d-new" } });
      },
    };
  },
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
    isFetching: false,
    ...folders,
    refetch: () => {
      folderRetries += 1;
      return Promise.resolve();
    },
  }),
}));
mock.module("../hooks/use-relation-options", () => ({
  ...actualRelationOptions,
  useRelationOptions: () => ({
    options: [{ value: "rel-1", label: "Acme BV" }],
    isLoading: false,
    error: null,
    onSearchChange: () => undefined,
  }),
}));
mock.module("@/features/relations/hooks/use-relations", () => ({
  ...actualRelations,
  useRelation: () => ({ isLoadingError: relationGone }),
}));
mock.module("@/features/relations/hooks/use-can-read-relations", () => ({
  ...actualAccess,
  useCanReadRelations: () => canReadRelations,
}));
mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({ ...me, refetch: () => Promise.resolve() }),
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
  mock.module("../hooks/use-relation-options", () => actualRelationOptions);
  mock.module("@/features/relations/hooks/use-relations", () => actualRelations);
  mock.module("@/features/relations/hooks/use-can-read-relations", () => actualAccess);
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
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

/** Moves the clock of the page, which tells a double click from two clicks. */
const realNow = performance.now.bind(performance);
let waited = 0;
const clock = spyOn(performance, "now").mockImplementation(() => realNow() + waited);
afterAll(() => clock.mockRestore());

const submitAtOnce = async (screen: Screen) => {
  await screen.byTag("form")[0]?.submit();
  await screen.settle();
};
const submit = async (screen: Screen) => {
  waited += 1_000;
  await submitAtOnce(screen);
};

/** Whether the button that ends the step can be clicked. */
const canSubmit = (screen: Screen) => screen.byAttribute("type", "submit")[0]?.disabled === false;

/** The name of the step the page marks as the current one. */
const currentStep = (screen: Screen) => screen.byAttribute("aria-current", "step")[0]?.text;

beforeEach(() => {
  template = { data: { data: TEMPLATE }, isError: false };
  refusal = undefined;
  me = { data: { data: {} }, isError: false };
  canReadRelations = true;
  relationGone = false;
  folders = {
    data: {
      data: [
        { id: "f-1", name: "Sales", parentId: null },
        { id: "f-2", name: "Contracts", parentId: "f-1" },
      ],
    },
    isError: false,
  };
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

  test("the template's PDF shows as a bare page, with a link to the full file", async () => {
    const pdfUrl = "https://storage.example.net/oba/0b1c.pdf?sv=2025&sig=a%2Fb";
    template = { data: { data: { ...TEMPLATE, pdfUrl } }, isError: false };
    const screen = await render();

    // The signed link itself stays as it is; the viewer reads what follows "#".
    const [address, options] = screen.byTag("iframe")[0]?.attribute("src")?.split("#") ?? [];
    expect(address).toBe(pdfUrl);
    expect(options).toContain("toolbar=0");
    expect(screen.byText(en.documentTemplates.openPdf)?.attribute("href")).toBe(pdfUrl);
  });

  test("a double click on Continue does not make the document", async () => {
    const screen = await render({ relationId: "rel-1" });
    await submit(screen);
    await submitAtOnce(screen);

    expect(currentStep(screen)).toContain(tr.steps.place);
    expect(requests).toEqual([]);

    await submit(screen);
    expect(requests).toHaveLength(1);
  });

  test("the document can not be made twice while its page opens", async () => {
    const screen = await render({ relationId: "rel-1" });
    await submit(screen);
    expect(canSubmit(screen)).toBe(true);
    await submit(screen);

    expect(pushed).toEqual(["/documents/d-new"]);
    expect(canSubmit(screen)).toBe(false);
  });

  test("a signature from a link says it makes no document and leads to the templates", async () => {
    template = { data: { data: { ...TEMPLATE, type: "SIGNATURE" } }, isError: false };
    const screen = await render({ folderId: "f-1" });

    expect(screen.text()).toContain(tr.signature);
    expect(screen.byText(tr.chooseTemplate)?.attribute("href")).toBe("/templates?folder=f-1");
    expect(screen.byTag("form")).toHaveLength(0);
  });

  test("a member who can not read relations is told so instead of getting the form", async () => {
    canReadRelations = false;
    const screen = await render();

    expect(screen.text()).toContain(en.relations.errors.noOtakAccess);
    expect(screen.byTag("form")).toHaveLength(0);
  });

  test("an unknown user is waited for, and one that can not load is no missing access", async () => {
    canReadRelations = false;
    me = { isError: false };
    const waiting = await render();
    expect(waiting.text()).not.toContain(en.relations.errors.noOtakAccess);
    expect(waiting.byAttribute("aria-busy", "true")).toHaveLength(1);

    me = { isError: true };
    const failed = await render();
    expect(failed.text()).toContain(en.documents.errors.loadHint);
    expect(failed.text()).not.toContain(en.relations.errors.noOtakAccess);
  });

  test("a folder that no longer exists is said, and My files is a choice of its own", async () => {
    const screen = await render({ folderId: "f-gone", relationId: "rel-1" });
    await submit(screen);

    expect(screen.text()).toContain(en.documents.errors.folderNotFound);
    expect(screen.byText(`[${en.documents.title}]`)).toBeNull();
    expect(canSubmit(screen)).toBe(false);

    await screen.byText(en.documents.title)?.click();
    expect(screen.text()).not.toContain(en.documents.errors.folderNotFound);
    await submit(screen);
    expect(requests[0]).toMatchObject({ folderId: null });
  });

  test("a folder whose list failed is not swapped for the root in silence", async () => {
    folders = { isError: true, error: new Error("Network Error") };
    const screen = await render({ folderId: "f-1", relationId: "rel-1" });
    await submit(screen);

    expect(screen.byAttribute("role", "alert")).toHaveLength(1);
    expect(canSubmit(screen)).toBe(false);

    folderRetries = 0;
    await screen.byText(en.errors.tryAgain)?.click();
    expect(folderRetries).toBe(1);
  });

  test("a relation from a link that can not be read counts as an empty field", async () => {
    relationGone = true;
    const screen = await render({ relationId: "rel-gone" });

    expect(screen.byAttribute("role", "status")[0]?.text).toBe("1 field is still empty");
    expect(canSubmit(screen)).toBe(false);
  });
});

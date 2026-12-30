import { afterAll, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { NextIntlClientProvider } from "next-intl";
import { FormProvider, useForm } from "react-hook-form";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import shared from "@oba/shared/locales/en.json";
import { TICKET_COMMENTS_SECTION_ID } from "./ticket-comments-jump";
import en from "@/locales/en.json";
import type { TicketDetailResponse, TicketFormValues } from "../schemas";
import type { TicketKind } from "../lib/ticket-kind";

// Every property row renders as a stand-in that names its field, so a test
// reads which rows the panel shows. The panel's own composition, the type
// chip and the footer are real. Lists come from an empty query cache and the
// server render sends no request.
const actualMe = { ...(await import("@oba/shared/features/users/hooks/use-get-me")) };
const actualNavigation = { ...(await import("@oba/shared/libs/i18n/navigation")) };
const actualProviders = { ...(await import("@oba/shared/providers")) };
const actualSharedForm = { ...(await import("@oba/shared/features/form/components")) };
const actualFormFields = { ...(await import("@/components/ui/form-fields")) };
const actualEditor = { ...(await import("@oba/shared/components/markdown-editor-lazy")) };
const actualAttachments = { ...(await import("@oba/shared/features/attachments")) };
const actualMentions = { ...(await import("@oba/shared/features/mentions")) };
const actualBoardRole = { ...(await import("@/features/boards/hooks/use-board-role")) };
const actualPageTab = { ...(await import("../hooks/use-ticket-page-tab")) };
const actualComments = { ...(await import("./ticket-comments")) };
const actualDrillSection = { ...(await import("./ticket-drill-section")) };
const actualVulnerabilityField = { ...(await import("./ticket-vulnerability-field")) };

function FieldStub({ name }: { name: string }) {
  return <div data-field={name} />;
}

mock.module("@oba/shared/features/users/hooks/use-get-me", () => ({
  ...actualMe,
  useGetMe: () => ({
    data: {
      data: {
        id: "user-1",
        defaultOrganizationId: "org-1",
        organizations: [{ id: "org-1", name: "Org", role: "MEMBER" }],
      },
    },
  }),
}));
mock.module("@oba/shared/libs/i18n/navigation", () => ({
  ...actualNavigation,
  Link: ({ href, children }: { href: string; children?: ReactNode }) => (
    <a href={href}>{children}</a>
  ),
}));
mock.module("@oba/shared/providers", () => ({
  ...actualProviders,
  useRuntimeConfig: () => ({ appUrls: { skills: "https://skills.test" } }),
}));
mock.module("@oba/shared/features/form/components", () => ({
  ...actualSharedForm,
  SelectField: FieldStub,
  SelectFieldStandalone: ({ label }: { label?: string }) => (
    <FieldStub name={label === en.ticket.boardField ? "board" : "sprintId"} />
  ),
}));
mock.module("@/components/ui/form-fields", () => ({
  ...actualFormFields,
  TextField: FieldStub,
  SelectField: FieldStub,
  DateField: FieldStub,
}));
mock.module("@oba/shared/components/markdown-editor-lazy", () => ({
  ...actualEditor,
  MarkdownEditor: ({ mentions }: { mentions?: boolean }) => (
    <div data-editor-mentions={String(mentions ?? false)} />
  ),
}));
mock.module("@oba/shared/features/attachments", () => ({
  ...actualAttachments,
  AttachmentSection: () => <div />,
}));
mock.module("@oba/shared/features/mentions", () => ({
  ...actualMentions,
  MentionedInPanel: ({ type, id }: { type: string; id: string }) => (
    <div data-mentioned-in={`${type}:${id}`} />
  ),
}));
mock.module("@/features/boards/hooks/use-board-role", () => ({
  ...actualBoardRole,
  useBoardRole: () => ({ currentUserRole: "MEMBER", canEdit: true, isLoading: false }),
}));
mock.module("../hooks/use-ticket-page-tab", () => ({
  ...actualPageTab,
  useTicketPageTab: () => ["details", () => undefined],
}));
mock.module("./ticket-comments", () => ({
  ...actualComments,
  TicketComments: () => <div data-comments="" />,
}));
mock.module("./ticket-drill-section", () => ({
  ...actualDrillSection,
  TicketDrillSection: () => <FieldStub name="drill" />,
}));
mock.module("./ticket-vulnerability-field", () => ({
  ...actualVulnerabilityField,
  TicketVulnerabilityField: () => <FieldStub name="vulnerabilityId" />,
}));

afterAll(() => {
  mock.module("@oba/shared/features/users/hooks/use-get-me", () => actualMe);
  mock.module("@oba/shared/libs/i18n/navigation", () => actualNavigation);
  mock.module("@oba/shared/providers", () => actualProviders);
  mock.module("@oba/shared/features/form/components", () => actualSharedForm);
  mock.module("@/components/ui/form-fields", () => actualFormFields);
  mock.module("@oba/shared/components/markdown-editor-lazy", () => actualEditor);
  mock.module("@oba/shared/features/attachments", () => actualAttachments);
  mock.module("@oba/shared/features/mentions", () => actualMentions);
  mock.module("@/features/boards/hooks/use-board-role", () => actualBoardRole);
  mock.module("../hooks/use-ticket-page-tab", () => actualPageTab);
  mock.module("./ticket-comments", () => actualComments);
  mock.module("./ticket-drill-section", () => actualDrillSection);
  mock.module("./ticket-vulnerability-field", () => actualVulnerabilityField);
});

const { TicketFormFields } = await import("./ticket-form-fields");

const messages = { ...shared, ...en };

/** The values a new ticket starts with, as `useTicketForm` sets them. */
const NEW_TICKET: Partial<TicketFormValues> = {
  title: "",
  type: "FEATURE",
  priority: "MEDIUM",
  status: "TODO",
  weight: 1,
  missionRank: "M",
  parentId: "none",
};

function Harness({
  mode,
  kind,
  values,
  ticket,
  withTabs,
}: {
  mode: "create" | "edit";
  kind: TicketKind | null;
  values: Partial<TicketFormValues>;
  ticket: TicketDetailResponse | null;
  withTabs?: boolean;
}) {
  const form = useForm<TicketFormValues>({ defaultValues: { ...NEW_TICKET, ...values } });
  return (
    <FormProvider {...form}>
      <TicketFormFields
        mode={mode}
        kind={kind}
        withTabs={withTabs}
        activeTicketId={ticket?.id ?? null}
        ticket={ticket}
        isTicketLoading={false}
        isSaving={false}
        boardSelector={{
          selectedBoardId: "board-1",
          setSelectedBoardId: () => undefined,
          boardSelectOptions: [],
          isLoading: false,
        }}
        renderBoardOption={() => null}
        renderBoardValue={() => null}
        availableUsers={[]}
        boardMembersState={{ isLoading: false, isError: false, retry: () => undefined }}
        onVersionConflict={async () => undefined}
        availableParentTickets={[{ id: "t-9", key: "OPS-9", title: "Parent" } as never]}
        subTickets={[]}
        subTicketActions={{
          onCreate: async () => true,
          onUpdateTitle: async () => undefined,
          onToggleComplete: async () => undefined,
          onDelete: async () => undefined,
          onReorder: () => undefined,
          onOpenSubTicket: () => undefined,
          onRequestCreate: () => undefined,
        }}
        isCreatingSubTicket={false}
        isSubTicketReorderLocked={false}
        isDeleting={false}
        onDeleteTicket={async () => undefined}
        onFileUpload={async () => ({ url: "", isImage: false, filename: "" })}
        addPendingImage={() => ""}
        removePendingImageBySrc={() => undefined}
        onOpenChange={() => undefined}
        onStagedAttachmentsChange={() => undefined}
        currentBoard={null}
        isBacklog={false}
        isBacklogPending={false}
      />
    </FormProvider>
  );
}

function render(
  mode: "create" | "edit",
  kind: TicketKind | null,
  values: Partial<TicketFormValues> = {},
  ticket: TicketDetailResponse | null = null,
  withTabs = false
): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={messages} timeZone="UTC">
        <Harness mode={mode} kind={kind} values={values} ticket={ticket} withTabs={withTabs} />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

/** The property rows the panel shows, by field name; the title is in every form. */
function shownFields(html: string): string[] {
  return [...html.matchAll(/data-field="([^"]+)"/g)]
    .map((match) => match[1]!)
    .filter((field) => field !== "title")
    .sort();
}

/** The footer's submit button: its text and whether it is disabled. */
function submitButton(html: string): { label: string; disabled: boolean } | null {
  const match = /<button([^>]*type="submit"[^>]*)>([^<]*)</.exec(html);
  if (!match) return null;
  return { label: match[2]!, disabled: match[1]!.includes('disabled=""') };
}

const DRILL_VALUES: Partial<TicketFormValues> = { type: "DRILL" };
const INCIDENT_VALUES: Partial<TicketFormValues> = { type: "INCIDENT", priority: "P2" };

/** A saved ticket with nothing beyond the values a new ticket starts with. */
function savedTicket(overrides: Partial<TicketDetailResponse>): TicketDetailResponse {
  return {
    id: "t-1",
    key: "OPS-1",
    title: "Saved",
    type: "FEATURE",
    priority: "MEDIUM",
    status: "TODO",
    missionRank: "M",
    percentage: 0,
    weight: 1,
    board: { id: "board-1", slug: "ops", name: "Ops", prefix: "OPS" },
    ...overrides,
  } as TicketDetailResponse;
}

describe("TicketFormFields of a generic ticket", () => {
  test("a new ticket shows the type select and every property", () => {
    const html = render("create", null);
    expect(shownFields(html)).toEqual(
      [
        "assigneeIds",
        "board",
        "controlId",
        "dueDate",
        "labelIds",
        "milestoneId",
        "missionRank",
        "parentId",
        "priority",
        "projectId",
        "reviewerIds",
        "sprintId",
        "status",
        "type",
        "vulnerabilityId",
        "weight",
      ].sort()
    );
    expect(submitButton(html)?.label).toBe(en.common.create);
  });
});

describe("TicketFormFields of a drill", () => {
  test("a new drill shows its fixed chip and only what a drill is planned with", () => {
    const html = render("create", "drill", DRILL_VALUES);
    expect(shownFields(html)).toEqual(
      ["assigneeIds", "board", "controlId", "drill", "dueDate", "priority", "reviewerIds"].sort()
    );
    expect(html).toContain(">DRILL<");
    expect(html).toContain(`<span class="sr-only">${en.ticket.types.DRILL}</span>`);
  });

  test("its submit reads Create Drill and waits for a complete drill section", () => {
    const incomplete = submitButton(
      render("create", "drill", { ...DRILL_VALUES, title: "Restore" })
    );
    expect(incomplete).toEqual({ label: en.ticket.kind.drill.create, disabled: true });
    const complete = submitButton(
      render("create", "drill", {
        ...DRILL_VALUES,
        title: "Restore",
        drillType: "PROCEDURE_TEST",
        drillRunbookId: "rb-1",
      })
    );
    expect(complete).toEqual({ label: en.ticket.kind.drill.create, disabled: false });
  });

  test("a saved drill adds its status, placement and labels, and keeps its type fixed", () => {
    const html = render("edit", "drill", DRILL_VALUES, savedTicket({ type: "DRILL" }));
    expect(shownFields(html)).toEqual(
      [
        "assigneeIds",
        "board",
        "controlId",
        "drill",
        "dueDate",
        "labelIds",
        "priority",
        "reviewerIds",
        "sprintId",
        "status",
      ].sort()
    );
    expect(submitButton(html)?.label).toBe(en.common.save);
  });

  test("a saved drill still shows a left-out field that holds a value", () => {
    const html = render(
      "edit",
      "drill",
      DRILL_VALUES,
      savedTicket({ type: "DRILL", weight: 5, missionRank: "L" })
    );
    expect(shownFields(html)).toContain("weight");
    expect(shownFields(html)).toContain("missionRank");
    expect(shownFields(html)).not.toContain("milestoneId");
  });
});

describe("TicketFormFields of an incident", () => {
  test("a new incident shows only what declaring one needs", () => {
    const html = render("create", "incident", INCIDENT_VALUES);
    // The playbook row is a shared select too, named by its field.
    expect(shownFields(html)).toEqual(["assigneeIds", "board", "playbookId", "priority"].sort());
    expect(html).toContain(">INCIDENT<");
    expect(submitButton(html)?.label).toBe(en.ticket.kind.incident.create);
  });

  test("a saved incident adds what is filled in while it is worked on", () => {
    const html = render("edit", "incident", INCIDENT_VALUES, savedTicket({ type: "INCIDENT" }));
    expect(shownFields(html)).toEqual(
      [
        "assigneeIds",
        "board",
        "controlId",
        "dueDate",
        "labelIds",
        "playbookId",
        "priority",
        "reviewerIds",
        "sprintId",
        "status",
        "vulnerabilityId",
      ].sort()
    );
  });
});

describe("TicketFormFields description editor", () => {
  /** Whether mentions are on, for each Markdown editor in the form. */
  function editorMentions(html: string): string[] {
    return [...html.matchAll(/data-editor-mentions="([^"]+)"/g)].map((match) => match[1]!);
  }

  test("a new ticket can mention from its description", () => {
    expect(editorMentions(render("create", null))).toEqual(["true"]);
  });

  test.each([
    ["dialog", false],
    ["full page", true],
  ])("a saved ticket in the %s can mention from its description", (_layout, withTabs) => {
    const html = render("edit", null, {}, savedTicket({}), withTabs);
    expect(editorMentions(html)).toEqual(["true"]);
  });
});

describe("TicketFormFields mentions", () => {
  const PANEL = 'data-mentioned-in="TICKET:t-1"';

  /** How many panels sit inside the Comments tab, not merely after it in the markup. */
  function panelsInCommentsTab(html: string): number {
    let found = 0;
    new HTMLRewriter()
      .on(`[role="tabpanel"][id$="-content-comments"] [data-mentioned-in]`, {
        element: () => {
          found += 1;
        },
      })
      .transform(html);
    return found;
  }

  test("the full page shows them in the Comments tab, below the comments", () => {
    const html = render("edit", null, {}, savedTicket({}), true);
    expect(html.split(PANEL)).toHaveLength(2);
    expect(panelsInCommentsTab(html)).toBe(1);
    expect(html.indexOf("data-comments")).toBeGreaterThan(-1);
    expect(html.indexOf(PANEL)).toBeGreaterThan(html.indexOf("data-comments"));
  });

  test("the dialog shows them between the comments and the danger zone", () => {
    const html = render("edit", null, {}, savedTicket({}));
    expect(html.split(PANEL)).toHaveLength(2);
    expect(html.indexOf(en.ticket.subTickets.title)).toBeLessThan(html.indexOf("data-comments"));
    expect(html.indexOf("data-comments")).toBeLessThan(html.indexOf(PANEL));
    expect(html.indexOf(PANEL)).toBeLessThan(html.indexOf(en.ticket.dangerZone));
  });

  test.each([
    ["dialog", false],
    ["full page", true],
  ])("a new ticket in the %s shows none", (_layout, withTabs) => {
    expect(render("create", null, {}, null, withTabs)).not.toContain("data-mentioned-in");
  });
});

describe("TicketFormFields comments in the dialog", () => {
  test("a saved ticket shows its comments once, in the section the header count jumps to", () => {
    const html = render("edit", null, {}, savedTicket({}));
    const section = html.indexOf(`<section id="${TICKET_COMMENTS_SECTION_ID}"`);
    expect(section).toBeGreaterThan(-1);
    expect(html.indexOf("data-comments")).toBeGreaterThan(section);
    expect(html.split("data-comments")).toHaveLength(2);
  });

  test("a new ticket, which has none yet, shows no comments section", () => {
    expect(render("create", null, {}, null)).not.toContain(TICKET_COMMENTS_SECTION_ID);
  });
});

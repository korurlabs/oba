import { afterAll, afterEach, describe, expect, mock, test } from "bun:test";
import type { ReactNode } from "react";
import { renderToStaticMarkup } from "react-dom/server";
import { FormProvider, useForm, type UseFormReturn } from "react-hook-form";
import { NextIntlClientProvider } from "next-intl";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { cleanup, renderLive } from "@oba/shared/testing/live-render";
import shared from "@oba/shared/locales/en.json";
import en from "@/locales/en.json";
import { ticketEditFormValues, type TicketPickerUser } from "../hooks/use-ticket-form";
import { toTicketUpdateRequest } from "../lib/ticket-update-payload";
import type { TicketDetailResponse, TicketFormValues, TicketUpdateRequest } from "../schemas";

// The dialog's content sits in a portal that the stand-in DOM leaves out, so it
// renders in place; `requestClose` is what Escape, a click outside and the X do.
// The update stays open until the test answers it.
const actualDialog = { ...(await import("@oba/ui/sky/dialog")) };
const actualApi = { ...(await import("../api")) };
let requestClose: () => void = () => undefined;
let answerUpdate: () => void = () => undefined;

const passthrough = ({ children }: { children?: ReactNode }) => <div>{children}</div>;
mock.module("@oba/ui/sky/dialog", () => ({
  ...actualDialog,
  Dialog: (props: {
    open: boolean;
    onOpenChange: (open: boolean) => void;
    children?: ReactNode;
  }) => {
    requestClose = () => props.onOpenChange(false);
    return props.open ? <div>{props.children}</div> : null;
  },
  DialogContent: passthrough,
  DialogHeader: passthrough,
  DialogFooter: passthrough,
  DialogTitle: passthrough,
  DialogDescription: passthrough,
}));
mock.module("../api", () => ({
  ...actualApi,
  updateTicket: (_boardId: string, _ticketId: string, body: TicketUpdateRequest) =>
    new Promise((resolve) => {
      answerUpdate = () =>
        resolve({ success: true, message: "ok", data: { ...DRILL, version: body.version! + 1 } });
    }),
}));
afterAll(() => {
  mock.module("@oba/ui/sky/dialog", () => actualDialog);
  mock.module("../api", () => actualApi);
});

const {
  addAgentToTicketForm,
  DrillAgentChoice,
  DrillAgentForm,
  drillAgentOptions,
  isDrillStartable,
  TicketDrillStart,
} = await import("./ticket-drill-start");

afterEach(cleanup);

const t = en.ticket.drill.start;

const DRILL = {
  id: "ticket-1",
  type: "DRILL",
  status: "TODO",
  board: { id: "board-1" },
  assignees: [],
} as unknown as TicketDetailResponse;

function user(
  id: string,
  kind: "HUMAN" | "AGENT",
  kazanAccess = true,
  flow: "ROUTINE" | "API" = "ROUTINE"
): TicketPickerUser {
  const agentFlow = kind === "AGENT" ? flow : null;
  return { id, firstName: id, lastName: "", kind, agentFlow, kazanAccess } as TicketPickerUser;
}

function form(users: TicketPickerUser[], ticket = DRILL, hasUnsavedChanges = false): string {
  return renderToStaticMarkup(
    <QueryClientProvider client={new QueryClient()}>
      <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
        <DrillAgentForm
          ticket={ticket}
          users={users}
          hasUnsavedChanges={hasUnsavedChanges}
          isStarting={false}
          onStart={() => undefined}
          onClose={() => undefined}
        />
      </NextIntlClientProvider>
    </QueryClientProvider>
  );
}

/** Whether the Start button, the last one of the form, is disabled. */
function isStartDisabled(html: string): boolean {
  return /\sdisabled=""/.test(html.match(/<button[^>]*>/g)!.at(-1)!);
}

describe("isDrillStartable", () => {
  test("is true only for a drill in To Do on a board", () => {
    expect(isDrillStartable(DRILL)).toBe(true);
    expect(isDrillStartable({ ...DRILL, status: "IN_PROGRESS" })).toBe(false);
    expect(isDrillStartable({ ...DRILL, status: "DONE" })).toBe(false);
    expect(isDrillStartable({ ...DRILL, type: "FEATURE" })).toBe(false);
    expect(isDrillStartable({ ...DRILL, board: undefined })).toBe(false);
  });
});

describe("drillAgentOptions", () => {
  test("offers agents only, and one without Kazan access only when it is on the ticket", () => {
    const users = [
      user("Ada", "HUMAN"),
      user("Builder", "AGENT"),
      user("Closed", "AGENT", false),
      user("Assigned", "AGENT", false),
    ];
    expect(drillAgentOptions(users, ["Assigned"]).map((option) => option.value)).toEqual([
      "Builder",
      "Assigned",
    ]);
  });

  test("leaves out an agent the server runs itself, on the ticket or not", () => {
    const users = [user("Api", "AGENT", true, "API"), user("Builder", "AGENT")];
    for (const assigneeIds of [[], ["Api"]]) {
      expect(drillAgentOptions(users, assigneeIds).map((option) => option.value)).toEqual([
        "Builder",
      ]);
    }
  });
});

describe("addAgentToTicketForm", () => {
  async function liveForm(ticket: TicketDetailResponse) {
    let form: UseFormReturn<TicketFormValues> | undefined;
    function Probe() {
      form = useForm<TicketFormValues>({ defaultValues: ticketEditFormValues(ticket) });
      return null;
    }
    const screen = await renderLive(<Probe />);
    return { form: form!, screen };
  }

  const saved = {
    ...DRILL,
    title: "Saved",
    assignees: [{ userId: "person-1" }],
    version: 3,
  } as TicketDetailResponse;

  test("the save after a start keeps the agent, and unsaved changes stay", async () => {
    const { form, screen } = await liveForm(saved);
    await screen.act(() => form.setValue("title", "Typed, not saved", { shouldDirty: true }));
    await screen.act(() => addAgentToTicketForm(form, "agent-1"));

    const values = form.getValues();
    const request = toTicketUpdateRequest(
      { ...saved, version: 4 },
      { title: values.title, assigneeIds: values.assigneeIds }
    );
    expect(request.assigneeIds).toEqual(["person-1", "agent-1"]);
    expect(request.title).toBe("Typed, not saved");
  });

  test("does not add an agent twice", async () => {
    const { form, screen } = await liveForm(saved);
    await screen.act(() => addAgentToTicketForm(form, "person-1"));

    expect(form.getValues("assigneeIds")).toEqual(["person-1"]);
  });
});

describe("TicketDrillStart", () => {
  test("cannot be closed while it starts, and the ticket form then holds the agent", async () => {
    const saved = {
      ...DRILL,
      assignees: [{ userId: "person-1" }],
      version: 3,
    } as TicketDetailResponse;
    let form: UseFormReturn<TicketFormValues> | undefined;
    function Ticket() {
      form = useForm<TicketFormValues>({ defaultValues: ticketEditFormValues(saved) });
      return (
        <FormProvider {...form}>
          <TicketDrillStart
            ticket={saved}
            boardId="board-1"
            users={[user("Builder", "AGENT")]}
            members={{ isLoading: false, isError: false, retry: () => undefined }}
            onVersionConflict={async () => undefined}
          />
        </FormProvider>
      );
    }
    const screen = await renderLive(
      <QueryClientProvider client={new QueryClient()}>
        <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
          <Ticket />
        </NextIntlClientProvider>
      </QueryClientProvider>
    );
    await screen.byText(t.button)!.click();
    await screen.byText(t.confirm)!.click();
    // The pending state reaches the dialog a tick after the press.
    await screen.settle();

    await screen.act(() => requestClose());
    expect(screen.text()).toContain(t.title);
    expect(form!.getValues("assigneeIds")).toEqual(["person-1"]);

    await screen.act(() => answerUpdate());
    await screen.settle();
    expect(form!.getValues("assigneeIds")).toEqual(["person-1", "Builder"]);
    expect(screen.text()).not.toContain(t.title);
  });
});

describe("DrillAgentChoice", () => {
  function choice(state: { isLoading: boolean; isError: boolean }): string {
    return renderToStaticMarkup(
      <NextIntlClientProvider locale="en" messages={{ ...shared, ...en }} timeZone="UTC">
        <DrillAgentChoice members={{ ...state, retry: () => undefined }}>
          the choice
        </DrillAgentChoice>
      </NextIntlClientProvider>
    );
  }

  test("waits for the members of the board before it offers a choice", () => {
    const html = choice({ isLoading: true, isError: false });
    expect(html).toContain(t.loading);
    expect(html).not.toContain("the choice");
  });

  test("says that the agents could not be loaded and offers a retry", () => {
    const html = choice({ isLoading: false, isError: true });
    expect(html).toContain(t.loadFailed);
    expect(html).toContain(t.retry);
    expect(html).not.toContain("the choice");
  });

  test("offers the choice once the members are read", () => {
    expect(choice({ isLoading: false, isError: false })).toContain("the choice");
  });
});

describe("DrillAgentForm", () => {
  test("chooses the only agent up front", () => {
    const html = form([user("Ada", "HUMAN"), user("Builder", "AGENT")]);
    expect(html).toContain("Builder");
    expect(isStartDisabled(html)).toBe(false);
  });

  test("asks for a choice between several agents", () => {
    const html = form([user("Builder", "AGENT"), user("Tester", "AGENT")]);
    expect(html).toContain(t.agentPlaceholder);
    expect(isStartDisabled(html)).toBe(true);
  });

  test("chooses the agent that is on the ticket", () => {
    const assigned = { ...DRILL, assignees: [{ userId: "Tester" }] } as TicketDetailResponse;
    const html = form([user("Builder", "AGENT"), user("Tester", "AGENT")], assigned);
    expect(html).toContain("Tester");
    expect(isStartDisabled(html)).toBe(false);
  });

  test("says so when the board has no agent", () => {
    expect(form([user("Ada", "HUMAN")])).toContain(t.noAgents);
  });

  test("warns about unsaved changes only when there are any", () => {
    expect(form([user("Builder", "AGENT")], DRILL, true)).toContain(t.unsaved);
    expect(form([user("Builder", "AGENT")])).not.toContain(t.unsaved);
  });
});

import { afterEach, describe, expect, test } from "bun:test";
import { useForm, type UseFormReturn } from "react-hook-form";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { toTicketUpdateRequest } from "../lib/ticket-update-payload";
import type { TicketDetailResponse, TicketFormValues } from "../schemas";
import {
  createTicketWriteQueue,
  reloadTicketFormAfterConflict,
  ticketEditFormValues,
} from "./use-ticket-form";

// The form is a real react-hook-form form, kept live so a reset and the
// dirty state behave as in the ticket form.

const LOADED: TicketDetailResponse = {
  id: "ticket-1",
  createdAt: "2026-12-01T10:00:00Z",
  updatedAt: "2026-12-01T10:00:00Z",
  title: "Fix the login",
  description: "The login fails",
  key: "WEB-1",
  displayOrder: 0,
  type: "BUG",
  status: "TODO",
  priority: "MEDIUM",
  missionRank: "M",
  percentage: 0,
  hasAgentRuns: false,
  version: 3,
};

/** The ticket after another user raised its priority and rewrote its description. */
const CHANGED_BY_OTHER: TicketDetailResponse = {
  ...LOADED,
  priority: "HIGH",
  description: "The login fails on Safari",
  version: 4,
};

afterEach(cleanup);

type LiveForm = { form: UseFormReturn<TicketFormValues>; screen: Screen };

async function renderForm(detail: TicketDetailResponse): Promise<LiveForm> {
  let form: UseFormReturn<TicketFormValues> | undefined;
  function Probe() {
    form = useForm<TicketFormValues>({ defaultValues: ticketEditFormValues(detail) });
    return null;
  }
  const screen = await renderLive(<Probe />);
  if (form === undefined) throw new Error("the probe did not render");
  return { form, screen };
}

describe("reloadTicketFormAfterConflict", () => {
  test("keeps the user's edit and takes the other user's change for every untouched field", async () => {
    const { form, screen } = await renderForm(LOADED);
    await screen.act(() => {
      form.setValue("title", "Fix the login on mobile", { shouldDirty: true });
    });

    await screen.act(() => reloadTicketFormAfterConflict(form, CHANGED_BY_OTHER));

    const values = form.getValues();
    expect(values.title).toBe("Fix the login on mobile");
    expect(values.priority).toBe("HIGH");
    expect(values.description).toBe("The login fails on Safari");
  });

  test("the next save carries the new version and does not write the stale values back", async () => {
    const { form, screen } = await renderForm(LOADED);
    await screen.act(() => {
      form.setValue("title", "Fix the login on mobile", { shouldDirty: true });
    });

    await screen.act(() => reloadTicketFormAfterConflict(form, CHANGED_BY_OTHER));
    const values = form.getValues();
    const request = toTicketUpdateRequest(CHANGED_BY_OTHER, {
      title: values.title,
      description: values.description,
      priority: values.priority,
    });

    expect(request.version).toBe(4);
    expect(request.title).toBe("Fix the login on mobile");
    expect(request.priority).toBe("HIGH");
    expect(request.description).toBe("The login fails on Safari");
  });

  test("an edit the user made stays even where the other user changed the same field", async () => {
    const { form, screen } = await renderForm(LOADED);
    await screen.act(() => {
      form.setValue("priority", "LOW", { shouldDirty: true });
    });

    await screen.act(() => reloadTicketFormAfterConflict(form, CHANGED_BY_OTHER));

    expect(form.getValues("priority")).toBe("LOW");
    expect(form.getFieldState("priority").isDirty).toBe(true);
  });
});

/**
 * A stand-in server holding one ticket: a read answers the stored detail after
 * a tick, and a save is refused when it sends an outdated version, else it
 * raises the version after a tick, as the update endpoint does.
 */
function ticketServer(detail: TicketDetailResponse) {
  let stored = detail;
  const sentVersions: number[] = [];
  const tick = () => new Promise((resolve) => setTimeout(resolve, 0));
  return {
    sentVersions,
    title: () => stored.title,
    read: async (): Promise<TicketDetailResponse> => {
      await tick();
      return stored;
    },
    save: async (request: { title: string; version: number }): Promise<void> => {
      sentVersions.push(request.version);
      await tick();
      if (request.version !== stored.version) throw new Error("KAZ_STA_043");
      stored = { ...stored, title: request.title, version: stored.version + 1 };
    },
  };
}

describe("createTicketWriteQueue", () => {
  test("a quick second rename of one ticket sends the version the first one raised", async () => {
    const server = ticketServer(LOADED);
    const writes = createTicketWriteQueue();
    const rename = (title: string) =>
      writes(LOADED.id, async () => server.save(toTicketUpdateRequest(await server.read(), { title })));

    await Promise.all([rename("Fix the login form"), rename("Fix the login page")]);

    expect(server.sentVersions).toEqual([3, 4]);
    expect(server.title()).toBe("Fix the login page");
  });

  test("a failed write reaches its caller and the next write still runs", async () => {
    const writes = createTicketWriteQueue();
    const ran: string[] = [];

    const failed = writes(LOADED.id, () => Promise.reject(new Error("refused")));
    const next = writes(LOADED.id, async () => {
      ran.push("next");
      return "saved";
    });

    await expect(failed).rejects.toThrow("refused");
    expect(await next).toBe("saved");
    expect(ran).toEqual(["next"]);
  });

  test("writes of different tickets do not wait for each other", async () => {
    const writes = createTicketWriteQueue();
    let releaseFirst: () => void = () => undefined;
    const first = writes("ticket-1", () => new Promise<void>((resolve) => (releaseFirst = resolve)));

    expect(await writes("ticket-2", async () => "other")).toBe("other");
    releaseFirst();
    await first;
  });
});

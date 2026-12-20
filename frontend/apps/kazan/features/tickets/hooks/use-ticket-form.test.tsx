import { afterEach, describe, expect, test } from "bun:test";
import { useForm, type UseFormReturn } from "react-hook-form";
import { cleanup, renderLive, type Screen } from "@oba/shared/testing/live-render";
import { toTicketUpdateRequest } from "../lib/ticket-update-payload";
import type { TicketDetailResponse, TicketFormValues } from "../schemas";
import { reloadTicketFormAfterConflict, ticketEditFormValues } from "./use-ticket-form";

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

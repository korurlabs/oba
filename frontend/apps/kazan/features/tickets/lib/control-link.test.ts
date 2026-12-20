import { describe, expect, test } from "bun:test";

import { ApiError } from "@oba/shared/api/axios";
import {
  TICKET_ERROR_CODES,
  TICKET_NO_CONTROL_VALUE,
  ticketDetailResponseSchema,
  ticketListResponseSchema,
  ticketUpdateRequestSchema,
} from "../schemas";
import { controlIdForCreate, controlLinkUpdate } from "./control-link";
import { toTicketUpdateRequest } from "./ticket-update-payload";
import { isControlRejected } from "./ticket-errors";

const CONTROL = { id: "control-1", key: "KCTL-01", name: "Access review", outcome: "PASS" as const };

describe("controlIdForCreate", () => {
  test("sends the chosen control", () => {
    expect(controlIdForCreate("control-1")).toBe("control-1");
  });

  test("sends no control for the no-control choice or an empty value", () => {
    expect(controlIdForCreate(TICKET_NO_CONTROL_VALUE)).toBeUndefined();
    expect(controlIdForCreate(undefined)).toBeUndefined();
  });
});

describe("controlLinkUpdate", () => {
  test("leaves an unchanged control out, so the detail's link is sent back", () => {
    expect(controlLinkUpdate("control-1", "control-1")).toEqual({});
  });

  test("sends a new control", () => {
    expect(controlLinkUpdate("control-2", "control-1")).toEqual({ controlId: "control-2" });
    expect(controlLinkUpdate("control-2", undefined)).toEqual({ controlId: "control-2" });
  });

  test("clears the control with null when none is chosen for a linked ticket", () => {
    expect(controlLinkUpdate(TICKET_NO_CONTROL_VALUE, "control-1")).toEqual({ controlId: null });
  });

  test("leaves the control out for none on a ticket without one", () => {
    expect(controlLinkUpdate(TICKET_NO_CONTROL_VALUE, undefined)).toEqual({});
    expect(controlLinkUpdate(undefined, undefined)).toEqual({});
  });
});

describe("ticket control schemas", () => {
  const detail = {
    id: "ticket-1",
    createdAt: "2026-12-01T10:00:00Z",
    updatedAt: "2026-12-01T10:00:00Z",
    title: "Review access",
    key: "SEC-1",
    displayOrder: 0,
    type: "FEATURE",
    status: "TODO",
    priority: "MEDIUM",
    percentage: 0,
    hasAgentRuns: false,
    version: 0,
  };

  test("the detail and list read a linked control", () => {
    expect(ticketDetailResponseSchema.parse({ ...detail, control: CONTROL }).control).toEqual(
      CONTROL,
    );
    expect(
      ticketListResponseSchema.parse({ ...detail, missionRank: "M", control: CONTROL }).control,
    ).toEqual(CONTROL);
  });

  test("the detail reads a null control, as a guest receives it", () => {
    expect(ticketDetailResponseSchema.parse({ ...detail, control: null }).control).toBeNull();
  });

  test("the full update request clears the control with null", () => {
    const parsed = ticketDetailResponseSchema.parse(detail);
    const request = toTicketUpdateRequest(parsed, { controlId: null });
    expect(ticketUpdateRequestSchema.parse(request).controlId).toBeNull();
  });
});

describe("isControlRejected", () => {
  test("recognises the refusal of a control of another organization", () => {
    const error = new ApiError("refused", {
      status: 422,
      code: TICKET_ERROR_CODES.controlNotFound,
      errorValues: { controlId: "control-1" },
    });
    expect(isControlRejected(error)).toBe(true);
  });

  test("ignores other refusals", () => {
    const error = new ApiError("refused", { status: 422, code: TICKET_ERROR_CODES.validation });
    expect(isControlRejected(error)).toBe(false);
    expect(isControlRejected(new Error("network"))).toBe(false);
  });
});

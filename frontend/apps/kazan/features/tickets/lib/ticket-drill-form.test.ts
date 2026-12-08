import { describe, expect, test } from "bun:test";
import {
  MissionRank,
  TICKET_DRILL_LINKS_MAX,
  TicketDrillType,
  TicketPriority,
  TicketType,
  ticketCreateRequestSchema,
  ticketFormSchema,
  ticketUpdateRequestSchema,
  type TicketDetailResponse,
} from "../schemas";
import {
  EMPTY_TICKET_DRILL_FORM_VALUES,
  ticketDrillFormValues,
  ticketDrillRequestFields,
} from "./ticket-drill-form";

const ids = (count: number) => Array.from({ length: count }, (_, index) => `id-${index}`);

function formValues(overrides: Record<string, unknown> = {}) {
  return {
    title: "Restore the backup",
    type: TicketType.DRILL,
    priority: TicketPriority.MEDIUM,
    missionRank: MissionRank.M,
    drillType: TicketDrillType.BACKUP_RESTORE,
    drillPlaybookId: "pb-1",
    ...overrides,
  };
}

function issuePaths(values: Record<string, unknown>): string[] {
  const result = ticketFormSchema.safeParse(values);
  return result.success ? [] : result.error.issues.map((issue) => issue.path.join("."));
}

describe("ticketFormSchema drill rules", () => {
  test("accepts a drill with a type and a playbook and no interval", () => {
    const result = ticketFormSchema.safeParse(formValues({ drillIntervalMonths: "" }));
    expect(result.success).toBe(true);
    expect(result.data?.drillIntervalMonths).toBeUndefined();
  });

  test("reads the interval from the number input's text", () => {
    expect(
      ticketFormSchema.parse(formValues({ drillIntervalMonths: "6" })).drillIntervalMonths
    ).toBe(6);
  });

  test("needs a drill type and a playbook on a DRILL ticket, as the server does", () => {
    expect(issuePaths(formValues({ drillType: undefined, drillPlaybookId: undefined }))).toEqual([
      "drillType",
      "drillPlaybookId",
    ]);
  });

  test("needs neither on another type", () => {
    expect(
      issuePaths(
        formValues({ type: TicketType.FEATURE, drillType: undefined, drillPlaybookId: undefined })
      )
    ).toEqual([]);
  });

  test("keeps the interval within 1 to 36 months, as the server does", () => {
    expect(issuePaths(formValues({ drillIntervalMonths: "0" }))).toEqual(["drillIntervalMonths"]);
    expect(issuePaths(formValues({ drillIntervalMonths: "37" }))).toEqual(["drillIntervalMonths"]);
    expect(issuePaths(formValues({ drillIntervalMonths: "1.5" }))).toEqual(["drillIntervalMonths"]);
    expect(issuePaths(formValues({ drillIntervalMonths: "36" }))).toEqual([]);
  });

  test("allows at most 20 risks and 20 controls", () => {
    expect(TICKET_DRILL_LINKS_MAX).toBe(20);
    expect(issuePaths(formValues({ drillRiskIds: ids(20), drillControlIds: ids(20) }))).toEqual([]);
    expect(issuePaths(formValues({ drillRiskIds: ids(21), drillControlIds: ids(21) }))).toEqual([
      "drillRiskIds",
      "drillControlIds",
    ]);
  });
});

describe("ticket request schemas", () => {
  const drill = {
    type: TicketDrillType.CHAOS_ENGINEERING,
    playbookId: "pb-1",
    intervalMonths: null,
  };

  test("carry the drill, risks and controls with the server's limits", () => {
    for (const schema of [ticketCreateRequestSchema, ticketUpdateRequestSchema]) {
      const base = { title: "Drill", missionRank: MissionRank.M };
      expect(
        schema.safeParse({ ...base, drill, riskIds: ids(20), controlIds: ids(20) }).success
      ).toBe(true);
      expect(schema.safeParse({ ...base, drill: { ...drill, intervalMonths: 37 } }).success).toBe(
        false
      );
      expect(schema.safeParse({ ...base, drill: { ...drill, intervalMonths: 0 } }).success).toBe(
        false
      );
      expect(schema.safeParse({ ...base, riskIds: ids(21) }).success).toBe(false);
      expect(schema.safeParse({ ...base, controlIds: ids(21) }).success).toBe(false);
    }
  });
});

describe("ticketDrillFormValues", () => {
  test("reads the drill, risks and controls of a saved drill ticket", () => {
    const ticket: Pick<TicketDetailResponse, "drill" | "risks" | "controls"> = {
      drill: { type: TicketDrillType.BACKUP_RESTORE, playbookId: "pb-1", intervalMonths: 6 },
      risks: [{ id: "r-1", key: "KRSK-01", title: "Lost backup" }],
      controls: [{ id: "c-1", key: "KCTL-52", title: "Backups are restored" }],
    };
    expect(ticketDrillFormValues(ticket)).toEqual({
      drillType: TicketDrillType.BACKUP_RESTORE,
      drillPlaybookId: "pb-1",
      drillIntervalMonths: 6,
      drillRiskIds: ["r-1"],
      drillControlIds: ["c-1"],
    });
  });

  test("leaves the interval empty for a one-off drill", () => {
    const values = ticketDrillFormValues({
      drill: { type: TicketDrillType.BACKUP_RESTORE, playbookId: "pb-1", intervalMonths: null },
      risks: [],
      controls: [],
    });
    expect(values.drillIntervalMonths).toBeUndefined();
  });

  test("is empty for a ticket that is not a drill", () => {
    expect(ticketDrillFormValues({ drill: null, risks: [], controls: [] })).toEqual(
      EMPTY_TICKET_DRILL_FORM_VALUES
    );
  });
});

describe("ticketDrillRequestFields", () => {
  test("sends the drill and both lists for a DRILL ticket, a missing interval as null", () => {
    expect(
      ticketDrillRequestFields({
        type: TicketType.DRILL,
        drillType: TicketDrillType.DISASTER_RECOVERY,
        drillPlaybookId: "pb-1",
        drillIntervalMonths: undefined,
        drillRiskIds: ["r-1"],
        drillControlIds: undefined,
      })
    ).toEqual({
      drill: { type: TicketDrillType.DISASTER_RECOVERY, playbookId: "pb-1", intervalMonths: null },
      riskIds: ["r-1"],
      controlIds: [],
    });
  });

  test("sends nothing for another type, which the server refuses drill fields on", () => {
    expect(
      ticketDrillRequestFields({
        type: TicketType.BUG,
        drillType: TicketDrillType.DISASTER_RECOVERY,
        drillPlaybookId: "pb-1",
        drillIntervalMonths: 6,
        drillRiskIds: ["r-1"],
        drillControlIds: ["c-1"],
      })
    ).toEqual({});
  });

  const storedDrill = {
    type: TicketDrillType.BACKUP_RESTORE,
    playbookId: "pb-deleted",
    intervalMonths: 6,
  };
  const storedValues = {
    type: TicketType.DRILL,
    drillType: TicketDrillType.BACKUP_RESTORE,
    drillPlaybookId: "pb-deleted",
    drillIntervalMonths: 6,
    drillRiskIds: ["r-1"],
    drillControlIds: [],
  };

  test("leaves the drill out of an update that keeps it, so a deleted playbook is not checked", () => {
    expect(ticketDrillRequestFields(storedValues, storedDrill)).toEqual({
      riskIds: ["r-1"],
      controlIds: [],
    });
    expect(
      ticketDrillRequestFields(
        { ...storedValues, drillIntervalMonths: undefined },
        { ...storedDrill, intervalMonths: null }
      )
    ).toEqual({ riskIds: ["r-1"], controlIds: [] });
  });

  test("sends the drill on an update that changes a drill field", () => {
    for (const change of [
      { drillType: TicketDrillType.DISASTER_RECOVERY },
      { drillPlaybookId: "pb-2" },
      { drillIntervalMonths: undefined },
    ]) {
      const values = { ...storedValues, ...change };
      expect(ticketDrillRequestFields(values, storedDrill).drill).toEqual({
        type: values.drillType,
        playbookId: values.drillPlaybookId,
        intervalMonths: values.drillIntervalMonths ?? null,
      });
    }
  });

  test("sends the drill on an update that makes a ticket a drill", () => {
    expect(ticketDrillRequestFields(storedValues, null).drill).toEqual({
      type: TicketDrillType.BACKUP_RESTORE,
      playbookId: "pb-deleted",
      intervalMonths: 6,
    });
  });
});

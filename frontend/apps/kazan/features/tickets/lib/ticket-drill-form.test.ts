import { describe, expect, test } from "bun:test";
import {
  MissionRank,
  TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH,
  TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH,
  TICKET_DRILL_CHAOS_FORM_FIELDS,
  TICKET_DRILL_HYPOTHESIS_MAX_LENGTH,
  TICKET_DRILL_ROLLBACK_MAX_LENGTH,
  TICKET_DRILL_SCOPE_MAX_LENGTH,
  TicketDrillType,
  TicketDrillTypeSchema,
  TicketPriority,
  TicketStatus,
  TicketType,
  ticketCreateRequestSchema,
  ticketFormSchema,
  ticketUpdateRequestSchema,
  type TicketDetailResponse,
  type TicketDrillResponse,
} from "../schemas";
import {
  EMPTY_TICKET_DRILL_FORM_VALUES,
  drillFieldsClearedByType,
  ticketDrillFormValues,
  ticketDrillRequestFields,
  isTicketDrillFormComplete,
} from "./ticket-drill-form";

const CHAOS_FORM_VALUES = {
  drillHypothesis: "Checkout answers within 2 seconds",
  drillScope: "Staging cluster only",
  drillAllowedFaults: "Stop one node",
  drillAbortConditions: "Error rate above 5%",
  drillRollback: "Restart the node",
};

const CHAOS_REQUEST_FIELDS = {
  hypothesis: "Checkout answers within 2 seconds",
  scope: "Staging cluster only",
  allowedFaults: "Stop one node",
  abortConditions: "Error rate above 5%",
  rollback: "Restart the node",
};

function procedureValues(overrides: Record<string, unknown> = {}) {
  return {
    title: "Restore the backup",
    type: TicketType.DRILL,
    priority: TicketPriority.MEDIUM,
    missionRank: MissionRank.M,
    drillType: TicketDrillType.PROCEDURE_TEST,
    drillRunbookId: "rb-1",
    ...overrides,
  };
}

function responseValues(overrides: Record<string, unknown> = {}) {
  return procedureValues({
    drillType: TicketDrillType.RESPONSE_EXERCISE,
    drillRunbookId: undefined,
    drillPlaybookId: "pb-1",
    ...overrides,
  });
}

function chaosValues(overrides: Record<string, unknown> = {}) {
  return procedureValues({
    drillType: TicketDrillType.CHAOS_EXPERIMENT,
    drillRunbookId: undefined,
    ...CHAOS_FORM_VALUES,
    ...overrides,
  });
}

function issuePaths(values: Record<string, unknown>): string[] {
  const result = ticketFormSchema.safeParse(values);
  return result.success ? [] : result.error.issues.map((issue) => issue.path.join("."));
}

function issueMessages(values: Record<string, unknown>): string[] {
  const result = ticketFormSchema.safeParse(values);
  return result.success ? [] : result.error.issues.map((issue) => issue.message);
}

const LIMITS: Record<(typeof TICKET_DRILL_CHAOS_FORM_FIELDS)[number], number> = {
  drillHypothesis: TICKET_DRILL_HYPOTHESIS_MAX_LENGTH,
  drillScope: TICKET_DRILL_SCOPE_MAX_LENGTH,
  drillAllowedFaults: TICKET_DRILL_ALLOWED_FAULTS_MAX_LENGTH,
  drillAbortConditions: TICKET_DRILL_ABORT_CONDITIONS_MAX_LENGTH,
  drillRollback: TICKET_DRILL_ROLLBACK_MAX_LENGTH,
};

describe("drill types", () => {
  test("are a procedure test, a response exercise and a chaos experiment only", () => {
    expect(TicketDrillTypeSchema.options).toEqual([
      "PROCEDURE_TEST",
      "RESPONSE_EXERCISE",
      "CHAOS_EXPERIMENT",
    ]);
    expect(TicketDrillTypeSchema.safeParse("BACKUP_RESTORE").success).toBe(false);
  });
});

describe("ticketFormSchema drill rules", () => {
  test("accepts a procedure test with a runbook and no interval", () => {
    const result = ticketFormSchema.safeParse(procedureValues({ drillIntervalMonths: "" }));
    expect(result.success).toBe(true);
    expect(result.data?.drillIntervalMonths).toBeUndefined();
  });

  test("reads the interval from the number input's text", () => {
    expect(
      ticketFormSchema.parse(procedureValues({ drillIntervalMonths: "6" })).drillIntervalMonths
    ).toBe(6);
  });

  test("needs a drill type on a DRILL ticket, as the server does", () => {
    expect(
      issuePaths(procedureValues({ drillType: undefined, drillRunbookId: undefined }))
    ).toEqual(["drillType"]);
  });

  test("needs a runbook on a procedure test, and none of the experiment fields", () => {
    expect(issuePaths(procedureValues({ drillRunbookId: undefined }))).toEqual(["drillRunbookId"]);
    expect(issueMessages(procedureValues({ drillRunbookId: undefined }))).toEqual([
      "ticket.drill.runbookRequired",
    ]);
  });

  test("needs no runbook on a chaos experiment", () => {
    expect(issuePaths(chaosValues())).toEqual([]);
  });

  test("needs a playbook on a response exercise, and no runbook", () => {
    expect(issuePaths(responseValues())).toEqual([]);
    expect(issuePaths(responseValues({ drillPlaybookId: undefined }))).toEqual(["drillPlaybookId"]);
    expect(issueMessages(responseValues({ drillPlaybookId: "" }))).toEqual([
      "ticket.drill.playbookRequired",
    ]);
  });

  test("takes a chaos experiment with or without the playbook under test", () => {
    expect(issuePaths(chaosValues({ drillPlaybookId: "pb-1" }))).toEqual([]);
    expect(issuePaths(chaosValues({ drillPlaybookId: undefined }))).toEqual([]);
  });

  test("needs each experiment field on a chaos experiment, a blank one counting as missing", () => {
    for (const field of TICKET_DRILL_CHAOS_FORM_FIELDS) {
      expect(issuePaths(chaosValues({ [field]: "" }))).toEqual([field]);
      expect(issuePaths(chaosValues({ [field]: "   " }))).toEqual([field]);
      expect(issuePaths(chaosValues({ [field]: undefined }))).toEqual([field]);
    }
    expect(
      issueMessages(
        chaosValues({
          drillHypothesis: "",
          drillScope: "",
          drillAllowedFaults: "",
          drillAbortConditions: "",
          drillRollback: "",
        })
      )
    ).toEqual([
      "ticket.drill.hypothesisRequired",
      "ticket.drill.scopeRequired",
      "ticket.drill.allowedFaultsRequired",
      "ticket.drill.abortConditionsRequired",
      "ticket.drill.rollbackRequired",
    ]);
  });

  test("keeps each experiment field within the server's limit", () => {
    for (const field of TICKET_DRILL_CHAOS_FORM_FIELDS) {
      const limit = LIMITS[field];
      expect(issuePaths(chaosValues({ [field]: "a".repeat(limit) }))).toEqual([]);
      expect(issuePaths(chaosValues({ [field]: "a".repeat(limit + 1) }))).toEqual([field]);
    }
    expect(issueMessages(chaosValues({ drillScope: "a".repeat(5001) }))).toEqual([
      "ticket.drill.scopeTooLong",
    ]);
  });

  test("needs nothing on another ticket type", () => {
    expect(
      issuePaths(
        procedureValues({
          type: TicketType.FEATURE,
          drillType: undefined,
          drillRunbookId: undefined,
        })
      )
    ).toEqual([]);
    expect(issuePaths(chaosValues({ type: TicketType.FEATURE, drillHypothesis: "" }))).toEqual([]);
  });

  test("keeps the interval within 1 to 36 months, as the server does", () => {
    expect(issuePaths(procedureValues({ drillIntervalMonths: "0" }))).toEqual([
      "drillIntervalMonths",
    ]);
    expect(issuePaths(procedureValues({ drillIntervalMonths: "37" }))).toEqual([
      "drillIntervalMonths",
    ]);
    expect(issuePaths(procedureValues({ drillIntervalMonths: "1.5" }))).toEqual([
      "drillIntervalMonths",
    ]);
    expect(issuePaths(procedureValues({ drillIntervalMonths: "36" }))).toEqual([]);
  });
});

describe("ticket request schemas", () => {
  const base = { title: "Drill", missionRank: MissionRank.M };
  const procedureDrill = {
    type: TicketDrillType.PROCEDURE_TEST,
    runbookId: "rb-1",
    intervalMonths: null,
  };
  const chaosDrill = {
    type: TicketDrillType.CHAOS_EXPERIMENT,
    intervalMonths: 6,
    ...CHAOS_REQUEST_FIELDS,
  };

  // The update replaces the whole ticket, so its base carries every field.
  const updateBase = {
    ...base,
    description: null,
    type: TicketType.DRILL,
    status: TicketStatus.TODO,
    priority: TicketPriority.MEDIUM,
    projectId: null,
    milestoneId: null,
    controlId: null,
    vulnerabilityId: null,
    playbookId: null,
    parentTicketId: null,
    percentage: 0,
    weight: null,
    rca: null,
    lessonsLearned: null,
    dueDate: null,
    assigneeIds: [],
    reviewerIds: [],
    labelIds: [],
    expiration: null,
    version: 0,
  };

  test("carry a procedure test and a chaos experiment with the server's limits", () => {
    const cases = [
      { schema: ticketCreateRequestSchema, request: base },
      { schema: ticketUpdateRequestSchema, request: updateBase },
    ];
    for (const { schema, request } of cases) {
      expect(schema.safeParse({ ...request, drill: procedureDrill }).success).toBe(true);
      expect(schema.safeParse({ ...request, drill: chaosDrill }).success).toBe(true);
      expect(
        schema.safeParse({ ...request, drill: { ...procedureDrill, intervalMonths: 37 } }).success
      ).toBe(false);
      expect(
        schema.safeParse({ ...request, drill: { ...chaosDrill, rollback: "a".repeat(5001) } })
          .success
      ).toBe(false);
    }
  });

  test("no longer carry drill risks or controls; the drill uses the ticket's control", () => {
    const parsed = ticketCreateRequestSchema.parse({
      ...base,
      controlId: "c-1",
      drill: procedureDrill,
      riskIds: ["r-1"],
      controlIds: ["c-2"],
    });
    expect(parsed.controlId).toBe("c-1");
    expect("riskIds" in parsed).toBe(false);
    expect("controlIds" in parsed).toBe(false);
  });
});

describe("ticketDrillFormValues", () => {
  test("reads a saved procedure test, with empty experiment fields", () => {
    const ticket: Pick<TicketDetailResponse, "drill"> = {
      drill: { type: TicketDrillType.PROCEDURE_TEST, runbookId: "rb-1", intervalMonths: 6 },
    };
    expect(ticketDrillFormValues(ticket)).toStrictEqual({
      drillType: TicketDrillType.PROCEDURE_TEST,
      drillRunbookId: "rb-1",
      drillPlaybookId: undefined,
      drillIntervalMonths: 6,
      drillHypothesis: "",
      drillScope: "",
      drillAllowedFaults: "",
      drillAbortConditions: "",
      drillRollback: "",
      drillScenario: "",
      drillSuccessCriteria: "",
      drillOutcome: undefined,
    });
  });

  test("reads a saved chaos experiment, with no runbook", () => {
    const ticket: Pick<TicketDetailResponse, "drill"> = {
      drill: {
        type: TicketDrillType.CHAOS_EXPERIMENT,
        runbookId: null,
        intervalMonths: null,
        ...CHAOS_REQUEST_FIELDS,
      },
    };
    expect(ticketDrillFormValues(ticket)).toEqual({
      drillType: TicketDrillType.CHAOS_EXPERIMENT,
      drillRunbookId: undefined,
      drillIntervalMonths: undefined,
      ...CHAOS_FORM_VALUES,
      drillScenario: "",
      drillSuccessCriteria: "",
    });
  });

  test("reads a saved response exercise with its playbook", () => {
    const ticket: Pick<TicketDetailResponse, "drill"> = {
      drill: {
        type: TicketDrillType.RESPONSE_EXERCISE,
        runbookId: null,
        playbookId: "pb-1",
        playbookKey: "KPBK-01",
        playbookTitle: "Ransomware response",
        intervalMonths: 12,
      },
    };
    expect(ticketDrillFormValues(ticket)).toMatchObject({
      drillType: TicketDrillType.RESPONSE_EXERCISE,
      drillRunbookId: undefined,
      drillPlaybookId: "pb-1",
      drillIntervalMonths: 12,
    });
  });

  test("is empty for a ticket that is not a drill", () => {
    expect(ticketDrillFormValues({ drill: null })).toEqual(EMPTY_TICKET_DRILL_FORM_VALUES);
  });
});

describe("drillFieldsClearedByType", () => {
  const emptyChaos = {
    drillHypothesis: "",
    drillScope: "",
    drillAllowedFaults: "",
    drillAbortConditions: "",
    drillRollback: "",
  };

  test("a move to a procedure test empties the playbook and the experiment fields and keeps the runbook", () => {
    expect(drillFieldsClearedByType(TicketDrillType.PROCEDURE_TEST)).toStrictEqual({
      drillPlaybookId: undefined,
      ...emptyChaos,
    });
  });

  test("a move to a response exercise empties the runbook and the experiment fields and keeps the playbook", () => {
    expect(drillFieldsClearedByType(TicketDrillType.RESPONSE_EXERCISE)).toStrictEqual({
      drillRunbookId: undefined,
      ...emptyChaos,
    });
  });

  test("a move to a chaos experiment empties the runbook and keeps the playbook and the experiment fields", () => {
    expect(drillFieldsClearedByType(TicketDrillType.CHAOS_EXPERIMENT)).toStrictEqual({
      drillRunbookId: undefined,
    });
  });

  test("no type empties every type's fields", () => {
    expect(drillFieldsClearedByType(undefined)).toStrictEqual({
      drillRunbookId: undefined,
      drillPlaybookId: undefined,
      ...emptyChaos,
    });
  });
});

describe("ticketDrillRequestFields", () => {
  const procedureForm = {
    type: TicketType.DRILL,
    drillType: TicketDrillType.PROCEDURE_TEST,
    drillRunbookId: "rb-1",
    drillIntervalMonths: undefined,
    ...CHAOS_FORM_VALUES,
  };
  const chaosForm = {
    type: TicketType.DRILL,
    drillType: TicketDrillType.CHAOS_EXPERIMENT,
    drillRunbookId: "rb-1",
    drillIntervalMonths: 6,
    ...CHAOS_FORM_VALUES,
  };

  test("a procedure test sends its runbook and leaves the experiment fields out", () => {
    expect(ticketDrillRequestFields(procedureForm)).toEqual({
      drill: { type: TicketDrillType.PROCEDURE_TEST, runbookId: "rb-1", intervalMonths: null },
    });
  });

  test("a chaos experiment sends the five fields, trimmed, and leaves the runbook out", () => {
    expect(
      ticketDrillRequestFields({
        ...chaosForm,
        drillHypothesis: "  Checkout answers within 2 seconds\n",
      })
    ).toEqual({
      drill: { type: TicketDrillType.CHAOS_EXPERIMENT, intervalMonths: 6, ...CHAOS_REQUEST_FIELDS },
    });
  });

  const responseForm = {
    type: TicketType.DRILL,
    drillType: TicketDrillType.RESPONSE_EXERCISE,
    drillRunbookId: undefined,
    drillPlaybookId: "pb-1",
    drillIntervalMonths: 12,
    ...CHAOS_FORM_VALUES,
  };

  test("a response exercise sends its playbook and leaves the runbook and experiment fields out", () => {
    expect(ticketDrillRequestFields(responseForm)).toStrictEqual({
      drill: { type: TicketDrillType.RESPONSE_EXERCISE, playbookId: "pb-1", intervalMonths: 12 },
    });
  });

  test("a response exercise without a playbook sends nothing", () => {
    expect(ticketDrillRequestFields({ ...responseForm, drillPlaybookId: undefined })).toEqual({});
  });

  test("a chaos experiment sends the playbook under test only when one is chosen", () => {
    expect(ticketDrillRequestFields({ ...chaosForm, drillPlaybookId: "pb-2" }).drill).toStrictEqual(
      {
        type: TicketDrillType.CHAOS_EXPERIMENT,
        playbookId: "pb-2",
        intervalMonths: 6,
        ...CHAOS_REQUEST_FIELDS,
      }
    );
    expect(
      "playbookId" in (ticketDrillRequestFields({ ...chaosForm, drillPlaybookId: "" }).drill ?? {})
    ).toBe(false);
  });

  test("a procedure test never sends a playbook", () => {
    expect(
      ticketDrillRequestFields({ ...procedureForm, drillPlaybookId: "pb-1" }).drill
    ).toStrictEqual({
      type: TicketDrillType.PROCEDURE_TEST,
      runbookId: "rb-1",
      intervalMonths: null,
    });
  });

  test("sends no drill risks or controls", () => {
    const fields = ticketDrillRequestFields(procedureForm);
    expect(Object.keys(fields)).toEqual(["drill"]);
  });

  test("sends nothing for another type, which the server refuses drill fields on", () => {
    expect(ticketDrillRequestFields({ ...procedureForm, type: TicketType.BUG })).toEqual({});
    expect(ticketDrillRequestFields({ ...chaosForm, type: TicketType.BUG })).toEqual({});
  });

  const storedProcedure: TicketDrillResponse = {
    type: TicketDrillType.PROCEDURE_TEST,
    runbookId: "rb-deleted",
    intervalMonths: 6,
  };
  const storedProcedureForm = {
    ...procedureForm,
    drillRunbookId: "rb-deleted",
    drillIntervalMonths: 6,
  };

  test("leaves the drill out of an update that keeps it, so a deleted runbook is not checked", () => {
    expect(ticketDrillRequestFields(storedProcedureForm, storedProcedure)).toEqual({});
    expect(
      ticketDrillRequestFields(
        { ...storedProcedureForm, drillIntervalMonths: undefined },
        { ...storedProcedure, intervalMonths: null }
      )
    ).toEqual({});
  });

  test("sends the drill on an update that changes a procedure test field", () => {
    for (const change of [{ drillRunbookId: "rb-2" }, { drillIntervalMonths: undefined }]) {
      const values = { ...storedProcedureForm, ...change };
      expect(ticketDrillRequestFields(values, storedProcedure).drill).toEqual({
        type: TicketDrillType.PROCEDURE_TEST,
        runbookId: values.drillRunbookId,
        intervalMonths: values.drillIntervalMonths ?? null,
      });
    }
  });

  const storedChaos: TicketDrillResponse = {
    type: TicketDrillType.CHAOS_EXPERIMENT,
    runbookId: null,
    intervalMonths: 6,
    ...CHAOS_REQUEST_FIELDS,
  };

  test("compares the experiment fields: an unchanged chaos drill is left out", () => {
    expect(ticketDrillRequestFields(chaosForm, storedChaos)).toEqual({});
    expect(
      ticketDrillRequestFields({ ...chaosForm, drillScope: " Staging cluster only " }, storedChaos)
    ).toEqual({});
  });

  test("sends the chaos drill when one experiment field changes", () => {
    for (const field of TICKET_DRILL_CHAOS_FORM_FIELDS) {
      expect(
        ticketDrillRequestFields({ ...chaosForm, [field]: "Changed" }, storedChaos).drill
      ).toBeDefined();
    }
  });

  test("a move from a procedure test to chaos sends no runbook, which clears it", () => {
    expect(ticketDrillRequestFields(chaosForm, storedProcedure)).toEqual({
      drill: { type: TicketDrillType.CHAOS_EXPERIMENT, intervalMonths: 6, ...CHAOS_REQUEST_FIELDS },
    });
  });

  test("a move from chaos to a procedure test sends no experiment fields, which clears them", () => {
    expect(ticketDrillRequestFields(procedureForm, storedChaos)).toEqual({
      drill: { type: TicketDrillType.PROCEDURE_TEST, runbookId: "rb-1", intervalMonths: null },
    });
  });

  const storedResponse: TicketDrillResponse = {
    type: TicketDrillType.RESPONSE_EXERCISE,
    runbookId: null,
    playbookId: "pb-1",
    intervalMonths: 12,
  };

  test("compares the playbook: an unchanged response exercise is left out, a new playbook is sent", () => {
    expect(ticketDrillRequestFields(responseForm, storedResponse)).toEqual({});
    expect(
      ticketDrillRequestFields({ ...responseForm, drillPlaybookId: "pb-2" }, storedResponse).drill
    ).toStrictEqual({
      type: TicketDrillType.RESPONSE_EXERCISE,
      playbookId: "pb-2",
      intervalMonths: 12,
    });
  });

  test("removing the playbook under test from a chaos experiment sends the drill without it", () => {
    const stored: TicketDrillResponse = { ...storedChaos, playbookId: "pb-1" };
    expect(ticketDrillRequestFields({ ...chaosForm, drillPlaybookId: "pb-1" }, stored)).toEqual({});
    expect(
      ticketDrillRequestFields({ ...chaosForm, drillPlaybookId: "" }, stored).drill
    ).toStrictEqual({
      type: TicketDrillType.CHAOS_EXPERIMENT,
      intervalMonths: 6,
      ...CHAOS_REQUEST_FIELDS,
    });
  });

  test("sends the drill on an update that makes a ticket a drill", () => {
    expect(ticketDrillRequestFields(storedProcedureForm, null).drill).toEqual({
      type: TicketDrillType.PROCEDURE_TEST,
      runbookId: "rb-deleted",
      intervalMonths: 6,
    });
  });
});

describe("isTicketDrillFormComplete", () => {
  const chaos = {
    ...EMPTY_TICKET_DRILL_FORM_VALUES,
    drillType: TicketDrillType.CHAOS_EXPERIMENT,
    drillHypothesis: "Checkout answers",
    drillScope: "Staging",
    drillAllowedFaults: "Stop a node",
    drillAbortConditions: "Errors above 5%",
    drillRollback: "Restart the node",
  };

  test("needs a drill type", () => {
    expect(isTicketDrillFormComplete(EMPTY_TICKET_DRILL_FORM_VALUES)).toBe(false);
  });

  test("a procedure test needs its runbook and a response exercise its playbook", () => {
    const procedure = {
      ...EMPTY_TICKET_DRILL_FORM_VALUES,
      drillType: TicketDrillType.PROCEDURE_TEST,
    };
    expect(isTicketDrillFormComplete(procedure)).toBe(false);
    expect(isTicketDrillFormComplete({ ...procedure, drillRunbookId: "rb-1" })).toBe(true);
    const response = {
      ...EMPTY_TICKET_DRILL_FORM_VALUES,
      drillType: TicketDrillType.RESPONSE_EXERCISE,
    };
    expect(isTicketDrillFormComplete(response)).toBe(false);
    expect(isTicketDrillFormComplete({ ...response, drillPlaybookId: "pb-1" })).toBe(true);
  });

  test("a chaos experiment needs all five fields, not blank", () => {
    expect(isTicketDrillFormComplete(chaos)).toBe(true);
    expect(isTicketDrillFormComplete({ ...chaos, drillRollback: "   " })).toBe(false);
  });
});

describe("scenario, success criteria and outcome", () => {
  const stored = {
    type: TicketDrillType.PROCEDURE_TEST,
    runbookId: "rb-1",
    intervalMonths: null,
    scenario: "Server deleted",
    successCriteria: "All rows are back",
    outcome: null,
  };

  test("any drill type sends them, texts trimmed, and leaves out the empty ones", () => {
    for (const values of [procedureValues, responseValues, chaosValues]) {
      const { drill } = ticketDrillRequestFields(
        ticketFormSchema.parse(
          values({
            drillScenario: " Server deleted ",
            drillSuccessCriteria: "  ",
            drillOutcome: "FAILED",
          })
        )
      );
      expect(drill).toMatchObject({ scenario: "Server deleted", outcome: "FAILED" });
      expect(drill?.successCriteria).toBeUndefined();
    }
  });

  test("a stored drill fills the form, and an outcome alone is a change to send", () => {
    const loaded = ticketDrillFormValues({ drill: stored });
    expect(loaded).toMatchObject({
      drillScenario: "Server deleted",
      drillSuccessCriteria: "All rows are back",
      drillOutcome: undefined,
    });
    const values = { type: TicketType.DRILL, ...loaded };
    expect(ticketDrillRequestFields(values, stored)).toEqual({});
    expect(ticketDrillRequestFields({ ...values, drillOutcome: "PASSED" }, stored).drill).toEqual({
      type: "PROCEDURE_TEST",
      runbookId: "rb-1",
      intervalMonths: null,
      scenario: "Server deleted",
      successCriteria: "All rows are back",
      outcome: "PASSED",
    });
  });

  test("the form reads a cleared outcome as none and refuses a text over the server's limit", () => {
    expect(
      ticketFormSchema.parse(procedureValues({ drillOutcome: "" })).drillOutcome
    ).toBeUndefined();
    expect(issueMessages(procedureValues({ drillScenario: "a".repeat(5001) }))).toEqual([
      "ticket.drill.scenarioTooLong",
    ]);
    expect(issueMessages(procedureValues({ drillSuccessCriteria: "a".repeat(5001) }))).toEqual([
      "ticket.drill.successCriteriaTooLong",
    ]);
  });
});

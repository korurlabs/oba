import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { PLAYBOOK_ERROR_CODES } from "../schemas";
import {
  playbookErrorKey,
  playbookUsage,
  refusedControlIds,
  refusedRunbookIds,
  type PlaybookErrorKey,
} from "./playbook-errors";

describe("playbookErrorKey", () => {
  test("names each refusal the client words itself", () => {
    for (const [key, code] of Object.entries(PLAYBOOK_ERROR_CODES) as [
      PlaybookErrorKey,
      string,
    ][]) {
      expect(playbookErrorKey(new ApiError("refused", { code }))).toBe(key);
    }
  });

  test("tells the in-use refusal and the refused runbook apart", () => {
    expect(playbookErrorKey(new ApiError("refused", { code: "KAZ_STA_042" }))).toBe("inUse");
    expect(playbookErrorKey(new ApiError("refused", { code: "KAZ_VAL_095" }))).toBe(
      "runbookNotFound"
    );
  });

  test("gives null for any other failure, which keeps the server's message", () => {
    expect(playbookErrorKey(new ApiError("boom", { code: "KAZ_STA_040" }))).toBeNull();
    expect(playbookErrorKey(new ApiError("boom"))).toBeNull();
    expect(playbookErrorKey(new Error("boom"))).toBeNull();
  });
});

describe("playbookUsage", () => {
  test("reads the ticket keys and the alert route systems that use the playbook", () => {
    const error = new ApiError("refused", {
      code: "KAZ_STA_042",
      errorValues: { ticketKeys: ["OPS-12"], alertRouteSystemKeys: ["acme", "shop"] },
    });
    expect(playbookUsage(error)).toEqual({
      ticketKeys: ["OPS-12"],
      alertRouteSystemKeys: ["acme", "shop"],
    });
  });

  test("drops values that are not keys and gives empty lists without them", () => {
    const mixed = new ApiError("refused", {
      errorValues: { ticketKeys: ["OPS-12", 7, ""], alertRouteSystemKeys: "acme" },
    });
    expect(playbookUsage(mixed)).toEqual({ ticketKeys: ["OPS-12"], alertRouteSystemKeys: [] });
    expect(playbookUsage(new Error("boom"))).toEqual({ ticketKeys: [], alertRouteSystemKeys: [] });
  });
});

describe("refusedRunbookIds", () => {
  test("reads the deleted or foreign runbooks of KAZ_VAL_095", () => {
    const error = new ApiError("refused", {
      code: "KAZ_VAL_095",
      errorValues: { runbookIds: ["rb-1", "rb-3"] },
    });
    expect(refusedRunbookIds(error)).toEqual(["rb-1", "rb-3"]);
  });

  test("reads the repeated runbooks of a validation refusal", () => {
    const error = new ApiError("refused", {
      code: "GEN_VAL_001",
      errorValues: { runbookIds: ["rb-2"] },
    });
    expect(refusedRunbookIds(error)).toEqual(["rb-2"]);
  });

  test("ignores the old runbooks key of a validation refusal", () => {
    const error = new ApiError("refused", {
      code: "GEN_VAL_001",
      errorValues: { runbooks: ["rb-2"] },
    });
    expect(refusedRunbookIds(error)).toEqual([]);
  });

  test("is empty for any other failure", () => {
    expect(
      refusedRunbookIds(
        new ApiError("refused", { code: "KAZ_STA_042", errorValues: { runbookIds: ["rb-1"] } })
      )
    ).toEqual([]);
    expect(refusedRunbookIds(new Error("boom"))).toEqual([]);
  });
});

describe("refusedControlIds", () => {
  test("reads the controls of KAZ_VAL_108 that are no controls of the organization", () => {
    const error = new ApiError("refused", {
      code: "KAZ_VAL_108",
      errorValues: { controlIds: ["ct-1", "ct-3"] },
    });
    expect(refusedControlIds(error)).toEqual(["ct-1", "ct-3"]);
  });

  test("is empty for any other failure", () => {
    expect(
      refusedControlIds(
        new ApiError("refused", { code: "GEN_VAL_001", errorValues: { controlIds: ["ct-1"] } })
      )
    ).toEqual([]);
    expect(refusedControlIds(new Error("boom"))).toEqual([]);
  });

  test("names the refused controls and words the refusal in each locale", () => {
    for (const messages of [en, nl, tr]) {
      expect(messages.playbooks.errors.controlsRefused).toContain("{keys}");
      expect(messages.playbooks.errors.controlNotFound).not.toBe("");
    }
  });
});

import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { RUNBOOK_ERROR_CODES } from "../schemas";
import { runbookErrorKey, runbookUsage } from "./runbook-errors";

describe("runbookErrorKey", () => {
  test.each([
    ["KAZ_NOT_032", "notFound"],
    ["KAZ_STA_037", "versionOutdated"],
    ["KAZ_STA_040", "inUse"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
  ])("%s maps to %s", (code, key) => {
    expect(runbookErrorKey(new ApiError("refused", { code }))).toBe(key as "invalid");
  });

  test("an unknown code, no code and a plain error give null", () => {
    expect(runbookErrorKey(new ApiError("refused", { code: "OTHER_001" }))).toBeNull();
    expect(runbookErrorKey(new ApiError("refused", { status: 500 }))).toBeNull();
    expect(runbookErrorKey(new Error("boom"))).toBeNull();
  });

  test("every refusal has a message in each locale", () => {
    for (const messages of [en, tr, nl]) {
      for (const key of Object.keys(RUNBOOK_ERROR_CODES)) {
        expect(messages.runbooks.errors).toHaveProperty(key);
      }
    }
  });
});

describe("runbookUsage", () => {
  test("reads the ticket, vulnerability and playbook keys that use the runbook", () => {
    const error = new ApiError("refused", {
      code: "KAZ_STA_040",
      errorValues: {
        ticketKeys: ["OPS-12", "OPS-40"],
        vulnerabilityKeys: ["KVE-03"],
        playbookKeys: ["KPBK-02"],
      },
    });
    expect(runbookUsage(error)).toEqual({
      ticketKeys: ["OPS-12", "OPS-40"],
      vulnerabilityKeys: ["KVE-03"],
      playbookKeys: ["KPBK-02"],
    });
  });

  test("drops values that are not keys and gives empty lists without them", () => {
    const mixed = new ApiError("refused", {
      errorValues: { ticketKeys: ["OPS-12", 7, "", null], vulnerabilityKeys: "KVE-03" },
    });
    expect(runbookUsage(mixed)).toEqual({
      ticketKeys: ["OPS-12"],
      vulnerabilityKeys: [],
      playbookKeys: [],
    });
    const none = { ticketKeys: [], vulnerabilityKeys: [], playbookKeys: [] };
    expect(runbookUsage(new ApiError("refused", { code: "KAZ_STA_040" }))).toEqual(none);
    expect(runbookUsage(new Error("boom"))).toEqual(none);
  });
});

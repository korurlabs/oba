import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import nl from "@/locales/nl.json";
import tr from "@/locales/tr.json";
import { PLAYBOOK_ERROR_CODES } from "../schemas";
import { playbookErrorKey, playbookUsage } from "./playbook-errors";

describe("playbookErrorKey", () => {
  test.each([
    ["KAZ_NOT_031", "notFound"],
    ["KAZ_STA_036", "versionOutdated"],
    ["KAZ_STA_037", "inUse"],
    ["ORG_SEC_003", "notAllowed"],
    ["GEN_VAL_001", "invalid"],
  ])("%s maps to %s", (code, key) => {
    expect(playbookErrorKey(new ApiError("refused", { code }))).toBe(key as "invalid");
  });

  test("an unknown code, no code and a plain error give null", () => {
    expect(playbookErrorKey(new ApiError("refused", { code: "OTHER_001" }))).toBeNull();
    expect(playbookErrorKey(new ApiError("refused", { status: 500 }))).toBeNull();
    expect(playbookErrorKey(new Error("boom"))).toBeNull();
  });

  test("every refusal has a message in each locale", () => {
    for (const messages of [en, tr, nl]) {
      for (const key of Object.keys(PLAYBOOK_ERROR_CODES)) {
        expect(messages.playbooks.errors).toHaveProperty(key);
      }
    }
  });
});

describe("playbookUsage", () => {
  test("reads the ticket and vulnerability keys that use the playbook", () => {
    const error = new ApiError("refused", {
      code: "KAZ_STA_037",
      errorValues: { ticketKeys: ["OPS-12", "OPS-40"], vulnerabilityKeys: ["KVE-03"] },
    });
    expect(playbookUsage(error)).toEqual({
      ticketKeys: ["OPS-12", "OPS-40"],
      vulnerabilityKeys: ["KVE-03"],
    });
  });

  test("drops values that are not keys and gives empty lists without them", () => {
    const mixed = new ApiError("refused", {
      errorValues: { ticketKeys: ["OPS-12", 7, "", null], vulnerabilityKeys: "KVE-03" },
    });
    expect(playbookUsage(mixed)).toEqual({ ticketKeys: ["OPS-12"], vulnerabilityKeys: [] });
    expect(playbookUsage(new ApiError("refused", { code: "KAZ_STA_037" }))).toEqual({
      ticketKeys: [],
      vulnerabilityKeys: [],
    });
    expect(playbookUsage(new Error("boom"))).toEqual({ ticketKeys: [], vulnerabilityKeys: [] });
  });
});

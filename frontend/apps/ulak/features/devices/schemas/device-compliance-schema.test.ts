import { describe, expect, test } from "bun:test";
import en from "../../../locales/en.json";
import nl from "../../../locales/nl.json";
import tr from "../../../locales/tr.json";
import { DeviceComplianceSchema, DeviceRuleKeySchema } from ".";

const finding = {
  ticketKey: "OPS-42",
  title: "Mac C02XG2JHJG5J fails the device rule MACOS_VULNERABILITIES",
  ruleKey: "MACOS_VULNERABILITIES",
  priority: "P1" as const,
  openedAt: "2026-12-22T09:00:00Z",
};

describe("DeviceComplianceSchema", () => {
  test("reads a finding of the macOS vulnerabilities rule", () => {
    const compliance = { deviceId: "dev-1", openFindingCount: 1, openFindings: [finding] };

    expect(DeviceComplianceSchema.parse(compliance)).toEqual(compliance);
  });

  test("reads a finding of the installed app vulnerabilities rule", () => {
    const apps = { ...finding, ticketKey: "OPS-44", ruleKey: "APP_VULNERABILITIES" };
    const compliance = { deviceId: "dev-1", openFindingCount: 1, openFindings: [apps] };

    expect(DeviceComplianceSchema.parse(compliance)).toEqual(compliance);
    expect(DeviceRuleKeySchema.safeParse(apps.ruleKey).success).toBe(true);
  });

  test("reads a rule key this app does not know yet as it came", () => {
    const unknown = { ...finding, ticketKey: "OPS-43", ruleKey: "SCREEN_SHARING" };
    const compliance = {
      deviceId: "dev-1",
      openFindingCount: 2,
      openFindings: [finding, unknown],
    };

    expect(DeviceComplianceSchema.parse(compliance).openFindings).toEqual([finding, unknown]);
  });
});

describe("device rule labels", () => {
  test.each([
    ["en", en],
    ["nl", nl],
    ["tr", tr],
  ] as const)("every device rule has a label in %s", (_locale, messages) => {
    const labels: Record<string, string> = messages.devices.findings.rules;

    for (const ruleKey of DeviceRuleKeySchema.options) {
      expect(labels[ruleKey]).toBeTruthy();
    }
  });
});

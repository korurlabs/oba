import { describe, expect, test } from "bun:test";
import {
  DeviceBaselineSchema,
  DeviceBaselineUpdateRequestSchema,
  deviceBaselineFormSchema,
} from ".";

const t = (key: string, values?: Record<string, number>) =>
  values ? `${key}:${values.min}-${values.max}` : key;

const SETTINGS = {
  fileVaultRequired: true,
  firewallEnabled: true,
  screenLockSeconds: 300,
  minimumPasswordLength: 12,
  updateDeadlineDays: 14,
  minimumMacosVersion: "14.0",
};

describe("DeviceBaselineSchema", () => {
  test("reads the defaults, which carry no change time, no editor and version 0", () => {
    const defaults = {
      ...SETTINGS,
      updatedAt: null,
      updatedById: null,
      updatedByFirstName: null,
      updatedByLastName: null,
      version: 0,
    };
    expect(DeviceBaselineSchema.parse(defaults)).toEqual(defaults);
  });

  test("reads a changed baseline with its editor", () => {
    const changed = {
      ...SETTINGS,
      updatedAt: "2026-12-22T09:30:00Z",
      updatedById: "6f1c2b7e-3d4a-4f5b-9c8d-1e2f3a4b5c6d",
      updatedByFirstName: "Ada",
      updatedByLastName: "Lovelace",
      version: 3,
    };
    expect(DeviceBaselineSchema.parse(changed)).toEqual(changed);
  });

  test("refuses a change time without a zone", () => {
    const result = DeviceBaselineSchema.safeParse({
      ...SETTINGS,
      updatedAt: "2026-12-22T09:30:00",
      updatedById: null,
      updatedByFirstName: null,
      updatedByLastName: null,
      version: 1,
    });
    expect(result.success).toBe(false);
  });
});

describe("DeviceBaselineUpdateRequestSchema", () => {
  test("takes every setting at the backend's bounds", () => {
    for (const request of [
      {
        ...SETTINGS,
        screenLockSeconds: 60,
        minimumPasswordLength: 8,
        updateDeadlineDays: 1,
        version: 0,
      },
      {
        ...SETTINGS,
        screenLockSeconds: 3600,
        minimumPasswordLength: 64,
        updateDeadlineDays: 30,
        version: 2,
      },
    ]) {
      expect(DeviceBaselineUpdateRequestSchema.safeParse(request).success).toBe(true);
    }
  });

  test("refuses a request without the version", () => {
    expect(DeviceBaselineUpdateRequestSchema.safeParse(SETTINGS).success).toBe(false);
  });
});

describe("deviceBaselineFormSchema", () => {
  const schema = deviceBaselineFormSchema(t);

  test("takes the settings and trims the macOS version", () => {
    expect(schema.parse({ ...SETTINGS, minimumMacosVersion: " 15.1.2 " })).toEqual({
      ...SETTINGS,
      minimumMacosVersion: "15.1.2",
    });
  });

  test("names the range of each number outside the backend's bounds", () => {
    const cases = [
      ["screenLockSeconds", 59, "policy.range:60-3600"],
      ["screenLockSeconds", 3601, "policy.range:60-3600"],
      ["minimumPasswordLength", 7, "policy.range:8-64"],
      ["minimumPasswordLength", 65, "policy.range:8-64"],
      ["updateDeadlineDays", 0, "policy.range:1-30"],
      ["updateDeadlineDays", 31, "policy.range:1-30"],
      ["updateDeadlineDays", 1.5, "policy.range:1-30"],
      ["screenLockSeconds", null, "policy.range:60-3600"],
    ] as const;
    for (const [field, value, message] of cases) {
      const result = schema.safeParse({ ...SETTINGS, [field]: value });
      expect(result.success).toBe(false);
      expect(result.error?.issues[0]?.message).toBe(message);
    }
  });

  test("refuses a macOS version the backend refuses", () => {
    for (const version of ["14", "fourteen", "14.0.1.2", "100.0", ""]) {
      const result = schema.safeParse({ ...SETTINGS, minimumMacosVersion: version });
      expect(result.error?.issues[0]?.message).toBe("policy.macosVersionFormat");
    }
  });
});

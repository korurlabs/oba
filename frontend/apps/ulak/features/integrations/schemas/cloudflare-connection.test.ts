import { describe, expect, test } from "bun:test";
import {
  cloudflareConnectionFormSchema,
  cloudflareConnectionRequestSchema,
  cloudflareConnectionSchema,
  cloudflareConnectionUpdateSchema,
} from "./index";

const schema = cloudflareConnectionFormSchema((key) => key);

const AUD = "4714c1358e65fe4b408ad6d432a5f878f08194bdb4752441fd56faefa9b2b6f2";
const valid = { teamDomain: "korur.cloudflareaccess.com", audTag: AUD };

function messageOf(values: Record<string, string>, field: string): string | undefined {
  const result = schema.safeParse(values);
  return result.success
    ? undefined
    : result.error.issues.find((issue) => issue.path[0] === field)?.message;
}

describe("cloudflareConnectionFormSchema", () => {
  test("accepts a team domain under cloudflareaccess.com and a 64 hex AUD tag", () => {
    expect(schema.safeParse(valid).success).toBe(true);
  });

  test("sends the values trimmed and in lower case, as the API requires", () => {
    const result = schema.parse({
      teamDomain: "  Korur.CloudflareAccess.com ",
      audTag: ` ${AUD.toUpperCase()} `,
    });

    expect(result).toEqual(valid);
  });

  test("refuses an empty or foreign team domain", () => {
    for (const teamDomain of [
      "",
      "korur.example.com",
      "cloudflareaccess.com",
      "-a.cloudflareaccess.com",
    ]) {
      expect(messageOf({ ...valid, teamDomain }, "teamDomain")).toBe("teamDomainFormat");
    }
  });

  test("refuses an AUD tag that is not 64 hex characters", () => {
    for (const audTag of ["", AUD.slice(1), `${AUD}0`, `${AUD.slice(1)}g`]) {
      expect(messageOf({ ...valid, audTag }, "audTag")).toBe("audTagFormat");
    }
  });
});

describe("cloudflareConnectionSchema", () => {
  const connection = {
    id: "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b",
    ...valid,
    version: 0,
    createdAt: "2026-12-24T09:30:00Z",
    updatedAt: "2026-12-24T09:30:00Z",
  };

  test("reads the connection as the API answers it", () => {
    expect(cloudflareConnectionSchema.parse(connection)).toEqual(connection);
  });

  test("refuses a timestamp without a zone", () => {
    const result = cloudflareConnectionSchema.safeParse({
      ...connection,
      createdAt: "2026-12-24T09:30:00",
    });

    expect(result.success).toBe(false);
  });
});

describe("cloudflareConnectionRequestSchema and cloudflareConnectionUpdateSchema", () => {
  test("the create body holds the two values", () => {
    expect(cloudflareConnectionRequestSchema.parse(valid)).toEqual(valid);
  });

  test("the update body also carries the version it is based on", () => {
    expect(cloudflareConnectionUpdateSchema.parse({ ...valid, version: 3 })).toEqual({
      ...valid,
      version: 3,
    });
    expect(cloudflareConnectionUpdateSchema.safeParse(valid).success).toBe(false);
  });

  test("refuses a negative or fractional version", () => {
    for (const version of [-1, 1.5]) {
      expect(cloudflareConnectionUpdateSchema.safeParse({ ...valid, version }).success).toBe(false);
    }
  });
});

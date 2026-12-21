import { describe, expect, test } from "bun:test";
import { addMonthsToDateOnly, endOfLocalDayIso } from "./date-only";

/**
 * Runs `endOfLocalDayIso` for each day in a child process started with `TZ`
 * set, because the zone of a running process is fixed when its first Date is
 * made and a later change of `process.env.TZ` does not take effect on every
 * Bun version (it does not on the CI runner).
 */
const MODULE_URL: string = new URL("./date-only.ts", import.meta.url).href;

function endOfDayIn(zone: string, days: string[]): string[] {
  const script = `
    import { endOfLocalDayIso } from ${JSON.stringify(MODULE_URL)};
    console.log(JSON.stringify(${JSON.stringify(days)}.map((day) => endOfLocalDayIso(day))));
  `;
  const result = Bun.spawnSync([process.execPath, "-e", script], {
    env: { ...process.env, TZ: zone },
  });
  if (!result.success) {
    throw new Error(result.stderr.toString());
  }
  return JSON.parse(result.stdout.toString()) as string[];
}

describe("addMonthsToDateOnly", () => {
  test("moves the day by whole months, across a year end", () => {
    expect(addMonthsToDateOnly("2026-12-09", 6)).toBe("2027-06-09");
    expect(addMonthsToDateOnly("2026-12-09", 24)).toBe("2028-12-09");
    expect(addMonthsToDateOnly("2027-01-15", -2)).toBe("2026-11-15");
  });

  test("a day the target month lacks becomes its last day", () => {
    expect(addMonthsToDateOnly("2026-08-31", 6)).toBe("2027-02-28");
    expect(addMonthsToDateOnly("2027-08-31", 6)).toBe("2028-02-29");
    expect(addMonthsToDateOnly("2026-03-31", 1)).toBe("2026-04-30");
  });

  test("a value that is not a day gives an empty string", () => {
    expect(addMonthsToDateOnly("", 6)).toBe("");
    expect(addMonthsToDateOnly("2026-02-30", 6)).toBe("");
  });
});

describe("endOfLocalDayIso", () => {
  test("is the end of the day in a zone west of UTC, as a UTC instant", () => {
    expect(endOfDayIn("America/Los_Angeles", ["2027-03-15"])).toEqual(["2027-03-16T06:59:59.999Z"]);
  });

  test("is the end of the day in a zone east of UTC, as a UTC instant", () => {
    expect(endOfDayIn("Asia/Tokyo", ["2027-03-15"])).toEqual(["2027-03-15T14:59:59.999Z"]);
  });

  test("keeps the local end of the day on a daylight saving change", () => {
    expect(endOfDayIn("Europe/Amsterdam", ["2027-03-28", "2027-10-31"])).toEqual([
      "2027-03-28T21:59:59.999Z",
      "2027-10-31T22:59:59.999Z",
    ]);
  });

  test("reads back as the same day for the viewer", () => {
    const script = `
      import { endOfLocalDayIso, toDateOnly } from ${JSON.stringify(MODULE_URL)};
      console.log(toDateOnly(new Date(endOfLocalDayIso("2027-03-15"))));
    `;
    for (const zone of ["America/Los_Angeles", "Asia/Tokyo", "UTC"]) {
      const result = Bun.spawnSync([process.execPath, "-e", script], {
        env: { ...process.env, TZ: zone },
      });
      expect(result.stdout.toString().trim()).toBe("2027-03-15");
    }
  });

  test("a value that is not a day gives an empty string", () => {
    expect(endOfLocalDayIso("")).toBe("");
    expect(endOfLocalDayIso("2027-02-30")).toBe("");
  });
});

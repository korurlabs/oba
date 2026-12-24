import { describe, expect, test } from "bun:test";
import { DeviceStatus, type DeviceUpdate } from "../schemas";
import { isMacosVersionAtLeast, summarizeUpdate } from "./device-update";

const TODAY = "2027-01-07";
const ENROLLED = DeviceStatus.ENROLLED;

const enforced: DeviceUpdate = {
  installState: "none",
  pendingVersion: null,
  targetVersion: "26.2",
  deadlineDay: TODAY,
  collectedAt: "2026-12-24T09:01:05Z",
};

describe("isMacosVersionAtLeast", () => {
  test("compares part by part, a missing part counting as zero", () => {
    expect(isMacosVersionAtLeast("26.2", "26.2")).toBe(true);
    expect(isMacosVersionAtLeast("26.10", "26.2")).toBe(true);
    expect(isMacosVersionAtLeast("26.2.1", "26.2")).toBe(true);
    expect(isMacosVersionAtLeast("26", "26.0.1")).toBe(false);
    expect(isMacosVersionAtLeast("15.7", "26.2")).toBe(false);
  });

  test("cannot judge a version that is not a dotted number", () => {
    expect(isMacosVersionAtLeast("26.2 beta", "26.2")).toBeNull();
  });
});

describe("summarizeUpdate", () => {
  test("nothing reported and nothing enforced is unknown, never up to date", () => {
    expect(summarizeUpdate(null, "26.2", ENROLLED, TODAY)).toEqual({ kind: "unknown" });
    expect(
      summarizeUpdate(
        { ...enforced, installState: null, targetVersion: null, deadlineDay: null },
        "26.2",
        ENROLLED,
        TODAY
      )
    ).toEqual({ kind: "unknown" });
  });

  test("a Mac on the target is up to date", () => {
    expect(summarizeUpdate(enforced, "26.2", ENROLLED, TODAY)).toEqual({ kind: "upToDate" });
  });

  test("a Mac below the target is due through the deadline day and overdue after it", () => {
    expect(summarizeUpdate(enforced, "15.7", ENROLLED, TODAY)).toEqual({
      kind: "due",
      version: "26.2",
      deadlineDay: TODAY,
    });
    expect(summarizeUpdate(enforced, "15.7", ENROLLED, "2027-01-08").kind).toBe("overdue");
  });

  test("a Mac whose version is unknown is not counted as on the target", () => {
    expect(summarizeUpdate(enforced, null, ENROLLED, TODAY).kind).toBe("due");
  });

  test("a download, an install under way or a failure comes before the deadline", () => {
    expect(
      summarizeUpdate(
        { ...enforced, installState: "downloading", pendingVersion: "26.2.1" },
        "15.7",
        ENROLLED,
        "2027-02-01"
      )
    ).toEqual({ kind: "downloading", version: "26.2.1" });
    expect(
      summarizeUpdate(
        { ...enforced, installState: "installing", pendingVersion: "26.2.1" },
        "15.7",
        ENROLLED,
        "2027-02-01"
      )
    ).toEqual({ kind: "installing", version: "26.2.1" });
    expect(
      summarizeUpdate({ ...enforced, installState: "downloading" }, "15.7", ENROLLED, "2027-02-01")
    ).toEqual({ kind: "downloading", version: "26.2" });
    expect(
      summarizeUpdate({ ...enforced, installState: "failed" }, "15.7", ENROLLED, TODAY)
    ).toEqual({
      kind: "failed",
    });
  });

  test("a prepared update below the target is not yet installing, so the deadline applies", () => {
    const prepared = { ...enforced, installState: "prepared", pendingVersion: "26.2" };

    expect(summarizeUpdate(prepared, "15.7", ENROLLED, TODAY)).toEqual({
      kind: "due",
      version: "26.2",
      deadlineDay: TODAY,
    });
    expect(summarizeUpdate(prepared, "15.7", ENROLLED, "2027-01-08")).toEqual({
      kind: "overdue",
      version: "26.2",
      deadlineDay: TODAY,
    });
  });

  test("a prepared update without enforcement is available", () => {
    expect(
      summarizeUpdate(
        {
          ...enforced,
          installState: "prepared",
          pendingVersion: "26.3",
          targetVersion: null,
          deadlineDay: null,
        },
        "26.2",
        ENROLLED,
        TODAY
      )
    ).toEqual({ kind: "available", version: "26.3" });
  });

  test("without enforcement a pending version is available and an unknown state is passed on", () => {
    const free = { ...enforced, targetVersion: null, deadlineDay: null };

    expect(summarizeUpdate({ ...free, pendingVersion: "26.3" }, "26.2", ENROLLED, TODAY)).toEqual({
      kind: "available",
      version: "26.3",
    });
    expect(
      summarizeUpdate({ ...free, installState: "scheduled" }, "26.2", ENROLLED, TODAY)
    ).toEqual({
      kind: "reported",
      installState: "scheduled",
    });
    expect(summarizeUpdate(free, "26.2", ENROLLED, TODAY)).toEqual({ kind: "upToDate" });
  });

  test("a prepared update the Mac did not name is unknown, never up to date", () => {
    const prepared = { ...enforced, installState: "prepared" };

    expect(
      summarizeUpdate(
        { ...prepared, targetVersion: null, deadlineDay: null },
        "26.2",
        ENROLLED,
        TODAY
      )
    ).toEqual({ kind: "unknown" });
    expect(summarizeUpdate(prepared, "26.2", ENROLLED, TODAY)).toEqual({ kind: "unknown" });
  });

  test("a Mac whose management ended is not managed, whatever it last reported", () => {
    const status = DeviceStatus.UNENROLLED;
    const late = "2027-02-01";

    expect(summarizeUpdate(enforced, "15.7", status, late)).toEqual({ kind: "unenrolled" });
    expect(
      summarizeUpdate({ ...enforced, installState: "downloading" }, "15.7", status, late)
    ).toEqual({ kind: "unenrolled" });
    expect(
      summarizeUpdate({ ...enforced, installState: "installing" }, "15.7", status, late)
    ).toEqual({ kind: "unenrolled" });
    expect(summarizeUpdate(enforced, "26.2", status, TODAY)).toEqual({ kind: "unenrolled" });
    expect(summarizeUpdate(null, null, status, TODAY)).toEqual({ kind: "unenrolled" });
  });

  test("a Mac whose enrollment has not completed is not yet held to the deadline", () => {
    const status = DeviceStatus.PENDING;

    expect(summarizeUpdate(enforced, "15.7", status, "2027-02-01")).toEqual({
      kind: "enrollmentPending",
    });
    expect(summarizeUpdate(null, null, status, TODAY)).toEqual({ kind: "enrollmentPending" });
  });
});

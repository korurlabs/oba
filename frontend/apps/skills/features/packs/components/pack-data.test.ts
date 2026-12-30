import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import type { Owner, PackRepositoryResponse } from "@/features/scope/schemas";
import type { RepositoryResponse } from "@/features/sessions/schemas";
import type { VersionResponse } from "@/features/versions/schemas";
import { SkillsApiError } from "@/lib/api/errors";
import en from "@/locales/en.json";

import { attachableRepositories, renameFailure, shownPackId, versionRows } from "./pack-data";

function owner(id: string, name: string, parentPackId: string | null = null): Owner {
  return {
    id,
    name,
    parentPackId,
    currentVersionId: null,
    required: false,
    mountPaths: [],
    repositoryIds: [],
  };
}

function repository(id: string, name: string, status = "ACTIVE"): RepositoryResponse {
  return { id, name, remoteUrl: `git@x:${name}.git`, status };
}

function composing(id: string): PackRepositoryResponse {
  return { id, name: id, remoteUrl: "", status: "ACTIVE", rootPath: null, latestReleaseNumber: 1 };
}

function version(
  id: string,
  number: number,
  status: VersionResponse["status"],
  proposedBy: string
): VersionResponse {
  return {
    id,
    packId: "p-1",
    number,
    status,
    proposedBy,
    source: "MANUAL",
    executableChange: false,
    createdAt: `2026-10-2${number}T10:00:00Z`,
  };
}

describe("the pack the page shows", () => {
  test("the URL's pack wins, even an unknown one", () => {
    expect(shownPackId("p-x", [owner("p-a", "a")])).toBe("p-x");
  });

  test("without one, the first root pack by name", () => {
    expect(shownPackId(null, [owner("p-b", "beta"), owner("p-a", "alpha")])).toBe("p-a");
  });

  test("null when there is no pack", () => {
    expect(shownPackId(null, [])).toBeNull();
  });
});

describe("repositories offered to add the pack to", () => {
  test("leaves out archived ones and those composing the pack, by name", () => {
    const repositories = [
      repository("r-3", "zeta"),
      repository("r-1", "alpha"),
      repository("r-2", "beta", "ARCHIVED"),
      repository("r-4", "gamma"),
    ];
    expect(
      attachableRepositories(repositories, [composing("r-4")]).map((entry) => entry.id)
    ).toEqual(["r-1", "r-3"]);
  });
});

describe("version rows", () => {
  /** versionRows keeps the server order and carries each status with its colour and the proposer. */
  test("keep the server order, give the status and the proposer", () => {
    const rows = versionRows([
      version("v-3", 3, "DRAFT", "u-1"),
      version("v-2", 2, "APPROVED", "u-gone"),
    ]);
    expect(rows).toEqual([
      {
        id: "v-3",
        number: 3,
        status: "DRAFT",
        statusVariant: "muted",
        createdAt: "2026-10-23T10:00:00Z",
        proposedBy: "u-1",
        proposedByName: null,
        approvedBy: null,
        approvedByName: null,
      },
      {
        id: "v-2",
        number: 2,
        status: "APPROVED",
        statusVariant: "success",
        createdAt: "2026-10-22T10:00:00Z",
        proposedBy: "u-gone",
        proposedByName: null,
        approvedBy: null,
        approvedByName: null,
      },
    ]);
  });

  /** versionRows carries the names the API sent, so the table names agents and members alike. */
  test("carry the proposer's and the approver's names", () => {
    const [row] = versionRows([
      {
        ...version("v-4", 4, "APPROVED", "u-bot"),
        proposedByName: "build-agent",
        approvedBy: "u-bob",
        approvedByName: "Bob",
      },
    ]);
    expect(row?.proposedByName).toBe("build-agent");
    expect(row?.approvedBy).toBe("u-bob");
    expect(row?.approvedByName).toBe("Bob");
  });

  /** Every status a row carries has its words in the changes messages. */
  test("every status has a label", () => {
    const labels = versionRows([
      version("a", 1, "IN_REVIEW", "u"),
      version("b", 2, "SUPERSEDED", "u"),
      version("c", 3, "REJECTED", "u"),
    ]).map((row) => tChanges(`status.${row.status}`));
    expect(labels).toEqual(["In review", "Approved earlier", "Rejected"]);
  });
});

// The real English messages, typed as the app's provider types them, so each
// refusal is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "packs" });
const tChanges = createTranslator({ locale: "en", messages, namespace: "changes" });
const tApi = createTranslator({ locale: "en", messages, namespace: "apiErrors" });

describe("renameFailure", () => {
  /** A rename refused because the pack is in use says so in plain words and shows the tip. */
  test("a pack in use reads as plain words and carries the tip", () => {
    const error = new SkillsApiError("server text", 409, "SKL_CFG_035", {
      packId: "p1",
      condition: "COMPOSED",
    });
    expect(renameFailure(t, tApi, error)).toEqual({
      message: "This pack is already used, so its name can no longer change.",
      fixed: true,
    });
  });

  /** A rename refused for a taken name says so, without the in-use tip. */
  test("a taken name says so without the tip", () => {
    expect(renameFailure(t, tApi, new SkillsApiError("server text", 409, "SKL_CFG_008"))).toEqual({
      message: "That name is already taken.",
      fixed: false,
    });
  });

  /** Any other conflict on a rename shows the server's own text, without the tip. */
  test("another 409 keeps its own text and gets no tip", () => {
    expect(renameFailure(t, tApi, new SkillsApiError("Something else", 409, "SKL_CFG_999"))).toEqual({
      message: "Something else",
      fixed: false,
    });
  });

  /** Every other rename failure reads as describeError words it, without the tip. */
  test("other refusals go through describeError", () => {
    expect(renameFailure(t, tApi, new SkillsApiError("server text", 404, "SKL_NF_001"))).toEqual({
      message: "It no longer exists in this organization.",
      fixed: false,
    });
    expect(renameFailure(t, tApi, new Error("boom"))).toEqual({ message: "boom", fixed: false });
  });
});

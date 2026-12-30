import { describe, expect, test } from "bun:test";

import { API_ROUTES } from "./api-routes";

describe("versioned config routes", () => {
  /**
   * The pack, repository pack and release routes build their Skills paths from the ids.
   */
  test("packs, effective items, pack lists and releases", () => {
    expect(API_ROUTES.packs.list).toBe("/skills/packs");
    expect(API_ROUTES.packs.effective("p-1")).toBe("/skills/packs/p-1/effective");
    expect(API_ROUTES.repositoryPacks.list("r-1")).toBe("/skills/repositories/r-1/packs");
    expect(API_ROUTES.releases.list("r-1")).toBe("/skills/repositories/r-1/releases");
    expect(API_ROUTES.releases.detail("r-1", 12)).toBe("/skills/repositories/r-1/releases/12");
  });

  /**
   * The version, draft and change routes build their Skills paths from the ids.
   */
  test("versions, drafts and changes", () => {
    expect(API_ROUTES.versions.detail("v-1")).toBe("/skills/versions/v-1");
    expect(API_ROUTES.versions.file("v-1")).toBe("/skills/versions/v-1/file");
    expect(API_ROUTES.versions.diff("v-1")).toBe("/skills/versions/v-1/diff");
    expect(API_ROUTES.versions.restore("v-1")).toBe("/skills/versions/v-1/restore");
    expect(API_ROUTES.drafts.create).toBe("/skills/drafts");
    expect(API_ROUTES.drafts.detail("d-1")).toBe("/skills/drafts/d-1");
    expect(API_ROUTES.drafts.files("d-1")).toBe("/skills/drafts/d-1/files");
    expect(API_ROUTES.drafts.rebase("d-1")).toBe("/skills/drafts/d-1/rebase");
    expect(API_ROUTES.drafts.overrides("d-1")).toBe("/skills/drafts/d-1/overrides");
    expect(API_ROUTES.changes.list).toBe("/skills/changes");
    expect(API_ROUTES.changes.detail("v-1")).toBe("/skills/changes/v-1");
    expect(API_ROUTES.changes.submit("v-1")).toBe("/skills/changes/v-1/submit");
    expect(API_ROUTES.changes.reviews("v-1")).toBe("/skills/changes/v-1/reviews");
    expect(API_ROUTES.changes.history).toBe("/skills/changes/history");
  });

  /**
   * Each config kind list, the path mappings and the links have their fixed Skills path.
   */
  test("kind lists and links", () => {
    expect(API_ROUTES.rules.list).toBe("/skills/rules");
    expect(API_ROUTES.agentsFiles.list).toBe("/skills/agents-files");
    expect(API_ROUTES.roles.list).toBe("/skills/roles");
    expect(API_ROUTES.subagents.list).toBe("/skills/subagents");
    expect(API_ROUTES.workflows.list).toBe("/skills/workflows");
    expect(API_ROUTES.templates.list).toBe("/skills/templates");
    expect(API_ROUTES.hooks.list).toBe("/skills/hooks");
    expect(API_ROUTES.guardrails.list).toBe("/skills/guardrails");
    expect(API_ROUTES.conventions.list).toBe("/skills/conventions");
    expect(API_ROUTES.skills.list).toBe("/skills/skills");
    expect(API_ROUTES.pathMappings.comparison).toBe("/skills/path-mappings/comparison");
    expect(API_ROUTES.links.list).toBe("/skills/links");
    expect(API_ROUTES.links.dependencies).toBe("/skills/links/dependencies");
  });

  /**
   * The workflow detail route puts the workflow id under /skills/workflows.
   */
  test("workflow detail", () => {
    expect(API_ROUTES.workflows.detail("w-1")).toBe("/skills/workflows/w-1");
  });

  /**
   * The guardrail detail route puts the guardrail id under /skills/guardrails, encoded as one
   * segment.
   */
  test("guardrail detail", () => {
    expect(API_ROUTES.guardrails.detail("g-1")).toBe("/skills/guardrails/g-1");
    expect(API_ROUTES.guardrails.detail("a/b")).toBe("/skills/guardrails/a%2Fb");
  });

  /**
   * A slash or question mark in a version, release or draft id is encoded, so the id stays one path
   * segment.
   */
  test("an id is encoded so it cannot add a path segment", () => {
    expect(API_ROUTES.versions.detail("../x")).toBe("/skills/versions/..%2Fx");
    expect(API_ROUTES.releases.list("a/b")).toBe("/skills/repositories/a%2Fb/releases");
    expect(API_ROUTES.drafts.detail("a?b")).toBe("/skills/drafts/a%3Fb");
  });
});

describe("plan routes", () => {
  /**
   * The plan routes build their Skills paths from the plan id, the version number and the feedback
   * id.
   */
  test("list, filters, detail, versions, diff and feedback", () => {
    expect(API_ROUTES.plans.list).toBe("/skills/plans");
    expect(API_ROUTES.plans.filters).toBe("/skills/plans/filters");
    expect(API_ROUTES.plans.detail("p-1")).toBe("/skills/plans/p-1");
    expect(API_ROUTES.plans.version("p-1", 2)).toBe("/skills/plans/p-1/versions/2");
    expect(API_ROUTES.plans.diff("p-1", 2)).toBe("/skills/plans/p-1/versions/2/diff");
    expect(API_ROUTES.plans.feedback("p-1")).toBe("/skills/plans/p-1/feedback");
    expect(API_ROUTES.plans.feedbackItem("p-1", "f-1")).toBe("/skills/plans/p-1/feedback/f-1");
  });

  /**
   * A slash or question mark in a plan or feedback id is encoded, so the id stays one path segment.
   */
  test("an id is encoded so it cannot add a path segment", () => {
    expect(API_ROUTES.plans.detail("../x")).toBe("/skills/plans/..%2Fx");
    expect(API_ROUTES.plans.feedbackItem("a/b", "c?d")).toBe("/skills/plans/a%2Fb/feedback/c%3Fd");
  });
});

describe("agent run routes", () => {
  /**
   * The run list has its own path, and the ticket's work, start, retry and cancel routes sit under
   * the ticket's board and ticket path.
   */
  test("the runs of a ticket sit under its board and ticket", () => {
    expect(API_ROUTES.agentRuns.list).toBe("/skills/runs");
    expect(API_ROUTES.agentRuns.ticket("b-1", "t-1")).toBe("/skills/runs/boards/b-1/tickets/t-1");
    expect(API_ROUTES.agentRuns.start("b-1", "t-1")).toBe(
      "/skills/runs/boards/b-1/tickets/t-1/start"
    );
    expect(API_ROUTES.agentRuns.retry("b-1", "t-1")).toBe(
      "/skills/runs/boards/b-1/tickets/t-1/retry"
    );
    expect(API_ROUTES.agentRuns.cancel("b-1", "t-1", "r-1")).toBe(
      "/skills/runs/boards/b-1/tickets/t-1/r-1/cancel"
    );
  });

  /**
   * A slash or question mark in a board, ticket or run id is encoded, so each id stays one path
   * segment.
   */
  test("an id is encoded so it cannot add a path segment", () => {
    expect(API_ROUTES.agentRuns.cancel("a/b", "../t", "r?x")).toBe(
      "/skills/runs/boards/a%2Fb/tickets/..%2Ft/r%3Fx/cancel"
    );
  });
});

describe("duty routes", () => {
  /** An id with a slash or question mark is encoded, so it stays one path segment. */
  test("list, detail, start and stop, with the id encoded", () => {
    expect(API_ROUTES.duties.list).toBe("/skills/duties");
    expect(API_ROUTES.duties.detail("d-1")).toBe("/skills/duties/d-1");
    expect(API_ROUTES.duties.detail("../x")).toBe("/skills/duties/..%2Fx");
    expect(API_ROUTES.duties.start("a/b")).toBe("/skills/duties/a%2Fb/start");
    expect(API_ROUTES.duties.stop("a?b")).toBe("/skills/duties/a%3Fb/stop");
  });

  test("the journal of a duty, with the id encoded", () => {
    expect(API_ROUTES.duties.journal("d-1")).toBe("/skills/duties/d-1/journal");
    expect(API_ROUTES.duties.journal("a/b")).toBe("/skills/duties/a%2Fb/journal");
  });
});

describe("platform routes", () => {
  /**
   * The user and members routes keep the platform paths outside /skills, with the organization id
   * encoded.
   */
  test("the user and the organization's members keep the platform paths", () => {
    expect(API_ROUTES.users.me).toBe("/users/me");
    expect(API_ROUTES.organizations.members("o-1")).toBe("/organizations/o-1/members");
    expect(API_ROUTES.organizations.members("a/b")).toBe("/organizations/a%2Fb/members");
  });

  /**
   * The organization's agents route keeps the platform path outside /skills, with the organization id
   * encoded.
   */
  test("the organization's agents keep the platform path", () => {
    expect(API_ROUTES.organizations.agents("o-1")).toBe("/organizations/o-1/agents");
    expect(API_ROUTES.organizations.agents("a/b")).toBe("/organizations/a%2Fb/agents");
  });

  /**
   * The route of the members' app access keeps the platform path outside /skills, with the
   * organization id encoded.
   */
  test("the app access of the organization's members keeps the platform path", () => {
    expect(API_ROUTES.organizations.appAccess("o-1")).toBe(
      "/organizations/o-1/app-grants/app-access"
    );
    expect(API_ROUTES.organizations.appAccess("a/b")).toBe(
      "/organizations/a%2Fb/app-grants/app-access"
    );
  });
});

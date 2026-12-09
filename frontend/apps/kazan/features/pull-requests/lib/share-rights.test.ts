import { describe, expect, test } from "bun:test";

import { canManageShare } from "./share-rights";

const personShare = { authorId: "u-author", authorKind: "HUMAN" as const };
const agentShare = { authorId: "u-agent", authorKind: "AGENT" as const };

describe("canManageShare", () => {
  /**
   * The author edits and deletes their own share, whatever their role.
   */
  test("lets the author manage their share", () => {
    expect(canManageShare(personShare, "u-author", false)).toBe(true);
  });

  /**
   * An OWNER or ADMIN manages a share an agent posted.
   */
  test("lets an organization admin manage an agent's share", () => {
    expect(canManageShare(agentShare, "u-admin", true)).toBe(true);
  });

  /**
   * An OWNER or ADMIN does not manage a share another person posted.
   */
  test("refuses an organization admin on a person's share", () => {
    expect(canManageShare(personShare, "u-admin", true)).toBe(false);
  });

  /**
   * A member who is not the author does not manage an agent's share.
   */
  test("refuses a member on an agent's share", () => {
    expect(canManageShare(agentShare, "u-member", false)).toBe(false);
  });
});

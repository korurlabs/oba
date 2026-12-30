import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import { describeError } from "./error-text";
import { SkillsApiError } from "./errors";
import en from "@/locales/en.json";

// The real English messages, as the app's provider gives them to the helpers.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "apiErrors" });

describe("describeError", () => {
  /** A refusal code that is no longer used shows the server's own message. */
  test("the retired git email refusal falls back to the server's message", () => {
    const error = new SkillsApiError("Server words", 403, "SKL_SEC_007", {
      gitAuthorEmail: "ada@example.com",
    });
    expect(describeError(t, error)).toBe("Server words");
  });

  /** A validation refusal reads as the general sentence followed by each field message. */
  test("adds the field messages of a validation refusal", () => {
    const error = new SkillsApiError("x", 422, "GEN_VAL_001", { reason: "must be 10 to 1000" });
    expect(describeError(t, error)).toBe(
      "The Skills app refused the values entered. must be 10 to 1000"
    );
  });

  /** An unknown code shows the server's message, and a plain error shows its own message. */
  test("falls back to the server's message for an unknown code", () => {
    expect(describeError(t, new SkillsApiError("Skills answered 500", 500, null))).toBe(
      "Skills answered 500"
    );
    expect(describeError(t, new Error("boom"))).toBe("boom");
  });
});

describe("describeError, every refusal a person can cause", () => {
  const cases: ReadonlyArray<readonly [string, number, string]> = [
    ["GEN_SEC_003", 403, "Your role does not allow this."],
    ["GEN_SEC_002", 403, "You no longer have access to this organization."],
    ["ORG_SEC_002", 403, "You no longer have access to this organization."],
    ["ORG_SEC_003", 403, "Your role does not allow this."],
    ["ORG_SEC_005", 403, "This organization is disabled."],
    ["SKL_CFG_008", 409, "A pack with this name already exists in the organization."],
    ["SKL_CFG_010", 409, "A pack with this name already exists in the organization."],
    ["SKL_CFG_032", 409, "The parent changed again. Review its current version first."],
    ["SKL_CFG_033", 409, "The pack already exists with another parent."],
    ["SKL_CFG_035", 409, "This pack is already used, so its name can no longer change."],
    ["SKL_NF_001", 404, "It no longer exists in this organization."],
    ["SKL_VAL_006", 409, "This user already has an active machine with that name."],
    ["SKL_VAL_011", 409, "The machine is retired. Register it again to get a new token."],
    [
      "SKL_LSN_001",
      409,
      "The lesson's status changed in the meantime, so this decision no longer applies. Reload the page.",
    ],
    [
      "SKL_LSN_002",
      403,
      "You wrote this lesson, or own the agent that did, so another admin or owner must decide on it.",
    ],
  ];

  for (const [code, status, text] of cases) {
    /** Each refusal a person can cause reads as its plain-words sentence. */
    test(`${code} reads as plain words`, () => {
      expect(describeError(t, new SkillsApiError("server text", status, code))).toBe(text);
    });
  }

  /** The merge refusal codes that are no longer used show the server's own message. */
  test("the retired merge codes fall back to the server's message", () => {
    expect(describeError(t, new SkillsApiError("Server words", 409, "SKL_VAL_007"))).toBe(
      "Server words"
    );
    expect(describeError(t, new SkillsApiError("Server words", 409, "SKL_VAL_010"))).toBe(
      "Server words"
    );
  });

  /** A validation refusal without field messages reads as the general sentence alone. */
  test("a validation refusal without field messages gives the general sentence alone", () => {
    expect(describeError(t, new SkillsApiError("x", 422, "GEN_VAL_001", { max: 5 }))).toBe(
      "The Skills app refused the values entered."
    );
  });

  /** A role refusal that names a required role reads as a role refusal, one naming only the user as self-only. */
  test("a GEN_SEC_003 naming a required role is a role refusal, one naming only the user is self-only", () => {
    expect(
      describeError(
        t,
        new SkillsApiError("x", 403, "GEN_SEC_003", { requiredRole: "ADMIN", userId: "u" })
      )
    ).toBe("Your role does not allow this.");
    expect(
      describeError(t, new SkillsApiError("x", 403, "GEN_SEC_003", { machineId: "g", userId: "u" }))
    ).toBe("Only the user themselves can do this.");
  });

  /** A refused configuration lists each violation, with its own text for the symlink and case rules. */
  test("a refused configuration lists each violation, with a text for the symlink and case rules", () => {
    const error = new SkillsApiError("x", 422, "SKL_CFG_001", {
      violations: [
        { path: ".agents/hooks/pre-bash.sh", rule: "HOOK_SYMLINK", message: "server words" },
        {
          path: "CLAUDE.md",
          rule: "FILE_TOO_LARGE",
          message: "The file has 9 bytes; the limit is 8",
        },
        { path: null, rule: "PACK_DUPLICATE", message: "" },
      ],
    });
    expect(describeError(t, error)).toBe(
      "The Skills app refused the configuration. .agents/hooks/pre-bash.sh: A hook must be a regular file, so that every change to the code it runs needs an owner's approval. CLAUDE.md: The file has 9 bytes; the limit is 8. PACK_DUPLICATE."
    );
    for (const rule of [
      "SYMLINK_CONTENT_REQUIRED",
      "SYMLINK_TARGET_NOT_ALLOWED",
      "PATH_THROUGH_SYMLINK",
      "PATH_CASE_CONFLICT",
    ]) {
      const text = describeError(
        t,
        new SkillsApiError("x", 409, "SKL_CFG_003", {
          violations: [{ path: "p", rule, message: "m" }],
        })
      );
      expect(text.startsWith("Two packs give the same path. p: ")).toBe(true);
      expect(text.endsWith(": m.")).toBe(false);
    }
  });

  /** A refused mount folder reads with the reason the server gives for it. */
  test("SKL_CFG_026 appends the reason the server gives for the mount folder", () => {
    const general =
      "The mount folder is not a valid repository folder, or it lies inside or around another mount's folder.";
    expect(describeError(t, new SkillsApiError("x", 422, "SKL_CFG_026"))).toBe(general);
    expect(describeError(t, new SkillsApiError("x", 422, "SKL_CFG_026", { rootPath: "" }))).toBe(
      general
    );
    expect(describeError(t, new SkillsApiError("x", 422, "SKL_CFG_026", { rootPath: 7 }))).toBe(
      general
    );
    expect(
      describeError(
        t,
        new SkillsApiError("x", 422, "SKL_CFG_026", { rootPath: "apps/web is inside apps" })
      )
    ).toBe(`${general} apps/web is inside apps.`);
    expect(
      describeError(
        t,
        new SkillsApiError("x", 422, "SKL_CFG_026", { rootPath: "Use a shorter folder." })
      )
    ).toBe(`${general} Use a shorter folder.`);
  });

  /** A refusal of rules outside the mount folder lists each such rule, as a refused configuration does. */
  test("SKL_CFG_034 lists each rule that does not stay under the mount folder, like SKL_CFG_001", () => {
    const general =
      "A rule of a pack mounted in a folder needs paths frontmatter whose every pattern lies under that folder.";
    expect(describeError(t, new SkillsApiError("x", 422, "SKL_CFG_034"))).toBe(general);
    expect(
      describeError(
        t,
        new SkillsApiError("x", 422, "SKL_CFG_034", {
          violations: [
            {
              path: ".agents/rules/kagi/api.md",
              rule: "MOUNT_RULE_PATHS_OUTSIDE",
              message: "pattern **/*.java spans folders",
            },
            "not a violation",
            { path: null, rule: "MOUNT_RULE_NO_PATHS", message: "" },
          ],
        })
      )
    ).toBe(
      `${general} .agents/rules/kagi/api.md: pattern **/*.java spans folders. MOUNT_RULE_NO_PATHS.`
    );
  });

  /** A refused override lists each locked item the child pack tried to change. */
  test("SKL_CFG_031 lists the locked items a child pack tried to override", () => {
    const text = describeError(
      t,
      new SkillsApiError("x", 409, "SKL_CFG_031", {
        violations: [{ path: ".agents/rules/core.md", rule: "ITEM_LOCKED", message: "locked" }],
      })
    );
    expect(text).toBe(
      "The item is locked by a required pack or is a guardrail, so a child pack cannot override it. .agents/rules/core.md: locked."
    );
  });

  /** Each seed refusal says what is missing or too large. */
  test("the seed refusals say what is missing or too large", () => {
    expect(
      describeError(t, new SkillsApiError("x", 422, "SKL_CFG_009", { missing: ["a".repeat(64)] }))
    ).toBe("Some content the seed names was not uploaded. Run the seed again. 1 file is missing.");
    expect(describeError(t, new SkillsApiError("x", 422, "SKL_CFG_009"))).toBe(
      "Some content the seed names was not uploaded. Run the seed again."
    );
    expect(
      describeError(
        t,
        new SkillsApiError("x", 413, "SKL_CFG_011", { limitFiles: 20000, fileCount: 20001 })
      )
    ).toBe(
      "The seed names more files or more content than one run takes. It names 20001 files; the limit is 20000."
    );
    expect(
      describeError(
        t,
        new SkillsApiError("x", 413, "SKL_CFG_011", { limitBytes: 67108864, contentBytes: 67108865 })
      )
    ).toBe(
      "The seed names more files or more content than one run takes. It holds 67108865 bytes of content; the limit is 67108864."
    );
  });

  /** A thrown value that is not an Error is shown as its text. */
  test("a non-Error value is shown as text", () => {
    expect(describeError(t, "plain")).toBe("plain");
  });
});

describe("describeError, config changes and reviews", () => {
  const cases: ReadonlyArray<readonly [string, number, string]> = [
    ["SKL_CFG_014", 409, "This change is no longer open"],
    ["SKL_CFG_015", 409, "Another change of this pack is already in review"],
    ["SKL_CFG_016", 409, "Nothing would change"],
    ["SKL_CFG_017", 409, "This change is no longer in review"],
    ["SKL_CFG_018", 409, "Only an approved version, current or earlier, can be restored."],
    ["SKL_CFG_019", 422, "A proposal changes the files of one pack only"],
    ["SKL_CFG_020", 409, "This change was reviewed, so it is kept with its reviews"],
    ["SKL_CFG_004", 403, "You may not review this change."],
  ];

  /** Each config change and review refusal starts with its plain-words sentence. */
  test.each(cases)("%s", (code, status, text) => {
    expect(describeError(t, new SkillsApiError("server text", status, code))).toStartWith(text);
  });

  /** A rebase refusal without conflicts asks the person to rebase. */
  test("a rebase refusal without conflicts asks for a rebase", () => {
    const error = new SkillsApiError("x", 409, "SKL_CFG_002", {
      currentVersionId: "v-9",
      conflicts: [],
    });
    expect(describeError(t, error)).toBe(
      "The pack has a newer version than this change is based on, so the change must be rebased first."
    );
  });

  /** A rebase conflict report names each path and what each side did to it. */
  test("the rebase conflict report names each path and both sides", () => {
    const error = new SkillsApiError("x", 409, "SKL_CFG_002", {
      currentVersionId: "v-9",
      conflicts: [
        { path: ".agents/rules/core.md", draftChange: "MODIFIED", currentChange: "DELETED" },
        { path: ".claude/settings.json", draftChange: "ADDED", currentChange: "ADDED" },
        { path: "AGENTS.md", draftChange: null, currentChange: "MODIFIED" },
        { draftChange: "MODIFIED" },
      ],
    });
    const text = describeError(t, error);
    expect(text).toContain("These paths changed on both sides;");
    expect(text).toContain(
      ".agents/rules/core.md: your edits changed it, the current version deleted it."
    );
    expect(text).toContain(
      ".claude/settings.json: your edits added it, the current version added it."
    );
    expect(text).toContain(
      "AGENTS.md: your edits leave it as delivered, the current version changed it."
    );
  });

  /** A review refusal says whether the proposer rule or the role stopped it. */
  test("a review refusal says whether the proposer or the role stopped it", () => {
    const refusal = (values: Record<string, unknown>) =>
      describeError(t, new SkillsApiError("x", 403, "SKL_CFG_004", { versionId: "v-1", ...values }));
    expect(refusal({ reason: "PROPOSER", requiredRole: "ADMIN" })).toBe(
      "You proposed this change, so another admin or owner must review it."
    );
    expect(refusal({ reason: "ROLE", requiredRole: "OWNER" })).toContain(
      "only an owner approves it"
    );
    expect(refusal({ reason: "ROLE", requiredRole: "ADMIN" })).toBe(
      "Only an admin or owner reviews changes."
    );
  });

  /** A proposal over several packs lists the paths of each pack. */
  test("a proposal over several packs lists the paths of each", () => {
    const error = new SkillsApiError("x", 422, "SKL_CFG_019", {
      owners: { "k-1": [".agents/rules/a.md", ".agents/rules/b.md"], "p-1": ["AGENTS.md"] },
    });
    expect(describeError(t, error)).toEndWith(
      "Propose each group on its own: .agents/rules/a.md, .agents/rules/b.md; AGENTS.md."
    );
  });

  /** A write to another member's draft names the rule that only its proposer may change it. */
  test("a write to another member's draft names the proposer rule", () => {
    const error = new SkillsApiError("x", 403, "GEN_SEC_002", {
      versionId: "d-1",
      proposedBy: "user-ada",
    });
    expect(describeError(t, error)).toBe("Only the member who started this change can edit it.");
  });
});

import { describe, expect, test } from "bun:test";
import { githubPullRequestUrl, joinSourceParts, pullRequestLabel } from "./evidence-source";

describe("githubPullRequestUrl", () => {
  test("builds the GitHub link from owner/name and the number", () => {
    expect(githubPullRequestUrl("korurlabs/oba", 176)).toBe(
      "https://github.com/korurlabs/oba/pull/176"
    );
  });

  test("gives null when a part is missing or not well formed", () => {
    expect(githubPullRequestUrl(null, 176)).toBeNull();
    expect(githubPullRequestUrl("korurlabs/oba", null)).toBeNull();
    expect(githubPullRequestUrl("oba", 176)).toBeNull();
    expect(githubPullRequestUrl("a/b/c", 176)).toBeNull();
    expect(githubPullRequestUrl("evil.example/x?y", 176)).toBeNull();
    expect(githubPullRequestUrl("korurlabs/oba", 0)).toBeNull();
    expect(githubPullRequestUrl("korurlabs/oba", 1.5)).toBeNull();
  });
});

describe("source labels", () => {
  test("a pull request reads owner/name #number title, skipping the missing parts", () => {
    expect(pullRequestLabel("korurlabs/oba", 176, "Registers")).toBe(
      "korurlabs/oba #176 Registers"
    );
    expect(pullRequestLabel(null, 176, "Registers")).toBe("#176 Registers");
    expect(pullRequestLabel(null, null, null)).toBe("");
  });

  test("joins only the parts that are set", () => {
    expect(joinSourceParts(["OPS-42", null, "Rotate keys"])).toBe("OPS-42 Rotate keys");
    expect(joinSourceParts([null, ""])).toBe("");
  });
});

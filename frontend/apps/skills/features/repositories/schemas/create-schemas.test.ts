import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { createRepositoryCreateRequestSchema, repositoryCreateResponseSchema } from ".";

// The real English messages, typed as the app's provider types them, so each
// message is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "repositories" });
const tScope = createTranslator({ locale: "en", messages, namespace: "scope" });
const repositoryCreateRequestSchema = createRepositoryCreateRequestSchema(t, tScope);

describe("repositoryCreateRequestSchema", () => {
  test("trims the remote and keeps a name", () => {
    const parsed = repositoryCreateRequestSchema.parse({
      remoteUrl: "  git@github.com:acme/app.git  ",
      name: " app ",
    });
    expect(parsed).toEqual({ remoteUrl: "git@github.com:acme/app.git", name: "app" });
  });

  test("refuses a blank remote with the form text", () => {
    const result = repositoryCreateRequestSchema.safeParse({ remoteUrl: "   " });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toBe("Enter the git remote.");
  });

  test("limits the remote to 500 characters", () => {
    expect(repositoryCreateRequestSchema.safeParse({ remoteUrl: "a".repeat(500) }).success).toBe(
      true
    );
    expect(repositoryCreateRequestSchema.safeParse({ remoteUrl: "a".repeat(501) }).success).toBe(
      false
    );
  });

  test("an empty or blank name becomes no name", () => {
    expect(
      repositoryCreateRequestSchema.parse({ remoteUrl: "https://h/o/n", name: "" }).name
    ).toBeUndefined();
    expect(
      repositoryCreateRequestSchema.parse({ remoteUrl: "https://h/o/n", name: "   " }).name
    ).toBeUndefined();
    expect(
      repositoryCreateRequestSchema.parse({ remoteUrl: "https://h/o/n" }).name
    ).toBeUndefined();
  });

  test("limits the name to 100 characters", () => {
    expect(
      repositoryCreateRequestSchema.safeParse({ remoteUrl: "https://h/o/n", name: "n".repeat(100) })
        .success
    ).toBe(true);
    const result = repositoryCreateRequestSchema.safeParse({
      remoteUrl: "https://h/o/n",
      name: "n".repeat(101),
    });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toBe("A name has at most 100 characters.");
  });

  test("packs are optional and keep the order and folders given", () => {
    expect(
      repositoryCreateRequestSchema.parse({ remoteUrl: "https://h/o/n" }).packs
    ).toBeUndefined();
    const parsed = repositoryCreateRequestSchema.parse({
      remoteUrl: "https://h/o/n",
      packs: [{ packId: "p-2", rootPath: "projects/kagi" }, { packId: "p-1" }],
    });
    expect(parsed.packs).toEqual([{ packId: "p-2", rootPath: "projects/kagi" }, { packId: "p-1" }]);
  });

  test("accepts 50 packs and refuses 51 with the form text", () => {
    const many = (count: number) =>
      Array.from({ length: count }, (_unused: unknown, index: number) => ({
        packId: `p-${index}`,
      }));
    expect(
      repositoryCreateRequestSchema.safeParse({ remoteUrl: "https://h/o/n", packs: many(50) })
        .success
    ).toBe(true);
    const result = repositoryCreateRequestSchema.safeParse({
      remoteUrl: "https://h/o/n",
      packs: many(51),
    });
    expect(result.success).toBe(false);
    expect(result.error?.issues[0]?.message).toBe("A repository uses at most 50 packs.");
  });

  test("refuses a pack without an id", () => {
    expect(
      repositoryCreateRequestSchema.safeParse({
        remoteUrl: "https://h/o/n",
        packs: [{ packId: "" }],
      }).success
    ).toBe(false);
  });
});

describe("repositoryCreateResponseSchema", () => {
  const response = {
    repository: {
      id: "r-1",
      name: "app",
      remoteUrl: "git@github.com:acme/app.git",
      status: "ACTIVE",
      createdAt: "2026-12-07T10:00:00Z",
    },
    release: {
      id: "rel-1",
      repositoryId: "r-1",
      number: 1,
      causeVersionId: "v-1",
      manifestSha256: "abc",
      keyId: "key-1",
      fileCount: 12,
      createdAt: "2026-12-07T10:00:00Z",
    },
  };

  test("accepts a repository with its first release", () => {
    expect(repositoryCreateResponseSchema.parse(response).release.fileCount).toBe(12);
  });

  test("never without a release", () => {
    expect(
      repositoryCreateResponseSchema.safeParse({ repository: response.repository }).success
    ).toBe(false);
  });
});

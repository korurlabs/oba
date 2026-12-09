import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { repositoryListResponseSchema, createRepositoryUpdateRequestSchema } from ".";

// The real English messages, typed as the app's provider types them, so each
// message is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "repositories" });
const repositoryUpdateRequestSchema = createRepositoryUpdateRequestSchema(t);

describe("repository responses", () => {
  test("reads a repository", () => {
    const repository = {
      id: "r",
      name: "app",
      remoteUrl: "git@github.com:acme/app.git",
      status: "ARCHIVED",
      createdAt: "t",
    };
    expect(repositoryListResponseSchema.safeParse(repository).success).toBe(true);
    expect(
      repositoryListResponseSchema.safeParse({ ...repository, status: "DELETED" }).success
    ).toBe(false);
  });
});

describe("repository requests", () => {
  test("a repository name has 1 to 100 characters after trimming", () => {
    expect(repositoryUpdateRequestSchema.safeParse({ name: "  " }).success).toBe(false);
    expect(repositoryUpdateRequestSchema.safeParse({ name: "a".repeat(100) }).success).toBe(true);
    expect(repositoryUpdateRequestSchema.safeParse({ name: "a".repeat(101) }).success).toBe(false);
  });

  test("a template has at most 500 characters", () => {
    const template = `https://k/{key}${"a".repeat(486)}`;
    expect(template).toHaveLength(501);
    expect(repositoryUpdateRequestSchema.safeParse({ ticketUrlTemplate: template }).success).toBe(
      false
    );
  });
});

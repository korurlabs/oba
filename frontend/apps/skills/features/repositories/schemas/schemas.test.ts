import { describe, expect, test } from "bun:test";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { createRepositoryUpdateRequestSchema } from ".";

// The real English messages, typed as the app's provider types them, so each
// message is checked as a reader sees it.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "repositories" });
const repositoryUpdateRequestSchema = createRepositoryUpdateRequestSchema(t);

describe("repositoryUpdateRequestSchema", () => {
  test("accepts an empty template, which removes it", () => {
    expect(repositoryUpdateRequestSchema.safeParse({ ticketUrlTemplate: "" }).success).toBe(true);
  });

  test("needs https and {key} in a template", () => {
    expect(
      repositoryUpdateRequestSchema.safeParse({ ticketUrlTemplate: "https://k/{key}" }).success
    ).toBe(true);
    expect(
      repositoryUpdateRequestSchema.safeParse({ ticketUrlTemplate: "http://k/{key}" }).success
    ).toBe(false);
    expect(
      repositoryUpdateRequestSchema.safeParse({ ticketUrlTemplate: "https://k/" }).success
    ).toBe(false);
  });
});

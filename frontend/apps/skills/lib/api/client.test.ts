import { afterEach, describe, expect, test } from "bun:test";
import type { AxiosAdapter, InternalAxiosRequestConfig } from "axios";
import { createTranslator, type Messages } from "next-intl";

import en from "@/locales/en.json";

import { api } from "./client";
import { errorMessage } from "./error-text";
import { SkillsApiError } from "./errors";

// The real English messages, so the refusal is checked in the words a person reads.
const messages: Messages = en;
const t = createTranslator({ locale: "en", messages, namespace: "apiErrors" });

const realFetch = globalThis.fetch;
const realApiBaseUrl = process.env.API_BASE_URL;

/** Answers the Auth.js session read with `session`, or fails it like a cut-off request. */
function sessionAnswers(session: unknown): void {
  globalThis.fetch = (async (input: RequestInfo | URL) => {
    expect(String(input)).toBe("/api/auth/session");
    if (session instanceof Error) {
      throw session;
    }
    return new Response(JSON.stringify(session), { status: 200 });
  }) as typeof fetch;
}

/** An adapter that records the request instead of sending it. */
function recording(sent: InternalAxiosRequestConfig[]): AxiosAdapter {
  return async (config: InternalAxiosRequestConfig) => {
    sent.push(config);
    return {
      data: { success: true, data: null },
      status: 200,
      statusText: "OK",
      headers: {},
      config,
    };
  };
}

afterEach(() => {
  globalThis.fetch = realFetch;
  if (realApiBaseUrl === undefined) delete process.env.API_BASE_URL;
  else process.env.API_BASE_URL = realApiBaseUrl;
});

describe("api client", () => {
  test("sends the session's access token", async () => {
    sessionAnswers({ accessToken: "at-1" });
    const sent: InternalAxiosRequestConfig[] = [];
    await api.get("/sessions", { adapter: recording(sent) });
    expect(sent).toHaveLength(1);
    expect(sent[0]?.headers.get("Authorization")).toBe("Bearer at-1");
  });

  test("sends no token for a signed-out user", async () => {
    sessionAnswers(null);
    const sent: InternalAxiosRequestConfig[] = [];
    await api.get("/sessions", { adapter: recording(sent) });
    expect(sent).toHaveLength(1);
    expect(sent[0]?.headers.has("Authorization")).toBe(false);
  });

  /** A session that cannot be read stops the call, and the refusal says so in plain words. */
  test("a failed session read fails the call instead of sending it without a token", async () => {
    sessionAnswers(new TypeError("Failed to fetch"));
    const sent: InternalAxiosRequestConfig[] = [];
    const call = api.post("/users/me", undefined, {
      adapter: recording(sent),
      withoutOrganization: true,
    });
    await expect(call).rejects.toBeInstanceOf(SkillsApiError);
    await expect(call).rejects.toMatchObject({ status: null, failure: "session" });
    const failure: unknown = await call.catch((error: unknown) => error);
    expect(errorMessage(t, failure)).toBe(
      "The Skills app could not read your session. Check your connection and try again."
    );
    expect(sent).toHaveLength(0);
  });

  test("takes the API origin from the run-time config on every request", async () => {
    sessionAnswers(null);
    const sent: InternalAxiosRequestConfig[] = [];
    process.env.API_BASE_URL = "https://api.one.test";
    await api.get("/sessions", { adapter: recording(sent) });
    process.env.API_BASE_URL = "https://api.two.test";
    await api.get("/sessions", { adapter: recording(sent) });
    expect(sent.map((config: InternalAxiosRequestConfig) => config.baseURL)).toEqual([
      "https://api.one.test",
      "https://api.two.test",
    ]);
  });
});

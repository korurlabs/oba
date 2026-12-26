import { afterEach, expect, mock, test } from "bun:test";
import { connectFakeApi, requests, resetFakeApi } from "@/features/mail/__tests__/fake-api";
import type { AxiosAdapter } from "axios";
import { api as sharedApi } from "@oba/shared/api/client";
import { markAllInboxRead, markInboxRead } from "@oba/shared/features/inbox/api";
import { api } from "./client";
import { PAGE_USER_HEADER, setPageUser } from "./page-user";

const actualAuth = { ...(await import("@oba/shared/libs/auth")) };
mock.module("@oba/shared/libs/auth", () => ({ ...actualAuth, auth: async () => null }));
connectFakeApi();
afterEach(() => {
  setPageUser(null);
  resetFakeApi();
});

const named = () => requests.map(({ headers }) => headers[PAGE_USER_HEADER]);
const WEEK = { from: "2026-12-21T00:00:00Z", to: "2026-12-28T00:00:00Z", timeZone: "UTC" };
const send = (headers = {}) => api.get("/mail/calendar/events", { headers, params: WEEK });

test("a request names the user of the page, and one sent again keeps the user it was made for", async () => {
  await send();
  setPageUser("u-1");
  await send();
  setPageUser("u-2");
  await send({ [PAGE_USER_HEADER]: "u-1" });
  expect(named()).toEqual([undefined, "u-1", "u-1"]);
});

test("the bell's marks as read name the user of the page, which Mail's route asks of a change", async () => {
  const named: (string | undefined)[] = [];
  const adapter: AxiosAdapter = async (config) => {
    named.push(config.headers.get(PAGE_USER_HEADER)?.toString());
    const data = { success: true, message: "", data: { unreadCount: 0 } };
    return { status: 200, statusText: "", headers: {}, config, data };
  };
  const before = sharedApi.defaults.adapter;
  sharedApi.defaults.adapter = adapter;
  try {
    setPageUser("u-1");
    await markInboxRead("org-1", "11111111-1111-4111-8111-111111111111");
    await markAllInboxRead("org-1");
  } finally {
    sharedApi.defaults.adapter = before;
  }
  expect(named).toEqual(["u-1", "u-1"]);
});

import { afterEach, expect, mock, test } from "bun:test";
import { connectFakeApi, requests, resetFakeApi } from "@/features/mail/__tests__/fake-api";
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
const send = (headers = {}) => api.get("/mail/calendar/events", { headers });

test("a request names the user of the page, and one sent again keeps the user it was made for", async () => {
  await send();
  setPageUser("u-1");
  await send();
  setPageUser("u-2");
  await send({ [PAGE_USER_HEADER]: "u-1" });
  expect(named()).toEqual([undefined, "u-1", "u-1"]);
});

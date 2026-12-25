import { expect, test } from "bun:test";
import nextConfig from "./next.config.mjs";

// The value is compiled into the app. Without it Mail would ask for no mail
// scope and write its session into the cookie all Oba apps share.
test("builds Mail with a session of its own", () => {
  expect(nextConfig.env?.OBA_AUTH_SESSION).toBe("mail");
});

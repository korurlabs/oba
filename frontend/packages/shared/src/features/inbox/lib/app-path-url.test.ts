import { afterAll, beforeAll, describe, expect, test } from "bun:test";

import { appUrl, GRANTED_APP_OF, type ObaAppId } from "../../../constants/apps";
import { grantedAppSchema } from "../../users/schema";
import { appPathUrl } from "./app-path-url";

// Every app gets its own origin, so that a link to the wrong app cannot pass.
const ORIGINS = {
  KAZAN_URL: "https://kazan.example.test",
  KAYA_URL: "https://kaya.example.test",
  KALKAN_URL: "https://kalkan.example.test",
  OTAK_URL: "https://otak.example.test",
  DRIVE_URL: "https://drive.example.test",
  MAIL_URL: "https://mail.example.test",
};

const saved = new Map(Object.keys(ORIGINS).map((key) => [key, process.env[key]]));

beforeAll(() => {
  Object.assign(process.env, ORIGINS);
});

afterAll(() => {
  for (const [key, value] of saved) {
    if (value === undefined) delete process.env[key];
    else process.env[key] = value;
  }
});

describe("appPathUrl", () => {
  test.each([
    ["KAZAN", ORIGINS.KAZAN_URL],
    ["KAYA", ORIGINS.KAYA_URL],
    ["KALKAN", ORIGINS.KALKAN_URL],
    ["OTAK", ORIGINS.OTAK_URL],
    ["DRIVE", ORIGINS.DRIVE_URL],
    ["MAIL", ORIGINS.MAIL_URL],
  ])("links %s to its configured origin", (app, origin) => {
    expect(appPathUrl(app, "/items/1")).toBe(`${origin}/items/1`);
  });

  test("links CHAT into Kazan, which holds chat until Chat has a web app of its own", () => {
    expect(appPathUrl("CHAT", "/chat/channels/c-1")).toBe(`${ORIGINS.KAZAN_URL}/chat/channels/c-1`);
  });

  test("leads every grant of a web app back to the app that asks for it", () => {
    const entries = Object.entries(GRANTED_APP_OF);
    expect(entries.map(([, grant]) => grant).sort()).toEqual([...grantedAppSchema.options].sort());

    // CHAT links into Kazan until Chat serves its own channels, as the test above shows.
    for (const [appId, grant] of entries.filter(([, grant]) => grant !== "CHAT")) {
      expect(appPathUrl(grant, "/items/1")).toBe(`${appUrl(appId as ObaAppId)}/items/1`);
    }
  });

  test.each(["/%2F%2Fhost", "/chat/channels/c-1?message=m-1&thread=t%201"])(
    "appends %p unchanged",
    (path) => {
      expect(appPathUrl("KAZAN", path)).toBe(ORIGINS.KAZAN_URL + path);
    }
  );

  test.each(["//host", "/\\host", "/\t/host", "@host", ".host", "/", ""])(
    "refuses the path %p",
    (path) => {
      expect(appPathUrl("KAZAN", path)).toBeNull();
    }
  );

  test.each(["ULAK", "account", "kazan", "NEW_APP", ""])("refuses the unknown app %p", (app) => {
    expect(appPathUrl(app, "/items/1")).toBeNull();
  });
});

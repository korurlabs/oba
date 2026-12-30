import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import type { RuntimeConfig } from "../lib/runtime-config";
import {
  ACCOUNT_LINKS,
  APP_MARKS,
  ULAK_LINKS,
  accountOnboardingUrl,
  appUrl,
  menuApps,
} from "./apps";

const ENV_KEYS = [
  "NODE_ENV",
  "KAZAN_URL",
  "SKILLS_URL",
  "KALKAN_URL",
  "OTAK_URL",
  "DRIVE_URL",
  "CHAT_URL",
  "MAIL_URL",
  "ULAK_URL",
  "ACCOUNT_URL",
] as const;

const saved: Record<string, string | undefined> = {};

beforeEach(() => {
  for (const key of ENV_KEYS) saved[key] = process.env[key];
});

afterEach(() => {
  for (const key of ENV_KEYS) {
    if (saved[key] === undefined) delete process.env[key];
    else process.env[key] = saved[key];
  }
});

/** Replaces the app URL keys of the environment; the links read it on every access. */
function setEnv(env: Partial<Record<(typeof ENV_KEYS)[number], string>>): void {
  for (const key of ENV_KEYS) delete process.env[key];
  Object.assign(process.env, env);
}

describe("appUrl", () => {
  test("production falls back to the korur.com hosts", () => {
    setEnv({ NODE_ENV: "production" });

    expect(appUrl("kazan")).toBe("https://kazan.korur.com");
    expect(appUrl("skills")).toBe("https://skills.korur.com");
    expect(appUrl("kalkan")).toBe("https://kalkan.korur.com");
    expect(appUrl("otak")).toBe("https://otak.korur.com");
    expect(appUrl("drive")).toBe("https://drive.korur.com");
    expect(appUrl("chat")).toBe("https://chat.korur.com");
    expect(appUrl("mail")).toBe("https://mail.korur.com");
    expect(appUrl("ulak")).toBe("https://ulak.korur.com");
    expect(appUrl("account")).toBe("https://account.korur.com");
  });

  test("development falls back to the local dev ports", () => {
    setEnv({ NODE_ENV: "development" });

    expect(appUrl("kazan")).toBe("http://localhost:3002");
    expect(appUrl("skills")).toBe("http://localhost:3014");
    expect(appUrl("kalkan")).toBe("http://localhost:3019");
    expect(appUrl("otak")).toBe("http://localhost:3018");
    expect(appUrl("drive")).toBe("http://localhost:3020");
    expect(appUrl("chat")).toBe("http://localhost:3021");
    expect(appUrl("mail")).toBe("http://localhost:3022");
    expect(appUrl("ulak")).toBe("http://localhost:3016");
    expect(appUrl("account")).toBe("http://localhost:3017");
  });

  test("a configured URL wins and loses its trailing slashes", () => {
    setEnv({
      NODE_ENV: "production",
      ULAK_URL: "https://ulak.example.test//",
      KAZAN_URL: "https://kazan.example.test",
      ACCOUNT_URL: "https://account.example.test/",
      OTAK_URL: "https://otak.example.test/",
      KALKAN_URL: "https://kalkan.example.test///",
      DRIVE_URL: "https://drive.example.test/",
      CHAT_URL: "https://chat.example.test/",
      MAIL_URL: "https://mail.example.test/",
    });

    expect(appUrl("ulak")).toBe("https://ulak.example.test");
    expect(appUrl("account")).toBe("https://account.example.test");
    expect(appUrl("kazan")).toBe("https://kazan.example.test");
    expect(appUrl("otak")).toBe("https://otak.example.test");
    expect(appUrl("kalkan")).toBe("https://kalkan.example.test");
    expect(appUrl("drive")).toBe("https://drive.example.test");
    expect(appUrl("chat")).toBe("https://chat.example.test");
    expect(appUrl("mail")).toBe("https://mail.example.test");
    expect(appUrl("skills")).toBe("https://skills.korur.com");
  });

  test("an empty configured URL counts as unset", () => {
    setEnv({ NODE_ENV: "production", ULAK_URL: "" });

    expect(appUrl("ulak")).toBe("https://ulak.korur.com");
  });
});

describe("ULAK_LINKS", () => {
  test("the organizations link is the Ulak origin", () => {
    setEnv({ NODE_ENV: "production", ULAK_URL: "https://ulak.example.test/" });

    expect(ULAK_LINKS.organizations).toBe("https://ulak.example.test");
    expect(Object.keys(ULAK_LINKS)).toEqual(["organizations", "azureIntegrations"]);
  });

  test("the Azure integrations link is a path under the Ulak origin", () => {
    setEnv({ NODE_ENV: "production", ULAK_URL: "https://ulak.example.test/" });

    expect(ULAK_LINKS.azureIntegrations).toBe("https://ulak.example.test/integrations/azure");
  });

  test("follow a changed environment on the next read", () => {
    setEnv({ NODE_ENV: "production", ULAK_URL: "https://one.example.test" });
    expect(ULAK_LINKS.organizations).toBe("https://one.example.test");

    setEnv({ NODE_ENV: "production", ULAK_URL: "https://two.example.test" });
    expect(ULAK_LINKS.organizations).toBe("https://two.example.test");
  });
});

describe("ACCOUNT_LINKS", () => {
  test("are paths under the account origin, with the profile at its root", () => {
    setEnv({ NODE_ENV: "production", ACCOUNT_URL: "https://account.example.test/" });

    expect({ ...ACCOUNT_LINKS }).toEqual({
      profile: "https://account.example.test",
      invitations: "https://account.example.test/invitations",
      newOrganization: "https://account.example.test/organizations/new",
      onboarding: "https://account.example.test/onboarding",
      notifications: "https://account.example.test/notifications",
    });
  });
});

describe("accountOnboardingUrl", () => {
  test("makes a path absolute against the calling app's base URL", () => {
    setEnv({ NODE_ENV: "production" });

    const url = new URL(accountOnboardingUrl("/home?tab=mine", "https://kazan.korur.com"));

    expect(url.origin + url.pathname).toBe("https://account.korur.com/onboarding");
    expect(url.searchParams.get("callbackUrl")).toBe("https://kazan.korur.com/home?tab=mine");
  });

  test("keeps an absolute callback URL as it is", () => {
    setEnv({ NODE_ENV: "production" });

    const url = new URL(
      accountOnboardingUrl("https://ulak.korur.com/organizations", "https://kazan.korur.com")
    );

    expect(url.searchParams.get("callbackUrl")).toBe("https://ulak.korur.com/organizations");
  });
});

describe("menuApps", () => {
  const CONFIG: RuntimeConfig = {
    apiBaseUrl: undefined,
    baseUrl: undefined,
    appUrls: {
      kazan: "https://k.test",
      skills: "https://y.test",
      kalkan: "https://l.test",
      otak: "https://o.test",
      drive: "https://r.test",
      chat: "https://t.test",
      mail: "https://m.test",
      ulak: "https://a.test",
      account: "https://c.test",
    },
    vaultUrl: "https://v.test",
    mailEnabled: true,
  };

  test("lists the nine apps in menu order, each with its address, and leaves Account out", () => {
    expect(menuApps(CONFIG).map((app) => [app.id, app.url])).toEqual([
      ["ulak", "https://a.test"],
      ["kazan", "https://k.test"],
      ["skills", "https://y.test"],
      ["kalkan", "https://l.test"],
      ["otak", "https://o.test"],
      ["chat", "https://t.test"],
      ["mail", "https://m.test"],
      ["drive", "https://r.test"],
      ["vault", "https://v.test"],
    ]);
  });

  test("leaves Mail out where the deployment does not serve it", () => {
    const ids = (config: RuntimeConfig) => menuApps(config).map((app) => app.id);
    const withoutSignal: RuntimeConfig = { ...CONFIG };
    delete withoutSignal.mailEnabled;

    expect(ids({ ...CONFIG, mailEnabled: false })).not.toContain("mail");
    expect(ids(withoutSignal)).not.toContain("mail");
    expect(ids(withoutSignal)).toEqual([
      "ulak",
      "kazan",
      "skills",
      "kalkan",
      "otak",
      "chat",
      "drive",
      "vault",
    ]);
  });

  test("gives every app the mark of its header logo", () => {
    for (const app of menuApps(CONFIG)) expect(app.mark).toBe(APP_MARKS[app.id]);
  });
});

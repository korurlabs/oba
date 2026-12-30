import { afterEach, beforeEach, describe, expect, test } from "bun:test";
import {
  getRuntimeConfig,
  readRuntimeConfig,
  setBrowserRuntimeConfig,
  type RuntimeConfig,
} from "./runtime-config";

const ENV_KEYS = ["NODE_ENV", "API_BASE_URL", "BASE_URL", "SKILLS_URL", "VAULT_URL", "MAIL_ENABLED"] as const;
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

describe("readRuntimeConfig", () => {
  test("reads the environment on every call, so a changed value needs no rebuild", () => {
    process.env.NODE_ENV = "production";
    process.env.API_BASE_URL = "https://api.one.test";
    process.env.BASE_URL = "https://kazan.one.test";
    expect(readRuntimeConfig().apiBaseUrl).toBe("https://api.one.test");
    expect(readRuntimeConfig().baseUrl).toBe("https://kazan.one.test");

    process.env.API_BASE_URL = "https://api.two.test";
    process.env.BASE_URL = "https://kazan.two.test";
    expect(readRuntimeConfig().apiBaseUrl).toBe("https://api.two.test");
    expect(readRuntimeConfig().baseUrl).toBe("https://kazan.two.test");
  });

  test("an unset or empty API and base URL stay undefined", () => {
    delete process.env.API_BASE_URL;
    process.env.BASE_URL = "";

    const config: RuntimeConfig = readRuntimeConfig();

    expect(config.apiBaseUrl).toBeUndefined();
    expect(config.baseUrl).toBeUndefined();
  });

  test("Vault has its own address in every environment, unless one is configured", () => {
    for (const environment of ["development", "production"]) {
      process.env.NODE_ENV = environment;
      delete process.env.VAULT_URL;
      expect(readRuntimeConfig().vaultUrl).toBe("https://kagi.pw");
      process.env.VAULT_URL = "";
      expect(readRuntimeConfig().vaultUrl).toBe("https://kagi.pw");
      process.env.VAULT_URL = "https://vault.example.test/";
      expect(readRuntimeConfig().vaultUrl).toBe("https://vault.example.test");
    }
  });

  test("Mail is served only where MAIL_ENABLED is true, and unset only in development", () => {
    process.env.NODE_ENV = "production";
    delete process.env.MAIL_ENABLED;
    expect(readRuntimeConfig().mailEnabled).toBe(false);
    process.env.MAIL_ENABLED = "";
    expect(readRuntimeConfig().mailEnabled).toBe(false);
    process.env.MAIL_ENABLED = "false";
    expect(readRuntimeConfig().mailEnabled).toBe(false);
    process.env.MAIL_ENABLED = "true";
    expect(readRuntimeConfig().mailEnabled).toBe(true);

    process.env.NODE_ENV = "development";
    delete process.env.MAIL_ENABLED;
    expect(readRuntimeConfig().mailEnabled).toBe(true);
    process.env.MAIL_ENABLED = "false";
    expect(readRuntimeConfig().mailEnabled).toBe(false);
  });
});

describe("getRuntimeConfig", () => {
  test("reads the server environment where there is no window", () => {
    process.env.NODE_ENV = "production";
    process.env.SKILLS_URL = "https://skills.example.test/";

    expect(getRuntimeConfig().appUrls.skills).toBe("https://skills.example.test");
  });

  test("in the browser, throws before the provider has stored a config and returns it afterwards", () => {
    const global = globalThis as { window?: unknown };
    global.window = {};
    try {
      expect(() => getRuntimeConfig()).toThrow("RuntimeConfigProvider");

      const config: RuntimeConfig = {
        apiBaseUrl: "https://api.example.test",
        baseUrl: "https://kazan.example.test",
        appUrls: {
          kazan: "https://kazan.example.test",
          skills: "https://skills.example.test",
          kalkan: "https://kalkan.example.test",
          otak: "https://otak.example.test",
          drive: "https://drive.example.test",
          chat: "https://chat.example.test",
          mail: "https://mail.example.test",
          ulak: "https://ulak.example.test",
          account: "https://account.example.test",
        },
        vaultUrl: "https://vault.example.test",
      };
      setBrowserRuntimeConfig(config);

      expect(getRuntimeConfig()).toBe(config);
    } finally {
      delete global.window;
    }
  });
});

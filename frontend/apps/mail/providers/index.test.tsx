import { afterAll, expect, mock, spyOn, test } from "bun:test";
import { renderToStaticMarkup } from "react-dom/server";
import { readRuntimeConfig } from "@oba/shared/lib/runtime-config";
import { Locale } from "@oba/shared/types";

// The request's locale exists only while a server renders a page.
const actualServer = { ...(await import("next-intl/server")) };
mock.module("next-intl/server", () => ({ ...actualServer, setRequestLocale: () => {} }));
// The server also hands out the texts, so here every text is reported as missing.
const errorLog = spyOn(console, "error").mockImplementation(() => {});
afterAll(() => {
  errorLog.mockRestore();
  mock.module("next-intl/server", () => actualServer);
});

const { Providers } = await import("./index");

test("every inline script carries the page's nonce, or the policy would stop the theme", () => {
  const html = renderToStaticMarkup(
    <Providers locale={Locale.EN} runtimeConfig={readRuntimeConfig()} nonce="abc">
      <p>Page</p>
    </Providers>
  );
  const scripts = html.split("<script").slice(1);
  expect(scripts.length).toBeGreaterThan(0);
  for (const script of scripts) {
    expect(script.slice(0, script.indexOf(">"))).toContain(' nonce="abc"');
  }
});

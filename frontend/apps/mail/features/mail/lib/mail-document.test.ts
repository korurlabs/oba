import { describe, expect, test } from "bun:test";
import { GlobalRegistrator } from "@happy-dom/global-registrator";
import { mailDocument } from "./mail-document";

GlobalRegistrator.register();
const NONCE = "2f1c";

describe("mail document", () => {
  const page = mailDocument("<p>Hello</p>", false, NONCE);

  test("its policy stands before the mail and allows only embedded pictures and its own style", () => {
    const policy = page.match(/http-equiv="Content-Security-Policy" content="([^"]*)"/)?.[1];
    expect(policy).toBe(
      "default-src 'none'; img-src data:; style-src 'nonce-2f1c'; base-uri 'none'; form-action 'none'"
    );
    expect(page.indexOf("Content-Security-Policy")).toBeLessThan(page.indexOf("<p>Hello</p>"));
    expect(page.indexOf("Content-Security-Policy")).toBeLessThan(page.indexOf("<style"));
  });

  test("opens a link in a new tab and tells the site nothing about where it was opened from", () => {
    expect(page).toContain('<base target="_blank">');
    expect(page).toContain('<meta name="referrer" content="no-referrer">');
  });

  test("has colours of its own for the light and the dark theme", () => {
    const dark = mailDocument("", true, NONCE);
    expect(page).toContain("background: #ffffff");
    expect(dark).toContain("background: #0f2032");
    expect(dark).toContain("color-scheme: dark");
  });

  test.each([
    ["prerender", '<link rel="prerender" href="https://sender.example/seen">'],
    ["preconnect inside a table", '<table><tr><td><LINK rel=preconnect href="//sender.example">'],
    ["refresh", '<meta http-equiv="refresh" content="0;url=https://sender.example">'],
    [
      "prerender in a declarative shadow root",
      '<div><template shadowrootmode="open"><link rel="prerender" href="https://sender.example/seen"></template></div>',
    ],
    [
      "refresh in a template inside a template",
      '<template><template><meta http-equiv="refresh" content="0;url=https://sender.example"></template></template>',
    ],
  ])("takes out what can call another server before a click: %s", (_, element) => {
    const [, body] = mailDocument(`<p>Hi</p>${element}<p>Bye</p>`, false, NONCE).split("<body>");
    expect(body).not.toMatch(/<(link|meta|template)|sender\.example/i);
    expect(body).toContain("<p>Hi</p>");
    expect(body).toContain("<p>Bye</p>");
  });

  test("leaves a mail without those as it was", () => {
    const html = '<p>A <a href="https://korur.example">link</a> &amp; a <b>word</p>';
    expect(mailDocument(html, false, NONCE)).toContain(`<body>${html}</body>`);
  });
});

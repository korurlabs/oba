import { describe, expect, test } from "bun:test";
import { mailDocument } from "./mail-document";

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
});

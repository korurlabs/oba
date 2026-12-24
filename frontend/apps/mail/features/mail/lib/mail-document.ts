/** The colours of the page's card, repeated here because the frame cannot read the page's styles. */
const COLORS = {
  light: { card: "#ffffff", text: "#112a41", link: "#125aa6", muted: "#4b647b" },
  dark: { card: "#0f2032", text: "#eaf3fc", link: "#8ec8ff", muted: "#98b1c8" },
} as const;

/** Repeated until nothing is found, as what one parse leaves can read as an element in the next. */
function withoutLinksAndMetas(html: string): string {
  const { body } = new DOMParser().parseFromString(`<body>${html}`, "text/html");
  const found = body.querySelectorAll("link, meta");
  if (found.length === 0) return html;
  for (const element of found) element.remove();
  return withoutLinksAndMetas(body.innerHTML);
}

/**
 * The document a received mail is shown in. The server already took out what is
 * not text, a table, a link or a picture; this is the layer that holds when
 * something slips through.
 *
 * - The policy stands before the mail and allows one style sheet, by a nonce
 *   the sender cannot know, and pictures that are inside the mail. A picture on
 *   another server would tell its owner that the mail was opened.
 * - No `link` or `meta` of the sender stays, because the policy does not stop a
 *   page from being fetched ahead, or the page from being sent on.
 * - A link opens in a new tab and does not say where it was opened from.
 * - The sender's colours give way to the app's own, because a mail written for
 *   a white page would be unreadable in the dark.
 *
 * It needs the browser's parser, so it cannot be made on the server.
 */
export function mailDocument(html: string, isDark: boolean, nonce: string): string {
  const { card, text, link, muted } = COLORS[isDark ? "dark" : "light"];
  const policy = `default-src 'none'; img-src data:; style-src 'nonce-${nonce}'; base-uri 'none'; form-action 'none'`;
  return `<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8">
<meta http-equiv="Content-Security-Policy" content="${policy}">
<meta name="referrer" content="no-referrer">
<base target="_blank">
<style nonce="${nonce}">
:root { color-scheme: ${isDark ? "dark" : "light"}; }
body {
  margin: 0;
  padding: 2px;
  background: ${card};
  color: ${text};
  font: 16px/1.6 Inter, system-ui, sans-serif;
  overflow-wrap: anywhere;
}
body * { background-color: transparent !important; color: inherit !important; }
body a[href] { color: ${link} !important; text-decoration: underline; }
a:focus-visible { outline: 2px solid ${link}; outline-offset: 2px; }
img { max-width: 100% !important; height: auto !important; }
img:not([src]) { color: ${muted} !important; font-size: 13px; }
table { max-width: 100% !important; }
blockquote { margin: 0 0 0 16px; color: ${muted} !important; }
pre { white-space: pre-wrap; }
</style>
</head>
<body>${withoutLinksAndMetas(html)}</body>
</html>`;
}

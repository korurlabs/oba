/** The request header that carries the nonce from the proxy to the root layout. */
export const NONCE_HEADER = "x-nonce";

/** A new unguessable value for one page; a script tag without it does not run. */
export function createNonce(): string {
  return Buffer.from(crypto.randomUUID()).toString("base64");
}

/**
 * What a page of Mail may load and where it may send data.
 *
 * Mail shows text that strangers send, so the policy is the second line behind
 * escaping it: an injected script does not run, and one that did could not call
 * another server, though it could still open another page. Images are Mail's
 * own too, because a remote image tells its sender that, when and where the
 * mail was opened.
 *
 * - `style-src` allows inline styles: the toasts and the positioned menus write
 *   them at run time, without a nonce.
 * - `form-action` names the login server, because signing out is a form post
 *   that is redirected there and browsers check redirects as well.
 * - `frame-src` is closed. A frame filled through `srcdoc` loads nothing and
 *   still works; it inherits this policy, so a mail shown in one gets no
 *   scripts and no remote images either.
 * - In development React needs `eval` to rebuild server stack traces.
 */
export function contentSecurityPolicy(nonce: string, loginServer: string | undefined): string {
  const evalInDevelopment = process.env.NODE_ENV === "development" ? " 'unsafe-eval'" : "";
  const loginOrigin =
    loginServer && URL.canParse(loginServer) ? ` ${new URL(loginServer).origin}` : "";
  return [
    "default-src 'none'",
    `script-src 'self' 'nonce-${nonce}'${evalInDevelopment}`,
    "style-src 'self' 'unsafe-inline'",
    "img-src 'self' data: blob:",
    "font-src 'self'",
    "connect-src 'self'",
    "frame-src 'none'",
    "frame-ancestors 'none'",
    "base-uri 'none'",
    `form-action 'self'${loginOrigin}`,
  ].join("; ");
}

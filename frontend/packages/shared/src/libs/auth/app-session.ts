/**
 * Which session an Oba app signs its users in to.
 *
 * The Oba apps share one session: one cookie on the parent domain, issued
 * through one Keycloak client, so every app that reads it holds the same
 * access token. That is right as long as the token only opens the Oba API.
 *
 * Mail's token also opens the user's mailbox at the mail server. In the shared
 * session every other app would hold it too, so Mail has a session of its own:
 * its own cookie, which the browser sends to Mail's host only, its own Keycloak
 * client, and the only sign-in that asks for the mail scopes. People still sign
 * in once, because Keycloak's own session answers the second sign-in.
 *
 * The app names its session with OBA_AUTH_SESSION, set under `env` in its
 * next.config, which compiles the value into the app. A deployment therefore
 * cannot forget it and so put Mail's token into the shared cookie.
 */
export interface AppSession {
  /** First part of the names of a session only this app has; undefined for the shared session. */
  cookiePrefix?: string;
  /** What the access token may be used for, as asked for at sign-in. */
  scope: string;
  /** True when no response to the browser may hold the access token; the app's own server then calls the API. */
  tokenStaysOnServer?: boolean;
}

const IDENTITY_SCOPE = "openid profile email";

const SHARED_SESSION: AppSession = { scope: IDENTITY_SCOPE };

const OWN_SESSIONS = new Map<string, AppSession>([
  [
    "mail",
    {
      cookiePrefix: "oba-mail",
      tokenStaysOnServer: true,
      // The scope names are the ones the mail server reads from the token.
      scope: [
        IDENTITY_SCOPE,
        "urn:ietf:params:oauth:scope:mail",
        "urn:ietf:params:oauth:scope:contacts",
        "urn:ietf:params:oauth:scope:calendars",
      ].join(" "),
    },
  ],
]);

/**
 * The session of the running app. An unknown name throws instead of falling
 * back to the shared session, which would hand the app's token to all others.
 */
export function appSession(): AppSession {
  // Written out in full, because Next.js replaces exactly this expression at build time.
  const name = process.env.OBA_AUTH_SESSION;
  if (!name) return SHARED_SESSION;
  const session = OWN_SESSIONS.get(name);
  if (!session) throw new Error(`OBA_AUTH_SESSION names an unknown session: ${name}`);
  return session;
}

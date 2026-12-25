import { appUrl, type ObaAppId } from "../../../constants/apps";
import { grantedAppSchema, type GrantedApp } from "../../users/schema";

/**
 * The web app that opens the paths of each grant. Written out as a full record,
 * so that a new grantable app does not compile until it has an origin to link
 * to. It is the inverse of `GRANTED_APP_OF`, with CHAT as the one deliberate
 * exception: people still read their channels in Kazan, so a CHAT path opens
 * there and not in the Chat app.
 */
const APP_ID_OF_GRANT: Record<GrantedApp, ObaAppId> = {
  KAZAN: "kazan",
  KAYA: "kaya",
  KALKAN: "kalkan",
  OTAK: "otak",
  DRIVE: "drive",
  CHAT: "kazan",
  MAIL: "mail",
};

/**
 * One leading slash, then no second slash, and no backslash, control character
 * or whitespace anywhere. The server checks stored paths by the same rule, but
 * this check is stricter: `\s` and `\p{Cc}` also match non-ASCII characters
 * here, such as the no-break space, where the server matches ASCII only.
 */
const APP_PATH_PATTERN = /^\/[^/\\\p{Cc}\s][^\\\p{Cc}\s]*$/u;

/**
 * The absolute link to a path inside an app, or null when the app is unknown
 * or the path is not safe to link to. An origin has no trailing slash, so a
 * path such as `.evil.example` or `@evil.example` would change the host.
 *
 * The path is appended exactly as given, never decoded or resolved as a URL:
 * an encoded form such as `/%2F%2Fhost` is safe only while it stays encoded.
 */
export function appPathUrl(app: string, path: string): string | null {
  const grant = grantedAppSchema.safeParse(app);
  if (!grant.success || !APP_PATH_PATTERN.test(path)) {
    return null;
  }
  return appUrl(APP_ID_OF_GRANT[grant.data]) + path;
}

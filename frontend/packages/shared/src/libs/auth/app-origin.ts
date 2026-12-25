import type { NextRequest } from "next/server";

/**
 * The public origin of this app. AUTH_URL comes first because Keycloak only
 * accepts the post-logout redirect URIs registered for the client, and those
 * are the public URLs; the request origin is the fallback for a missing or
 * invalid AUTH_URL. Behind the ingress the request origin is an internal one.
 */
export function appOrigin(request: NextRequest): string {
  const authUrl: string | undefined = process.env.AUTH_URL;
  if (authUrl && URL.canParse(authUrl)) {
    return new URL(authUrl).origin;
  }
  return request.nextUrl.origin;
}

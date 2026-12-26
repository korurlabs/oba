import type { NextRequest } from "next/server";
import { getToken } from "next-auth/jwt";
import { sessionCookieName } from "@oba/shared/libs/auth/session-cookie";
import { decodeToken } from "@oba/shared/libs/auth/token-decode";

/** The user of the session a request came with, by the id the browser knows as `session.sub`. */
export async function readRequestUser(request: NextRequest): Promise<string | null> {
  const cookieName = sessionCookieName(process.env.AUTH_URL);
  const token = await getToken({
    req: request,
    secret: process.env.AUTH_SECRET,
    cookieName,
    salt: cookieName,
  });
  return token?.id_token ? (decodeToken(token.id_token).sub ?? null) : null;
}

import type { NextRequest } from "next/server";
import { readRuntimeConfig } from "@oba/shared/lib/runtime-config";
import { readRequestToken } from "@oba/shared/libs/auth/request-token";
import type { ApiResponse } from "@oba/shared/schema";
import {
  apiRequestHeaders,
  apiTarget,
  browserResponseHeaders,
  isFromMail,
} from "@/lib/api/oba-forward";
import { PAGE_USER_HEADER, USER_CHANGED } from "@/lib/api/page-user";
import { readRequestUser } from "@/lib/api/request-user";

/**
 * Mail's way to the Oba API. The access token opens the user's mailbox, so it
 * never reaches the browser: the browser calls this route with its session
 * cookie, and the token is added here. Bodies are streamed in both directions.
 */

/** These change nothing, so they may come without the user of their page: a link to a file cannot name one. */
const READING_METHODS = ["GET", "HEAD"];
const NO_BODY_STATUSES = [204, 205, 304];
/** The browser has gone, so nobody reads this answer; nginx names the case the same way. */
const CLIENT_CLOSED_REQUEST = 499;

async function forward(request: NextRequest): Promise<Response> {
  if (!isFromMail(request)) return refuse(403, "FORBIDDEN", "Forbidden");

  const { apiBaseUrl } = readRuntimeConfig();
  if (!apiBaseUrl) {
    console.error("[mail api] API_BASE_URL is not set");
    return refuse(502, "API_UNAVAILABLE", "The service is unavailable");
  }
  const target = apiTarget(request, apiBaseUrl);
  if (!target) return refuse(404, "NOT_FOUND", "Not found");

  const token = await readRequestToken(request);
  if (!token) return refuse(401, "UNAUTHORIZED", "Unauthorized");
  const pageUser = request.headers.get(PAGE_USER_HEADER);
  const isRefused = pageUser
    ? pageUser !== (await readRequestUser(request))
    : !READING_METHODS.includes(request.method);
  const response = isRefused
    ? refuse(409, USER_CHANGED, "Another user is signed in")
    : await callApi(request, target, token.accessToken);
  // A renewed session is stored on a refusal too, or the next renewal uses a spent token.
  for (const cookie of token.setCookies) response.headers.append("Set-Cookie", cookie);
  return response;
}

async function callApi(request: NextRequest, target: URL, accessToken: string): Promise<Response> {
  // `duplex` is required for a streamed body and missing from the DOM's type.
  const init: RequestInit & { duplex: "half" } = {
    method: request.method,
    headers: apiRequestHeaders(request, accessToken),
    body: request.body,
    duplex: "half",
    cache: "no-store",
    // Followed here, a redirect would take the token along to wherever it points.
    redirect: "manual",
    signal: request.signal,
  };

  let answer: Response;
  try {
    answer = await fetch(target, init);
  } catch (error) {
    if (request.signal.aborted) return new Response(null, { status: CLIENT_CLOSED_REQUEST });
    // Only the reason is logged: the full error can hold the query, with what the user searched for.
    console.error(
      `[mail api] ${request.method} ${target.pathname} got no answer:`,
      failureCode(error)
    );
    return refuse(502, "API_UNAVAILABLE", "The service is unavailable");
  }

  if (answer.status >= 300 && answer.status < 400 && answer.status !== 304) {
    await answer.body?.cancel();
    console.error(`[mail api] ${request.method} ${target.pathname} answered with a redirect`);
    return refuse(502, "API_UNAVAILABLE", "The service is unavailable");
  }
  return new Response(NO_BODY_STATUSES.includes(answer.status) ? null : answer.body, {
    status: answer.status,
    headers: browserResponseHeaders(answer.headers),
  });
}

/** The system's code of a failed request, such as ECONNREFUSED; Node.js puts it on the cause. */
function failureCode(error: unknown): unknown {
  const failure = error as { name?: string; code?: unknown; cause?: { code?: unknown } } | null;
  return failure?.cause?.code ?? failure?.code ?? failure?.name;
}

/** An error of this route, in the envelope the API client reads. */
function refuse(status: number, code: string, message: string): Response {
  const body: ApiResponse = { success: false, message, error: { code, message, errorValues: {} } };
  return Response.json(body, { status, headers: { "Cache-Control": "no-store" } });
}

export { forward as GET, forward as POST, forward as PUT, forward as PATCH, forward as DELETE };

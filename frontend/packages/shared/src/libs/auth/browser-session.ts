import { appSession } from "./app-session";

/**
 * Takes the access token out of an Auth.js response, for an app whose token
 * must stay on its server; the response of every other app is returned as is.
 *
 * Every JSON response is checked, not only the session path, so that no
 * spelling of the path and no later Auth.js version lets a token through.
 * `tokenOnServer` tells the browser code that API calls will work all the same.
 */
export async function withoutAccessToken(response: Response): Promise<Response> {
  if (!appSession().tokenStaysOnServer) return response;
  if (!response.headers.get("Content-Type")?.includes("application/json")) return response;

  const body: unknown = await response.json();
  const headers = new Headers(response.headers);
  headers.delete("Content-Length");
  return new Response(JSON.stringify(browserBody(body)), {
    status: response.status,
    statusText: response.statusText,
    headers,
  });
}

function browserBody(body: unknown): unknown {
  if (body === null || typeof body !== "object" || !("accessToken" in body)) return body;
  const { accessToken, ...rest } = body;
  return { ...rest, tokenOnServer: Boolean(accessToken) };
}

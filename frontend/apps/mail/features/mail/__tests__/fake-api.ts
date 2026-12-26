import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from "axios";
import { api } from "@/lib/api/client";
import { answerEvents } from "@/features/calendar/__tests__/sample-events";
import { MAIL_ROUTES, resetMailRoutes } from "./mail-routes";
import { Refusal, type Route } from "./refusal";

export { Refusal };

const ROUTES: Route[] = [
  [
    "get",
    /^\/mail\/calendar\/events$/,
    ({ params }) => answerEvents(params) ?? new Refusal(422, "GEN_VAL_001"),
  ],
  ...MAIL_ROUTES,
];

/** Every request of the test so far, as "method path". */
export const requests: {
  line: string;
  params: Record<string, string>;
  body: unknown;
  headers: Record<string, unknown>;
}[] = [];

/** "offline" is no answer at all, "pending" one that does not come until the page gives up. */
type Failure = Refusal | "offline" | "pending";

/** What a request gets instead of its answer. */
const failures = new Map<string, Failure>();

/** Makes every request whose "method path" starts with `line` fail, until it is allowed again. */
export function failRequests(line: string, failure: Failure): void {
  failures.set(line, failure);
}

/** Makes the answers to every request that starts with `line` wait until the test lets them go. */
export function holdAnswers(line: string): () => void {
  let letGo = () => {};
  held.set(line, new Promise<void>((resolve) => (letGo = resolve)));
  return () => {
    held.delete(line);
    letGo();
  };
}
const held = new Map<string, Promise<void>>();

export function allowRequests(): void {
  failures.clear();
}

/** What stores something new answers 201, as the API does; everything else 200. */
const STORES = ["post /mail/drafts", "post /mail/attachments"];

function findFailure(line: string) {
  return [...failures].find(([start]) => line.startsWith(start))?.[1];
}

/** What a request carries, as the server reads it. */
function bodyOf({ data }: InternalAxiosRequestConfig): unknown {
  return typeof data === "string" ? JSON.parse(data) : data;
}

function answerTo(line: string, config: InternalAxiosRequestConfig): unknown {
  const [method, path] = line.split(" ") as [string, string];
  for (const [routeMethod, pattern, answer] of ROUTES) {
    const match = routeMethod === method ? pattern.exec(path) : null;
    if (match) {
      const ids = match.slice(1).map(decodeURIComponent);
      return answer({ params: config.params ?? {}, body: bodyOf(config), ids });
    }
  }
  return new Refusal(404, "NOT_FOUND");
}

/** Answers Mail's requests from memory, in the envelope and with the refusals of the API. */
const adapter: AxiosAdapter = async (config) => {
  const line = `${config.method} ${config.url}`;
  requests.push({
    line,
    params: config.params ?? {},
    body: bodyOf(config),
    headers: { ...config.headers },
  });
  await [...held].find(([start]) => line.startsWith(start))?.[1];
  const failure = findFailure(line);
  if (failure === "offline") throw new AxiosError("Network Error", "ERR_NETWORK", config);
  if (failure === "pending") {
    return new Promise((_, reject) => {
      const give = () => reject(new AxiosError("canceled", "ERR_CANCELED", config));
      (config.signal as AbortSignal | undefined)?.addEventListener("abort", give);
    });
  }
  const data = failure ?? answerTo(line, config);
  if (data instanceof Blob) return { status: 200, statusText: "", headers: {}, config, data };
  if (!(data instanceof Refusal)) {
    return {
      status: STORES.includes(line) ? 201 : 200,
      statusText: "",
      headers: {},
      config,
      data: { success: true, message: "", data: data ?? null },
    };
  }
  const { status, code, retryAfter } = data;
  const error = code && { code, message: "Refused", errorValues: data.errorValues };
  const envelope = { success: false, message: "Refused", error };
  // A request for a file gets its refusal as a file too, as from the browser.
  const body = config.responseType === "blob" ? new Blob([JSON.stringify(envelope)]) : envelope;
  const response = {
    status,
    statusText: "",
    headers: retryAfter === undefined ? {} : { "retry-after": String(retryAfter) },
    config,
    data: body,
  };
  throw new AxiosError("Refused", "ERR_BAD_REQUEST", config, null, response);
};

/** Puts the fake API behind Mail's client; the client itself is the real one. */
export function connectFakeApi(): void {
  api.defaults.adapter = adapter;
  api.defaults.baseURL = "https://api.example.test";
}

export function resetFakeApi(): void {
  requests.length = 0;
  resetMailRoutes();
  allowRequests();
}

import { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from "axios";
import { api } from "@/lib/api/client";
import { answerEvents } from "@/features/calendar/__tests__/sample-events";

/** A refusal of the API: its status and error code. */
export class Refusal {
  constructor(
    readonly status: number,
    readonly code?: string
  ) {}
}

type Call = { params: Record<string, string>; body: unknown; ids: string[] };
type Route = [method: string, path: RegExp, answer: (call: Call) => unknown];

const ROUTES: Route[] = [
  [
    "get",
    /^\/mail\/calendar\/events$/,
    ({ params }) => answerEvents(params) ?? new Refusal(422, "GEN_VAL_001"),
  ],
];

/** Every request of the test so far, as "method path". */
export const requests: { line: string; body: unknown; headers: Record<string, unknown> }[] = [];

/** What a request gets instead of its answer; "offline" is no answer at all. */
const failures = new Map<string, Refusal | "offline">();

/** Makes every request whose "method path" starts with `line` fail, until it is allowed again. */
export function failRequests(line: string, failure: Refusal | "offline"): void {
  failures.set(line, failure);
}

export function allowRequests(): void {
  failures.clear();
}

function findFailure(line: string) {
  return [...failures].find(([start]) => line.startsWith(start))?.[1];
}

function answerTo(line: string, config: InternalAxiosRequestConfig): unknown {
  const [method, path] = line.split(" ") as [string, string];
  const body: unknown = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
  for (const [routeMethod, pattern, answer] of ROUTES) {
    const match = routeMethod === method ? pattern.exec(path) : null;
    if (match) {
      const ids = match.slice(1).map(decodeURIComponent);
      return answer({ params: config.params ?? {}, body, ids });
    }
  }
  return new Refusal(404, "NOT_FOUND");
}

/** Answers Mail's requests from memory, in the envelope and with the refusals of the API. */
const adapter: AxiosAdapter = async (config) => {
  const line = `${config.method} ${config.url}`;
  requests.push({ line, body: config.data, headers: { ...config.headers } });
  const failure = findFailure(line);
  if (failure === "offline") throw new AxiosError("Network Error", "ERR_NETWORK", config);
  const data = failure ?? answerTo(line, config);
  if (!(data instanceof Refusal)) {
    return {
      status: 200,
      statusText: "",
      headers: {},
      config,
      data: { success: true, message: "", data: data ?? null },
    };
  }
  const { status, code } = data;
  const error = code && { code, message: "Refused", errorValues: {} };
  const response = {
    status,
    statusText: "",
    headers: {},
    config,
    data: { success: false, message: "Refused", error },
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
  allowRequests();
}

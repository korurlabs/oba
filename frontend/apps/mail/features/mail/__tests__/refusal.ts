/** A refusal of the API: its status and error code, and the seconds to wait. */
export class Refusal {
  constructor(
    readonly status: number,
    readonly code?: string,
    readonly errorValues: Record<string, unknown> = {},
    readonly retryAfter?: number
  ) {}
}

type Call = { params: Record<string, string>; body: unknown; ids: string[] };
export type Route = [method: string, path: RegExp, answer: (call: Call) => unknown];

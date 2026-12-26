/** A refusal of the API: its status and error code, and the seconds to wait. */
export class Refusal {
  errorValues: Record<string, unknown> = {};

  constructor(
    readonly status: number,
    readonly code?: string,
    readonly retryAfter?: number
  ) {}

  /** The values the API names with the error, such as a limit. */
  withValues(values: Record<string, unknown>): this {
    this.errorValues = values;
    return this;
  }
}

type Call = { params: Record<string, string>; body: unknown; ids: string[] };
export type Route = [method: string, path: RegExp, answer: (call: Call) => unknown];

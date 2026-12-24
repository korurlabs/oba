/** A refusal of the API: its status and error code. */
export class Refusal {
  constructor(
    readonly status: number,
    readonly code?: string,
    readonly errorValues: Record<string, unknown> = {}
  ) {}
}

type Call = { params: Record<string, string>; body: unknown; ids: string[] };
export type Route = [method: string, path: RegExp, answer: (call: Call) => unknown];

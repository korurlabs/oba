import type { z } from "zod";
import type { ApiResponse } from "@oba/shared/schema";

/** The envelope with its data checked, so a field the server leaves out gets its default. */
export function withData<Data>(
  schema: z.ZodType<Data>,
  body: ApiResponse<unknown>
): ApiResponse<Data> {
  return { ...body, data: schema.parse(body.data) };
}

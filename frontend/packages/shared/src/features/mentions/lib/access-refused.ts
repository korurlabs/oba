import { isApiError } from "../../../api/axios";

/** True when the server refused the member, who may then no longer read earlier rows. */
export function isAccessRefused(error: unknown): boolean {
  return isApiError(error) && (error.status === 401 || error.status === 403);
}

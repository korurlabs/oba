import { isApiError } from "../../../api/axios";

/**
 * The parts of an error that are safe to log. The error object itself is not:
 * the cause of an `ApiError` carries the request with its bearer token.
 */
export function loggableError(error: Error) {
  return {
    message: error.message,
    status: isApiError(error) ? error.status : undefined,
    code: isApiError(error) ? error.code : undefined,
  };
}

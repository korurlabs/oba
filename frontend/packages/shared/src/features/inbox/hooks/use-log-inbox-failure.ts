"use client";

import { useEffect, useRef } from "react";

import { loggableError } from "../lib/loggable-error";

/**
 * Logs equal failures of an inbox query once until a success, so that an outage
 * does not add a line on every poll. An error counts before `isSuccess`, because
 * a caller may also report a successful answer that holds no data.
 */
export function useLogInboxFailure(source: string, error: Error | null, isSuccess: boolean): void {
  const lastLogged = useRef<ReturnType<typeof loggableError> | null>(null);

  useEffect(() => {
    if (error) {
      const failure = loggableError(error);
      const last = lastLogged.current;
      if (
        last?.message !== failure.message ||
        last.status !== failure.status ||
        last.code !== failure.code
      ) {
        lastLogged.current = failure;
        console.error(source, failure);
      }
    } else if (isSuccess) {
      lastLogged.current = null;
    }
  }, [source, error, isSuccess]);
}

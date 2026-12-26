"use client";

import { useCallback, useSyncExternalStore } from "react";

/** The whole seconds left until a moment, counting down to 0; 0 without a moment. */
export function useSecondsUntil(moment: number | null): number {
  const subscribe = useCallback(
    (onChange: () => void) => {
      if (moment === null || moment <= Date.now()) return () => undefined;
      const timer = setInterval(() => {
        onChange();
        if (moment <= Date.now()) clearInterval(timer);
      }, 200);
      return () => clearInterval(timer);
    },
    [moment]
  );
  const left = () => (moment === null ? 0 : Math.max(0, Math.ceil((moment - Date.now()) / 1000)));
  return useSyncExternalStore(subscribe, left, () => 0);
}

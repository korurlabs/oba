"use client";

import { useEffect, useRef } from "react";

import { openInSameTab } from "../lib/open-in-same-tab";
import { useMarkInboxRead } from "./use-inbox";

/** The longest a click waits for the mark before it navigates. */
const OPEN_WAIT_MS = 1_000;

/**
 * Opens a notification after marking it read, because navigating at once could
 * cancel that request. Unmounting the calling component cancels the opening.
 */
export function useOpenNotification(organizationId: string) {
  const markInboxRead = useMarkInboxRead();
  const isMounted = useRef(false);
  const isOpening = useRef(false);
  // Holds the wait before navigating, then the release after it, never both.
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);

  useEffect(() => {
    isMounted.current = true;
    return () => {
      isMounted.current = false;
      isOpening.current = false;
      clearTimeout(timer.current);
    };
  }, []);

  const open = async (notificationId: string, url: string): Promise<void> => {
    if (isOpening.current) {
      return;
    }
    isOpening.current = true;
    // A failed mark still navigates. Nothing is swallowed: the mutation hook
    // has already logged the failure and shown it as a toast.
    await Promise.race([
      Promise.allSettled([markInboxRead.mutateAsync({ organizationId, notificationId })]),
      new Promise<void>((resolve) => {
        timer.current = setTimeout(resolve, OPEN_WAIT_MS);
      }),
    ]);
    if (!isMounted.current) {
      return;
    }
    clearTimeout(timer.current);
    openInSameTab(url);

    // The page still takes clicks while it unloads. The release lets the rows
    // work again after a cancelled unload or a return with the Back button.
    timer.current = setTimeout(() => {
      isOpening.current = false;
    }, OPEN_WAIT_MS);
  };

  const markRead = (notificationId: string): void => {
    markInboxRead.mutate({ organizationId, notificationId });
  };

  return { open, markRead };
}

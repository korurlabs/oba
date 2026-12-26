"use client";

import { useSyncExternalStore } from "react";
import { isApplePlatform } from "../lib/chat-shortcuts";

/** The platform never changes while the page is open. */
const subscribeNever = () => () => undefined;
/** The server renders Ctrl; the browser corrects it to ⌘ on Apple devices. */
const serverIsApple = () => false;

/** Whether keys are shown as on an Apple device (⌘ ⌥ ⇧). */
export function useIsApplePlatform(): boolean {
  return useSyncExternalStore(subscribeNever, isApplePlatform, serverIsApple);
}

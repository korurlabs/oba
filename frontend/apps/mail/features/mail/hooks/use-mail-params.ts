"use client";

import { useQueryStates } from "nuqs";
import { mailParams } from "./mail-params";

/** The search, the unread filter and the open mail, from the URL. */
export function useMailParams() {
  return useQueryStates(mailParams);
}

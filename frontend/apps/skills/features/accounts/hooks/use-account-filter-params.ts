"use client";

import { parseAsString, useQueryStates } from "nuqs";
import type { Values } from "nuqs";

/**
 * The accounts list's user filter and search, kept in the URL so a reload or
 * a shared link shows the same rows. `userId` keeps the links that already
 * open the list on one user's accounts working.
 */
export const accountFilterParams = {
  userId: parseAsString,
  search: parseAsString.withDefault(""),
};

export type AccountFilterParams = Values<typeof accountFilterParams>;

export function useAccountFilterParams() {
  return useQueryStates(accountFilterParams);
}

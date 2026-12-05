"use client";

import { useQueryStates } from "nuqs";
import { assetFilterParams } from "./register-filter-params";

/** The search, filters, sort and open detail of the Assets page, from the URL. */
export function useAssetFilterParams() {
  return useQueryStates(assetFilterParams);
}

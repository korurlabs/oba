"use client";

import { useQueryStates } from "nuqs";
import { deviceCommandFilterParams } from "../lib/device-command-filters";

/** The command history's sort and page, read from and written to the URL. */
export function useDeviceCommandFilterParams() {
  return useQueryStates(deviceCommandFilterParams);
}

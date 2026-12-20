"use client";

import { useQueryStates } from "nuqs";
import { deviceFilterParams } from "../lib/device-filters";

/** The device list's search, filters, sort and page, synced with the URL. */
export function useDeviceFilterParams() {
  return useQueryStates(deviceFilterParams);
}

import { createLoader, parseAsInteger, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import {
  DEVICE_COMMANDS_PAGE_SIZE,
  DeviceCommandSortBySchema,
  SortDirectionSchema,
  type DeviceCommandQueryRequest,
} from "../schemas";

/**
 * The command history's sort and page in the URL, so a page of the history can
 * be reloaded and shared. Server-safe: the device page parses the URL with the
 * same parsers to prefetch under the key the client builds. Newest first by
 * default, the order the API uses without a sort, because an admin opens the
 * history to see what just happened to the Mac.
 */
export const deviceCommandFilterParams = {
  page: parseAsInteger.withDefault(1),
  sortBy: parseAsStringEnum(DeviceCommandSortBySchema.options).withDefault("createdAt"),
  sortDirection: parseAsStringEnum(SortDirectionSchema.options).withDefault("desc"),
};

export type DeviceCommandFilterParams = Values<typeof deviceCommandFilterParams>;

export const loadDeviceCommandFilterParams = createLoader(deviceCommandFilterParams);

/** The query the history sends for its URL state; never a page below 1. */
export function toDeviceCommandQuery(
  filters: DeviceCommandFilterParams
): DeviceCommandQueryRequest {
  return {
    page: Math.max(1, filters.page),
    amount: DEVICE_COMMANDS_PAGE_SIZE,
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
}

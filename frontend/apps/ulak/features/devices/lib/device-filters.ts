import { createLoader, parseAsInteger, parseAsString, parseAsStringEnum } from "nuqs/server";
import type { Values } from "nuqs";
import { isSearching } from "@/lib/list-search";
import {
  DEVICE_SEARCH_MAX_LENGTH,
  DEVICES_PAGE_SIZE,
  DeviceSortBySchema,
  DeviceStatusSchema,
  SortDirectionSchema,
  type DeviceQueryRequest,
} from "../schemas";

/**
 * The device list's search, filters, sort and page in the URL, so a narrowed
 * list can be reloaded and shared. Server-safe: the page parses the URL with
 * the same parsers to prefetch under the key the client builds. By serial
 * number by default, the order the API uses without a sort.
 */
export const deviceFilterParams = {
  search: parseAsString,
  status: parseAsStringEnum(DeviceStatusSchema.options),
  owner: parseAsString,
  page: parseAsInteger.withDefault(1),
  sortBy: parseAsStringEnum(DeviceSortBySchema.options).withDefault("serialNumber"),
  sortDirection: parseAsStringEnum(SortDirectionSchema.options).withDefault("asc"),
};

export type DeviceFilterParams = Values<typeof deviceFilterParams>;

export const loadDeviceFilterParams = createLoader(deviceFilterParams);

/** The search and every filter cleared, back on the first page; the sort stays. */
export const CLEARED_DEVICE_FILTERS = { search: null, status: null, owner: null, page: 1 };

/** The filters of the popover cleared, back on the first page; the search stays. */
export const CLEARED_DEVICE_POPOVER_FILTERS = { status: null, owner: null, page: 1 };

/**
 * The query the list sends for its URL state. An empty filter is left out, so
 * the client and the server prefetch build the same key, and a search longer
 * than the API takes is cut to its limit rather than refused.
 */
export function toDeviceQuery(filters: DeviceFilterParams): DeviceQueryRequest {
  const query: DeviceQueryRequest = {
    page: Math.max(1, filters.page),
    amount: DEVICES_PAGE_SIZE,
    sortBy: filters.sortBy,
    sortDirection: filters.sortDirection,
  };
  const search = filters.search?.trim().slice(0, DEVICE_SEARCH_MAX_LENGTH);
  if (search) query.search = search;
  if (filters.status) query.status = filters.status;
  if (filters.owner) query.ownerUserId = filters.owner;
  return query;
}

/** True when the search or a filter narrows the list. */
export function hasActiveDeviceFilter(filters: DeviceFilterParams): boolean {
  return isSearching(filters.search) || !!filters.status || !!filters.owner;
}

import type { SelectOption } from "@oba/shared/features/form";
import {
  ASSET_PAGE_SIZE_MAX,
  AssetSortBy,
  SortDirection,
  type AssetListParams,
  type AssetListResponse,
  type AssetStatus,
  REGISTER_SEARCH_MAX_LENGTH,
} from "../schemas";

/**
 * How an asset is named in titles and labels: its key, or its name while it
 * has none, as a discovered find before it is taken into scope.
 */
export function assetLabel(asset: Pick<AssetListResponse, "key" | "name">): string {
  return asset.key ?? asset.name;
}

/** An asset as a picker option: key and name, or the name alone while it has no key. */
export function assetOption(asset: Pick<AssetListResponse, "id" | "key" | "name">): SelectOption {
  return { value: asset.id, label: asset.key ? `${asset.key} · ${asset.name}` : asset.name };
}

/**
 * The asset list request of a picker's search: the first page of the
 * inventory by key. Only inventory assets (manual ones and finds taken into
 * scope) may carry risks and controls, so the server leaves out new, linked
 * and ignored finds, and the search narrows the page instead of the browser
 * loading every asset. `status` keeps one status, as a parent must be active.
 */
export function assetPickerParams(search: string, status?: AssetStatus): AssetListParams {
  const params: AssetListParams = {
    page: 1,
    amount: ASSET_PAGE_SIZE_MAX,
    inventory: true,
    sortBy: AssetSortBy.key,
    sortDirection: SortDirection.asc,
  };
  const trimmed = search.trim().slice(0, REGISTER_SEARCH_MAX_LENGTH).trim();
  if (trimmed) params.search = trimmed;
  if (status) params.status = status;
  return params;
}

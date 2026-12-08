import { AssetResourceType, AssetSource, AssetStatus, type AssetListResponse } from "../schemas";

/**
 * True for a retired asset whose resource still exists: the inventory says
 * it is gone while its source still returns it, which a reviewer resolves.
 * Whether its source still returns it is the server's `missing` flag.
 */
export function isRetiredButSeen(
  asset: Pick<AssetListResponse, "source" | "status" | "lastSeenAt" | "missing">
): boolean {
  return (
    asset.status === AssetStatus.RETIRED &&
    asset.source !== AssetSource.MANUAL &&
    asset.lastSeenAt !== null &&
    !asset.missing
  );
}

type ProviderAsset = Pick<
  AssetListResponse,
  "source" | "resourceType" | "resourceName" | "resourceGroup" | "subscriptionId"
>;

/** A GitHub organization, or an organization and repository joined by a slash. */
const GITHUB_PATH = /^[A-Za-z0-9._-]+(\/[A-Za-z0-9._-]+)?$/;
/** An Azure resource id, as discovery stores it. */
const AZURE_RESOURCE_ID = /^\/subscriptions\/[^\s?#]+$/;

/**
 * Where a find lives in its provider: the resource group or subscription of
 * an Azure resource, the organization of a GitHub repository.
 */
export function assetProviderScope(asset: ProviderAsset): string | null {
  if (asset.source === AssetSource.AZURE) {
    return asset.resourceGroup ?? asset.subscriptionId;
  }
  if (asset.source === AssetSource.GITHUB && asset.resourceName) {
    if (asset.resourceType === AssetResourceType.GITHUB_ORGANIZATION) return asset.resourceName;
    const slash = asset.resourceName.indexOf("/");
    return slash > 0 ? asset.resourceName.slice(0, slash) : null;
  }
  return null;
}

/**
 * The page of a find in the Azure portal or on GitHub, built in the browser
 * from the stored id or name. Only a value of the expected shape becomes a
 * link, so stored text can never turn into another kind of URL.
 */
export function assetProviderUrl(
  asset: ProviderAsset & Pick<AssetListResponse, "externalId">
): string | null {
  if (asset.source === AssetSource.AZURE && asset.externalId) {
    return AZURE_RESOURCE_ID.test(asset.externalId)
      ? `https://portal.azure.com/#resource${asset.externalId}`
      : null;
  }
  if (asset.source === AssetSource.GITHUB && asset.resourceName) {
    return GITHUB_PATH.test(asset.resourceName) ? `https://github.com/${asset.resourceName}` : null;
  }
  return null;
}

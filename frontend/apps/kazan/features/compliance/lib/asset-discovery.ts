import {
  AssetResourceType,
  AssetSource,
  AssetStatus,
  type AssetListResponse,
  type DiscoverySourceResponse,
} from "../schemas";

/** When each discovery source last read everything it covers. */
export type LastSucceededBySource = ReadonlyMap<AssetSource, string>;

type SeenAsset = Pick<AssetListResponse, "source" | "lastSeenAt">;

/** The last complete read of each source that has had one. */
export function lastSucceededBySource(
  sources: readonly DiscoverySourceResponse[]
): LastSucceededBySource {
  const bySource = new Map<AssetSource, string>();
  for (const source of sources) {
    if (source.lastSucceededAt) bySource.set(source.source, source.lastSucceededAt);
  }
  return bySource;
}

/**
 * True for a find its source no longer returns: last seen before the last
 * run that read the whole source. A failed run moves neither time, so an
 * outage never makes a find look gone, and an asset added by hand is never
 * missing.
 */
export function isAssetMissing(asset: SeenAsset, lastSucceeded: LastSucceededBySource): boolean {
  if (asset.source === AssetSource.MANUAL || !asset.lastSeenAt) return false;
  const succeededAt = lastSucceeded.get(asset.source);
  if (!succeededAt) return false;
  return Date.parse(asset.lastSeenAt) < Date.parse(succeededAt);
}

/**
 * True for a retired asset whose resource still exists: the inventory says
 * it is gone while its source still returns it, which a reviewer resolves.
 */
export function isRetiredButSeen(
  asset: SeenAsset & Pick<AssetListResponse, "status">,
  lastSucceeded: LastSucceededBySource
): boolean {
  return (
    asset.status === AssetStatus.RETIRED &&
    asset.source !== AssetSource.MANUAL &&
    asset.lastSeenAt !== null &&
    !isAssetMissing(asset, lastSucceeded)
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

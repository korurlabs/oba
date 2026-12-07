import { AssetDiscoveryStatus, AssetSource, type AssetListResponse } from "../schemas";

/**
 * How an asset is named in titles and labels: its key, or its name while it
 * has none, as a discovered find before it is taken into scope.
 */
export function assetLabel(asset: Pick<AssetListResponse, "key" | "name">): string {
  return asset.key ?? asset.name;
}

/**
 * True for an asset of the inventory: one added by hand, or a discovered one
 * a reviewer took into scope. Only these may carry risks and controls; a
 * find that is new, part of another asset or ignored is refused as a link,
 * even when it kept the key of an earlier review.
 */
export function isInventoryAsset(
  asset: Pick<AssetListResponse, "source" | "discoveryStatus">
): boolean {
  return (
    asset.source === AssetSource.MANUAL || asset.discoveryStatus === AssetDiscoveryStatus.IN_SCOPE
  );
}

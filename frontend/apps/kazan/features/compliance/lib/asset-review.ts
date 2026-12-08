import {
  AssetDiscoveryStatus,
  AssetSource,
  type AssetListResponse,
  type AssetReviewFormInput,
  type AssetReviewFormValues,
  type AssetReviewRequest,
} from "../schemas";

type ReviewedAsset = Pick<
  AssetListResponse,
  "id" | "version" | "ownerRole" | "confidentiality" | "integrity" | "availability"
>;

/** True for an asset of the inventory, the only kind that can have parts. */
export function canHaveParts(
  asset: Pick<AssetListResponse, "source" | "discoveryStatus">
): boolean {
  return (
    asset.source === AssetSource.MANUAL || asset.discoveryStatus === AssetDiscoveryStatus.IN_SCOPE
  );
}

/** True for an asset discovery found; only these can be reviewed. */
export function isDiscoveredAsset(asset: Pick<AssetListResponse, "source">): boolean {
  return asset.source !== AssetSource.MANUAL;
}

/**
 * True when a selected asset lacks its owner role or a level. The server
 * takes such an asset into scope only when the review brings what it lacks,
 * while a review of assets that have them all may leave the fields empty.
 */
export function reviewLevelsRequired(assets: readonly ReviewedAsset[]): boolean {
  return assets.some(
    (asset) => !asset.ownerRole || !asset.confidentiality || !asset.integrity || !asset.availability
  );
}

/** The form a review of the given kind opens with. */
export function assetReviewFormDefaults(status: AssetDiscoveryStatus): AssetReviewFormInput {
  return {
    discoveryStatus: status,
    ownerRole: "",
    confidentiality: "",
    integrity: "",
    availability: "",
    partOfAssetId: "",
    reviewNote: "",
  };
}

/**
 * The review body: each selected asset with the version of the row it was
 * selected from, and only the fields the chosen status takes. Empty fields
 * go as null, which keeps what each asset already has.
 */
export function assetReviewFormToRequest(
  values: AssetReviewFormValues,
  assets: readonly ReviewedAsset[]
): AssetReviewRequest {
  const status = values.discoveryStatus;
  const inScope = status === AssetDiscoveryStatus.IN_SCOPE;
  const orNull = <T extends string>(value: T | ""): T | null => (value === "" ? null : value);
  return {
    assets: assets.map((asset) => ({ assetId: asset.id, version: asset.version })),
    discoveryStatus: status,
    ownerRole: inScope ? orNull(values.ownerRole) : null,
    confidentiality: inScope ? orNull(values.confidentiality) : null,
    integrity: inScope ? orNull(values.integrity) : null,
    availability: inScope ? orNull(values.availability) : null,
    partOfAssetId: status === AssetDiscoveryStatus.LINKED ? orNull(values.partOfAssetId) : null,
    reviewNote: status === AssetDiscoveryStatus.IGNORED ? orNull(values.reviewNote) : null,
  };
}

/**
 * The review that unlinks a part from its asset: back to new, based on the
 * version of the part as last read, so a change someone else made since is
 * refused instead of overwritten.
 */
export function unlinkPartRequest(
  part: Pick<AssetListResponse, "id" | "version">
): AssetReviewRequest {
  return {
    assets: [{ assetId: part.id, version: part.version }],
    discoveryStatus: AssetDiscoveryStatus.NEW,
    ownerRole: null,
    confidentiality: null,
    integrity: null,
    availability: null,
    partOfAssetId: null,
    reviewNote: null,
  };
}

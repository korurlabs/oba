import { isApiError } from "@oba/shared/api/axios";
import { ASSET_ERROR_CODES, EVIDENCE_ERROR_CODES, RISK_ERROR_CODES } from "../schemas";

export type AssetErrorKey = keyof typeof ASSET_ERROR_CODES;
export type RiskErrorKey = keyof typeof RISK_ERROR_CODES;
export type EvidenceErrorKey = keyof typeof EVIDENCE_ERROR_CODES;

/** The key of each code in `codes`, to look a refusal up by its code. */
function keyByCode<K extends string>(codes: Record<K, string>): ReadonlyMap<string, K> {
  return new Map((Object.entries(codes) as [K, string][]).map(([key, code]) => [code, key]));
}

const ASSET_KEY_BY_CODE = keyByCode(ASSET_ERROR_CODES);
const RISK_KEY_BY_CODE = keyByCode(RISK_ERROR_CODES);
const EVIDENCE_KEY_BY_CODE = keyByCode(EVIDENCE_ERROR_CODES);

function errorKeyOf<K extends string>(keys: ReadonlyMap<string, K>, error: unknown): K | null {
  if (!isApiError(error) || !error.code) return null;
  return keys.get(error.code) ?? null;
}

/*
 * The `errors` key of a refused write in the asset, risk or evidence
 * namespace, or null for any other failure, which the caller reports with
 * the server's own message.
 */

export function assetErrorKey(error: unknown): AssetErrorKey | null {
  return errorKeyOf(ASSET_KEY_BY_CODE, error);
}

export function riskErrorKey(error: unknown): RiskErrorKey | null {
  return errorKeyOf(RISK_KEY_BY_CODE, error);
}

export function evidenceErrorKey(error: unknown): EvidenceErrorKey | null {
  return errorKeyOf(EVIDENCE_KEY_BY_CODE, error);
}

/** True when the server answered that the endpoint is not built yet (501). */
export function isNotImplemented(error: unknown): boolean {
  return isApiError(error) && error.status === 501;
}

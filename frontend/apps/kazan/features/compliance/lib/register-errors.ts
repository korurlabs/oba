import { isApiError } from "@oba/shared/api/axios";
import { ASSET_ERROR_CODES, EVIDENCE_ERROR_CODES, RISK_ERROR_CODES } from "../schemas";

/** The key under which `codes` lists the error's code, or null for any other failure. */
function errorKeyOf<K extends string>(codes: Record<K, string>, error: unknown): K | null {
  if (!isApiError(error) || !error.code) return null;
  const entry = (Object.entries(codes) as [K, string][]).find(([, code]) => code === error.code);
  return entry ? entry[0] : null;
}

export type AssetErrorKey = keyof typeof ASSET_ERROR_CODES;
export type RiskErrorKey = keyof typeof RISK_ERROR_CODES;
export type EvidenceErrorKey = keyof typeof EVIDENCE_ERROR_CODES;

/*
 * The `errors` key of a refused write in the asset, risk or evidence
 * namespace, or null for any other failure, which the caller reports with
 * the server's own message.
 */

export function assetErrorKey(error: unknown): AssetErrorKey | null {
  return errorKeyOf(ASSET_ERROR_CODES, error);
}

export function riskErrorKey(error: unknown): RiskErrorKey | null {
  return errorKeyOf(RISK_ERROR_CODES, error);
}

export function evidenceErrorKey(error: unknown): EvidenceErrorKey | null {
  return errorKeyOf(EVIDENCE_ERROR_CODES, error);
}

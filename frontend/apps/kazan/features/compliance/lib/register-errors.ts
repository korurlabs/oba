import { isApiError } from "@oba/shared/api/axios";
import {
  ASSET_ERROR_CODES,
  EVIDENCE_ERROR_CODES,
  POLICY_ERROR_CODES,
  RISK_ERROR_CODES,
} from "../schemas";

export type AssetErrorKey = keyof typeof ASSET_ERROR_CODES;
export type RiskErrorKey = keyof typeof RISK_ERROR_CODES;
export type EvidenceErrorKey = keyof typeof EVIDENCE_ERROR_CODES;
export type PolicyErrorKey = keyof typeof POLICY_ERROR_CODES;

/** The key of each code in `codes`, to look a refusal up by its code. */
function keyByCode<K extends string>(codes: Record<K, string>): ReadonlyMap<string, K> {
  return new Map((Object.entries(codes) as [K, string][]).map(([key, code]) => [code, key]));
}

const ASSET_KEY_BY_CODE = keyByCode(ASSET_ERROR_CODES);
const RISK_KEY_BY_CODE = keyByCode(RISK_ERROR_CODES);
const EVIDENCE_KEY_BY_CODE = keyByCode(EVIDENCE_ERROR_CODES);
const POLICY_KEY_BY_CODE = keyByCode(POLICY_ERROR_CODES);

function errorKeyOf<K extends string>(keys: ReadonlyMap<string, K>, error: unknown): K | null {
  if (!isApiError(error) || !error.code) return null;
  return keys.get(error.code) ?? null;
}

/*
 * The `errors` key of a refused write in the asset, risk, evidence or policy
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

export function policyErrorKey(error: unknown): PolicyErrorKey | null {
  return errorKeyOf(POLICY_KEY_BY_CODE, error);
}

/**
 * The keys of the risks that hold an asset, from the refusal of its delete.
 * The server names them so the reader sees what to retire the asset for;
 * anything that is not a list of strings gives an empty list.
 */
export function assetDeleteRiskKeys(error: unknown): string[] {
  if (!isApiError(error)) return [];
  const riskKeys = error.errorValues.riskKeys;
  if (!Array.isArray(riskKeys)) return [];
  const keys: string[] = [];
  for (const key of riskKeys) {
    if (typeof key === "string" && key !== "") keys.push(key);
  }
  return keys;
}

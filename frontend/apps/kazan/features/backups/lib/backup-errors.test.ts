import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import { BACKUP_ERROR_CODES } from "../schemas";
import { backupErrorKey, backupErrorKeyOfCode, isBackupSourceNotFound } from "./backup-errors";

const refused = (code: string | undefined, status = 409) =>
  new ApiError("refused", { status, code });

describe("backupErrorKey", () => {
  test("maps the add dialog's refusals to their keys", () => {
    expect(backupErrorKey(refused("BKP_STA_003"))).toBe("duplicate");
    expect(backupErrorKey(refused("BKP_STA_001"))).toBe("connectionNotConnected");
    expect(backupErrorKey(refused("AZR_STA_001"))).toBe("connectionNotConnected");
    expect(backupErrorKey(refused("BKP_STA_002"))).toBe("subscriptionNotListed");
    expect(backupErrorKey(refused("BKP_VAL_001", 422))).toBe("invalidResourceId");
    expect(backupErrorKey(refused("AZR_VAL_003", 422))).toBe("invalidResourceId");
    expect(backupErrorKey(refused("BKP_NOT_001", 404))).toBe("sourceNotFound");
    expect(backupErrorKey(refused("ORG_SEC_003", 403))).toBe("notAllowed");
  });

  test("is null for an unknown code, a missing code and an error that is not an ApiError", () => {
    expect(backupErrorKey(refused("APP_SEC_001"))).toBeNull();
    expect(backupErrorKey(refused(undefined))).toBeNull();
    expect(backupErrorKey(new Error("BKP_STA_003"))).toBeNull();
    expect(backupErrorKey(undefined)).toBeNull();
  });

  test("every key has a message in the locale file", () => {
    for (const key of Object.keys(BACKUP_ERROR_CODES)) {
      expect(en.backupRuns.errors).toHaveProperty(key);
    }
  });
});

describe("backupErrorKeyOfCode", () => {
  test("reads a source's last error code", () => {
    expect(backupErrorKeyOfCode("AZR_UPS_006")).toBe("azureRefused");
    expect(backupErrorKeyOfCode("SOMETHING_ELSE")).toBeNull();
    expect(backupErrorKeyOfCode(null)).toBeNull();
  });
});

describe("isBackupSourceNotFound", () => {
  test("is true only for BKP_NOT_001", () => {
    expect(isBackupSourceNotFound(refused("BKP_NOT_001", 404))).toBe(true);
    expect(isBackupSourceNotFound(refused("AZR_NOT_001", 404))).toBe(false);
  });
});

import { describe, expect, test } from "bun:test";
import { ApiError } from "@oba/shared/api/axios";
import en from "@/locales/en.json";
import { BACKUP_ERROR_CODES } from "../schemas";
import { backupErrorKey, backupErrorKeyOfCode, isBackupSourceNotFound } from "./backup-errors";

const refused = (code: string | undefined, status = 409) =>
  new ApiError("refused", { status, code });

describe("backupErrorKey", () => {
  test("maps the add dialog's refusals to their keys", () => {
    expect(backupErrorKey(refused("KAZ_STA_024"))).toBe("duplicate");
    expect(backupErrorKey(refused("KAZ_STA_025"))).toBe("nameDuplicate");
    expect(backupErrorKey(refused("AZR_STA_001"))).toBe("connectionNotConnected");
    expect(backupErrorKey(refused("AZR_NOT_001", 404))).toBe("connectionNotFound");
    expect(backupErrorKey(refused("AZR_STA_006"))).toBe("subscriptionNotListed");
    expect(backupErrorKey(refused("AZR_VAL_002", 422))).toBe("invalidResourceId");
    expect(backupErrorKey(refused("AZR_VAL_003", 422))).toBe("invalidResourceId");
    expect(backupErrorKey(refused("AZR_NOT_003", 404))).toBe("serverNotFound");
    expect(backupErrorKey(refused("KAZ_NOT_023", 404))).toBe("sourceNotFound");
    expect(backupErrorKey(refused("ORG_SEC_003", 403))).toBe("notAllowed");
  });

  test("maps the vault refusals and the evidence refusal to their keys", () => {
    expect(backupErrorKey(refused("AZR_VAL_004", 422))).toBe("notBackupVault");
    expect(backupErrorKey(refused("AZR_NOT_004", 404))).toBe("vaultNotFound");
    expect(backupErrorKey(refused("KAZ_NOT_031", 404))).toBe("vaultNoLongerFollowed");
    expect(backupErrorKey(refused("KAZ_STA_036"))).toBe("runNotCompleted");
  });

  test("is null for an unknown code, a missing code and an error that is not an ApiError", () => {
    expect(backupErrorKey(refused("APP_SEC_001"))).toBeNull();
    expect(backupErrorKey(refused(undefined))).toBeNull();
    expect(backupErrorKey(refused("BKP_STA_003"))).toBeNull();
    expect(backupErrorKey(new Error("KAZ_STA_024"))).toBeNull();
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
    expect(backupErrorKeyOfCode("AZR_NOT_005")).toBe("instanceNotFound");
    expect(backupErrorKeyOfCode("SOMETHING_ELSE")).toBeNull();
    expect(backupErrorKeyOfCode(null)).toBeNull();
  });

  test("reads the code of a last error that carries Entra's detail", () => {
    expect(backupErrorKeyOfCode("AZR_UPS_009:AADSTS700213")).toBe("tokenRefused");
    expect(backupErrorKeyOfCode("SOMETHING_ELSE:AADSTS700213")).toBeNull();
  });
});

describe("isBackupSourceNotFound", () => {
  test("is true only for KAZ_NOT_023", () => {
    expect(isBackupSourceNotFound(refused("KAZ_NOT_023", 404))).toBe(true);
    expect(isBackupSourceNotFound(refused("BKP_NOT_001", 404))).toBe(false);
    expect(isBackupSourceNotFound(refused("AZR_NOT_001", 404))).toBe(false);
  });
});

import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  AzureConnection,
  BackupRunListParams,
  BackupRunListResponse,
  BackupSourceDetailResponse,
  BackupSourceListParams,
  BackupSourceListResponse,
  BackupSourceRequest,
  BackupVaultCreateRequest,
  BackupVaultDetailResponse,
} from "../schemas";

/*
 * The client sends the session's default organization as `X-Organization-ID`
 * on every call, so none of these name it.
 */

/** The organization's backup sources, in the order asked for. Empty filters are left out. */
export async function listBackupSources(params: BackupSourceListParams) {
  const res = await api.get<ApiResponse<BackupSourceListResponse[]>>(API_ROUTES.backups.sources, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** One source with its connection, protection settings and containers. */
export async function getBackupSource(sourceId: string) {
  const res = await api.get<ApiResponse<BackupSourceDetailResponse>>(
    API_ROUTES.backups.source(sourceId)
  );
  return res.data;
}

/** Adds a PostgreSQL source; the server answers with the source after its first check. */
export async function createBackupSource(data: BackupSourceRequest) {
  const res = await api.post<ApiResponse<BackupSourceDetailResponse>>(
    API_ROUTES.backups.sources,
    data
  );
  return res.data;
}

/**
 * Follows an Azure Backup vault. The server adds one source per storage
 * account the vault backs up and answers with only the sources this call
 * added: 201 for a vault followed now, 200 for one already followed.
 */
export async function createBackupVault(data: BackupVaultCreateRequest) {
  const res = await api.post<ApiResponse<BackupVaultDetailResponse>>(
    API_ROUTES.backups.vaults,
    data
  );
  return res.data;
}

export async function deleteBackupSource(sourceId: string): Promise<void> {
  await api.delete(API_ROUTES.backups.source(sourceId));
}

/**
 * Checks a source against Azure now. The server answers 200 even when Azure
 * refused; the source then comes back FAILING with its `lastError`.
 */
export async function syncBackupSource(sourceId: string) {
  const res = await api.post<ApiResponse<BackupSourceDetailResponse>>(
    API_ROUTES.backups.sourceSync(sourceId)
  );
  return res.data;
}

/** One page of backup runs, in the order asked for. Empty filters are left out. */
export async function listBackupRuns(params: BackupRunListParams) {
  const res = await api.get<ApiResponse<BackupRunListResponse[]>>(API_ROUTES.backups.runs, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** The organization's Azure connections, for the add dialog; admins only. */
export async function listAzureConnections() {
  const res = await api.get<ApiResponse<AzureConnection[]>>(API_ROUTES.backups.azureConnections);
  return res.data;
}

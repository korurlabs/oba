import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import { filterEmptyValues } from "@/lib/filter-utils";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  AzureConnection,
  BackupRun,
  BackupRunListParams,
  BackupSource,
  BackupSourceListParams,
  BackupSourceRequest,
} from "../schemas";

/*
 * The client sends the session's default organization as `X-Organization-ID`
 * on every call, so none of these name it.
 */

/** The organization's backup sources, in the order asked for. Empty filters are left out. */
export async function listBackupSources(params: BackupSourceListParams) {
  const res = await api.get<ApiResponse<BackupSource[]>>(API_ROUTES.backups.sources, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** Adds a source; the server answers with the source after its first check. */
export async function createBackupSource(data: BackupSourceRequest) {
  const res = await api.post<ApiResponse<BackupSource>>(API_ROUTES.backups.sources, data);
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
  const res = await api.post<ApiResponse<BackupSource>>(API_ROUTES.backups.sourceSync(sourceId));
  return res.data;
}

/** One page of backup runs, in the order asked for. Empty filters are left out. */
export async function listBackupRuns(params: BackupRunListParams) {
  const res = await api.get<ApiResponse<BackupRun[]>>(API_ROUTES.backups.runs, {
    params: filterEmptyValues(params) ?? {},
  });
  return res.data;
}

/** The organization's Azure connections, for the add dialog; admins only. */
export async function listAzureConnections() {
  const res = await api.get<ApiResponse<AzureConnection[]>>(API_ROUTES.backups.azureConnections);
  return res.data;
}

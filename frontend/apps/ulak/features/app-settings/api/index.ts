import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  ComplianceSettings,
  ComplianceSettingsUpdateRequest,
  KazanSettings,
  KazanSettingsUpdateRequest,
} from "../schemas";

/**
 * The app settings endpoints name no organization in their path, so each call
 * sets the header itself: the viewed organization need not be the default one.
 */
function organizationHeader(organizationId: string) {
  return { headers: { "X-Organization-ID": organizationId } };
}

export async function getKazanSettings(organizationId: string) {
  const res = await api.get<ApiResponse<KazanSettings>>(
    API_ROUTES.kazanVulnerabilitySettings,
    organizationHeader(organizationId),
  );
  return res.data;
}

export async function updateKazanSettings(
  organizationId: string,
  data: KazanSettingsUpdateRequest,
) {
  const res = await api.put<ApiResponse<KazanSettings>>(
    API_ROUTES.kazanVulnerabilitySettings,
    data,
    organizationHeader(organizationId),
  );
  return res.data;
}

export async function getComplianceSettings(organizationId: string) {
  const res = await api.get<ApiResponse<ComplianceSettings>>(
    API_ROUTES.kazanComplianceSettings,
    organizationHeader(organizationId),
  );
  return res.data;
}

export async function updateComplianceSettings(
  organizationId: string,
  data: ComplianceSettingsUpdateRequest,
) {
  const res = await api.put<ApiResponse<ComplianceSettings>>(
    API_ROUTES.kazanComplianceSettings,
    data,
    organizationHeader(organizationId),
  );
  return res.data;
}

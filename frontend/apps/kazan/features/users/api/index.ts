import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type { OrganizationMemberRow, OrganizationUser } from "../schemas";

export async function listOrganizationUsers() {
  const res = await api.get<ApiResponse<OrganizationUser[]>>(
    API_ROUTES.users.list,
  );
  return res.data;
}

/** Every member of the organization, active and disabled. */
export async function listOrganizationMembers(organizationId: string) {
  const res = await api.get<ApiResponse<OrganizationMemberRow[]>>(
    API_ROUTES.organizationMembers.list(organizationId)
  );
  return res.data;
}

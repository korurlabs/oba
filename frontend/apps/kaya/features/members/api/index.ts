import { z } from "zod";

import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@/types/api";

import {
  appAccessResponseSchema,
  memberResponseSchema,
  type AppAccessResponse,
  type MemberResponse,
} from "../schemas";

/** Every member of the organization, disabled ones included, as the platform lists them. */
export async function listMembers(organizationId: string): Promise<ApiResponse<MemberResponse[]>> {
  const res = await api.get<ApiResponse<unknown>>(API_ROUTES.organizations.members(organizationId));
  return { ...res.data, data: z.array(memberResponseSchema).parse(res.data.data ?? []) };
}

/** The apps each ACTIVE member may open. The platform answers an OWNER or ADMIN only. */
export async function listAppAccess(
  organizationId: string
): Promise<ApiResponse<AppAccessResponse[]>> {
  const res = await api.get<ApiResponse<unknown>>(
    API_ROUTES.organizations.appAccess(organizationId)
  );
  return { ...res.data, data: z.array(appAccessResponseSchema).parse(res.data.data ?? []) };
}

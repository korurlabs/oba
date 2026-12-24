import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type { RelationListApiResponse, RelationQueryRequest, RelationSummary } from "../schemas";

/** One page of the organization's relations of every type, searched by name. */
export async function listRelations(params: RelationQueryRequest) {
  const res = await api.get<RelationListApiResponse>(API_ROUTES.relations.list, {
    params,
    paramsSerializer: { indexes: null },
  });
  return res.data;
}

/** One relation; a relation of another organization answers `OTK_NOT_001`. */
export async function getRelation(relationId: string) {
  const res = await api.get<ApiResponse<RelationSummary>>(API_ROUTES.relations.detail(relationId));
  return res.data;
}

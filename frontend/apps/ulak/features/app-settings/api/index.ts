import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type { KeySequencePrefix, KeySequencePrefixesUpdateRequest } from "../schemas";

export async function getKeyPrefixes(organizationId: string) {
  const res = await api.get<ApiResponse<KeySequencePrefix[]>>(
    API_ROUTES.organizationKeySequences.list(organizationId),
  );
  return res.data;
}

export async function updateKeyPrefixes(
  organizationId: string,
  data: KeySequencePrefixesUpdateRequest,
) {
  const res = await api.put<ApiResponse<KeySequencePrefix[]>>(
    API_ROUTES.organizationKeySequences.list(organizationId),
    data,
  );
  return res.data;
}

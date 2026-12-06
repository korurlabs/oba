import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@/types/api";

import type { PathMappingQueryRequest, ProviderComparisonResponse } from "../schemas";

/** Every source under `.agents/` and how it reaches each provider, with its file count in the named versions. */
export async function listProviderComparison(params: PathMappingQueryRequest) {
  const res = await api.get<ApiResponse<ProviderComparisonResponse[]>>(
    API_ROUTES.pathMappings.comparison,
    {
      params,
      // The server reads a repeated `versionId=` and not the `versionId[]=` form.
      paramsSerializer: { indexes: null },
    }
  );
  return res.data;
}

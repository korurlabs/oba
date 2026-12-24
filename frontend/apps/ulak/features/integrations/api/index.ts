import { api } from "@/lib/api/client";
import { API_ROUTES } from "@/lib/api-routes";
import type { ApiResponse } from "@oba/shared/schema";
import type {
  AppleConnection,
  AzureConnection,
  AzureConnectionRequest,
  CloudflareConnection,
  CloudflareConnectionRequest,
  CloudflareConnectionUpdate,
} from "../schemas";

/**
 * The Azure connection endpoints name no organization in their path, so each
 * call sets the header itself: the viewed organization need not be the default one.
 */
function organizationHeader(organizationId: string) {
  return { headers: { "X-Organization-ID": organizationId } };
}

export async function listAzureConnections(organizationId: string) {
  const res = await api.get<ApiResponse<AzureConnection[]>>(
    API_ROUTES.azureConnections.list,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function getAzureConnection(organizationId: string, connectionId: string) {
  const res = await api.get<ApiResponse<AzureConnection>>(
    API_ROUTES.azureConnections.detail(connectionId),
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function createAzureConnection(organizationId: string, data: AzureConnectionRequest) {
  const res = await api.post<ApiResponse<AzureConnection>>(
    API_ROUTES.azureConnections.list,
    data,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function updateAzureConnection(
  organizationId: string,
  connectionId: string,
  data: AzureConnectionRequest
) {
  const res = await api.put<ApiResponse<AzureConnection>>(
    API_ROUTES.azureConnections.detail(connectionId),
    data,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function deleteAzureConnection(
  organizationId: string,
  connectionId: string
): Promise<void> {
  await api.delete(
    API_ROUTES.azureConnections.detail(connectionId),
    organizationHeader(organizationId)
  );
}

/**
 * Checks the connection against Azure now. The answer is the stored result,
 * also when Azure refused: the status and `lastError` say how it went.
 */
export async function verifyAzureConnection(organizationId: string, connectionId: string) {
  const res = await api.post<ApiResponse<AzureConnection>>(
    API_ROUTES.azureConnections.verify(connectionId),
    undefined,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function listAppleConnections(organizationId: string) {
  const res = await api.get<ApiResponse<AppleConnection[]>>(
    API_ROUTES.appleConnections.list,
    organizationHeader(organizationId)
  );
  return res.data;
}

/** Creates the organization's one connection; the API takes no body and generates its keys. */
export async function createAppleConnection(organizationId: string) {
  const res = await api.post<ApiResponse<AppleConnection>>(
    API_ROUTES.appleConnections.list,
    undefined,
    organizationHeader(organizationId)
  );
  return res.data;
}

/**
 * The public certificate to upload in Apple Business, as PEM text. The API
 * answers the file itself, not the JSON envelope. The response type is left
 * at its default on purpose: the PEM is not JSON and arrives as text, while a
 * refusal still arrives as the parsed error envelope, so its code is readable.
 */
export async function getAbmCertificate(organizationId: string, connectionId: string) {
  const res = await api.get<string>(
    API_ROUTES.appleConnections.abmCertificate(connectionId),
    organizationHeader(organizationId)
  );
  return res.data;
}

/**
 * Uploads the server token (`.p7m`) as Apple Business downloaded it. The API
 * stores it only after Apple accepted it, and answers the updated connection.
 */
export async function uploadAbmToken(organizationId: string, connectionId: string, file: File) {
  const formData = new FormData();
  formData.append("file", file);
  const res = await api.put<ApiResponse<AppleConnection>>(
    API_ROUTES.appleConnections.abmToken(connectionId),
    formData,
    {
      headers: { "X-Organization-ID": organizationId, "Content-Type": "multipart/form-data" },
    }
  );
  return res.data;
}

/**
 * A new push certificate request, the base64 text to upload at
 * identity.apple.com. Each call makes a new pending push key, so it is a POST
 * with no body. As with the Apple Business certificate, the response type
 * stays at its default: the text is not JSON, while a refusal arrives as the
 * parsed error envelope.
 */
export async function createApnsRequest(organizationId: string, connectionId: string) {
  const res = await api.post<string>(
    API_ROUTES.appleConnections.apnsRequest(connectionId),
    undefined,
    organizationHeader(organizationId)
  );
  return res.data;
}

/**
 * Uploads the push certificate (PEM) Apple issued for the pending request.
 * The API keeps the active certificate unless this one matches the pending
 * key and the connection's topic, and answers the updated connection.
 */
export async function uploadApnsCertificate(
  organizationId: string,
  connectionId: string,
  file: File
) {
  const formData = new FormData();
  formData.append("file", file);
  const res = await api.put<ApiResponse<AppleConnection>>(
    API_ROUTES.appleConnections.apnsCertificate(connectionId),
    formData,
    {
      headers: { "X-Organization-ID": organizationId, "Content-Type": "multipart/form-data" },
    }
  );
  return res.data;
}

/** Deletes the connection with its keys; refused with `APL_STA_002` while a Mac is enrolled. */
export async function deleteAppleConnection(
  organizationId: string,
  connectionId: string
): Promise<void> {
  await api.delete(
    API_ROUTES.appleConnections.detail(connectionId),
    organizationHeader(organizationId)
  );
}

export async function listCloudflareConnections(organizationId: string) {
  const res = await api.get<ApiResponse<CloudflareConnection[]>>(
    API_ROUTES.cloudflareConnections.list,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function createCloudflareConnection(
  organizationId: string,
  data: CloudflareConnectionRequest
) {
  const res = await api.post<ApiResponse<CloudflareConnection>>(
    API_ROUTES.cloudflareConnections.list,
    data,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function updateCloudflareConnection(
  organizationId: string,
  connectionId: string,
  data: CloudflareConnectionUpdate
) {
  const res = await api.put<ApiResponse<CloudflareConnection>>(
    API_ROUTES.cloudflareConnections.detail(connectionId),
    data,
    organizationHeader(organizationId)
  );
  return res.data;
}

export async function deleteCloudflareConnection(
  organizationId: string,
  connectionId: string
): Promise<void> {
  await api.delete(
    API_ROUTES.cloudflareConnections.detail(connectionId),
    organizationHeader(organizationId)
  );
}

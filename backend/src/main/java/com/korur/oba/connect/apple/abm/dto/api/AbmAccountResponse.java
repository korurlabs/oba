package com.korur.oba.connect.apple.abm.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Apple's answer to GET /account: the MDM server the token belongs to and its organization.
 *
 * @param serverName the MDM server's name in Apple Business
 * @param serverUuid the MDM server's identifier
 * @param orgName    the organization's name
 * @param orgId      the organization's identifier
 * @param orgEmail   the organization's contact email
 * @param adminId    the Apple Account of the administrator who made the token
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AbmAccountResponse(@JsonProperty("server_name") String serverName,
                                 @JsonProperty("server_uuid") String serverUuid,
                                 @JsonProperty("org_name") String orgName,
                                 @JsonProperty("org_id") String orgId,
                                 @JsonProperty("org_email") String orgEmail,
                                 @JsonProperty("admin_id") String adminId) {
}

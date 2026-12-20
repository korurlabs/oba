package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;

/**
 * Purpose:
 * Builds the responses of an organization's Apple connection.
 *
 * Bigger picture:
 * The response carries the state and the expiry dates of the credentials, never a private key, a
 * certificate body or the server token, so no field of the entity that holds key material is read here.
 * Called only inside a transaction of the Apple connection services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class AppleConnectionMapper {

    /**
     * Purpose:
     * Maps one connection to its response.
     *
     * @param connection the connection
     * @return the response
     */
    public AppleConnectionResponse toResponse(AppleConnection connection) {
        // A push request is waiting for its certificate while its key is held apart from the working one.
        boolean apnsRenewalPending = connection.getApnsPendingKeyEncrypted() != null;

        return AppleConnectionResponse.builder()
                .id(connection.getId())
                .status(connection.getStatus())
                .lastError(connection.getLastError())
                .lastVerifiedAt(connection.getLastVerifiedAt())
                .deviceCaNotAfter(connection.getDeviceCaNotAfter())
                .profileSigningNotAfter(connection.getProfileSigningNotAfter())
                .filevaultEscrowNotAfter(connection.getFilevaultEscrowNotAfter())
                .abmCertificateNotAfter(connection.getAbmNotAfter())
                .abmTokenNotAfter(connection.getAbmTokenNotAfter())
                .apnsCertificateNotAfter(connection.getApnsCertificateNotAfter())
                .apnsTopic(connection.getApnsTopic())
                .apnsRenewalPending(apnsRenewalPending)
                .createdAt(connection.getCreatedAt())
                .updatedAt(connection.getUpdatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps the organization's connections to their responses, in the given order.
     *
     * @param connections the connections; an organization has at most one
     * @return one response per connection
     */
    public List<AppleConnectionResponse> toListResponses(List<AppleConnection> connections) {
        // One response per connection, in the given order
        return buildResponses(connections);
    }

    private List<AppleConnectionResponse> buildResponses(List<AppleConnection> connections) {
        List<AppleConnectionResponse> responses = new ArrayList<>();
        for (AppleConnection connection : connections) {
            responses.add(toResponse(connection));
        }
        return responses;
    }

}

package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * The body of the answer to the declaration-items endpoint of a DeclarativeManagement check-in, in Apple's
 * DeclarationItemsResponse shape.
 *
 * Bigger picture:
 * The Mac compares each listed server token with the one it holds and fetches only the declarations that
 * changed; one it no longer finds in the lists it removes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 * @param declarations      the declarations, one list per class
 * @param declarationsToken the same token the tokens endpoint answers with
 */
@Builder
public record DeviceDeclarationItemsResponse(@JsonProperty("Declarations") Declarations declarations,
        @JsonProperty("DeclarationsToken") String declarationsToken) {

    /**
     * Purpose:
     * Apple's ManifestDeclarationItems dictionary: one list per declaration class, each possibly empty.
     *
     * @param activations    declarations whose type is an activation
     * @param assets         declarations whose type is an asset
     * @param configurations declarations whose type is a configuration
     * @param management     declarations whose type is a management declaration
     */
    @Builder
    public record Declarations(@JsonProperty("Activations") List<Item> activations,
            @JsonProperty("Assets") List<Item> assets,
            @JsonProperty("Configurations") List<Item> configurations,
            @JsonProperty("Management") List<Item> management) {
    }

    /**
     * Purpose:
     * Apple's ManifestDeclaration dictionary: one declaration by identifier and server token.
     *
     * @param identifier  the declaration's Identifier
     * @param serverToken the declaration's current server token
     */
    @Builder
    public record Item(@JsonProperty("Identifier") String identifier,
            @JsonProperty("ServerToken") String serverToken) {
    }
}

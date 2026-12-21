package com.korur.oba.shrine.device.dto.response;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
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
 */
@Builder
public record DeviceDeclarationItemsResponse(
        @Schema(description = "The declarations, one list per class")
        @JsonProperty("Declarations") Declarations declarations,
        @Schema(description = "The same token the tokens endpoint answers with")
        @JsonProperty("DeclarationsToken") String declarationsToken) {

    /**
     * Purpose:
     * Apple's ManifestDeclarationItems dictionary: one list per declaration class, each possibly empty.
     */
    @Builder
    public record Declarations(
            @Schema(description = "Declarations whose type is an activation")
            @JsonProperty("Activations") List<Item> activations,
            @Schema(description = "Declarations whose type is an asset")
            @JsonProperty("Assets") List<Item> assets,
            @Schema(description = "Declarations whose type is a configuration")
            @JsonProperty("Configurations") List<Item> configurations,
            @Schema(description = "Declarations whose type is a management declaration")
            @JsonProperty("Management") List<Item> management) {
    }

    /**
     * Purpose:
     * Apple's ManifestDeclaration dictionary: one declaration by identifier and server token.
     */
    @Builder
    public record Item(
            @Schema(description = "The declaration's Identifier")
            @JsonProperty("Identifier") String identifier,
            @Schema(description = "The declaration's current server token")
            @JsonProperty("ServerToken") String serverToken) {
    }
}

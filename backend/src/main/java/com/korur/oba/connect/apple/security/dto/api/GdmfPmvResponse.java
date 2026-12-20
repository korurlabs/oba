package com.korur.oba.connect.apple.security.dto.api;

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

// 3. Java SDK
import java.util.List;

/**
 * The part of Apple's software update feed the import reads: the current release of each major
 * macOS version. Every other field is ignored.
 *
 * @param publicAssetSets the releases offered to every device, per platform
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record GdmfPmvResponse(@JsonProperty("PublicAssetSets") AssetSets publicAssetSets) {

    /**
     * @param macOS the current macOS releases
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AssetSets(@JsonProperty("macOS") List<Asset> macOS) {
    }

    /**
     * @param productVersion the version, such as 26.7.4
     * @param build          the build, such as 25G429
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Asset(@JsonProperty("ProductVersion") String productVersion, @JsonProperty("Build") String build) {
    }
}

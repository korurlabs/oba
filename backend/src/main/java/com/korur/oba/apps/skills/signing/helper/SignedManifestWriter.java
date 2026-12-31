package com.korur.oba.apps.skills.signing.helper;

// 1. Framework-level

// 2. Third-party
import tools.jackson.core.JacksonException;
import tools.jackson.core.json.JsonWriteFeature;
import tools.jackson.databind.MapperFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

// 3. Java SDK
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.apps.skills.signing.dto.embedded.SignedManifest;

/**
 * Writes the canonical form of a signed document: compact JSON, properties in the order the
 * records declare, absent values left out, UTF-8. A private mapper is used, so a change to the
 * application's Jackson settings can never change signed bytes. The same document always gives
 * the same bytes, which lets delivery rebuild the signed text from the stored release.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SignedManifestWriter {

    /**
     * Every feature that shapes the written bytes is set here, not left to the library default,
     * because a default that changes between Jackson versions would change signed bytes: properties
     * are never sorted alphabetically, nothing is indented and a forward slash is never escaped.
     */
    private static final ObjectMapper CANONICAL_MAPPER = JsonMapper.builder()
            .disable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
            .disable(SerializationFeature.INDENT_OUTPUT)
            .disable(JsonWriteFeature.ESCAPE_FORWARD_SLASHES)
            .build();

    private SignedManifestWriter() {
    }

    /**
     * The canonical text of a document.
     *
     * @param manifest the document
     * @return compact JSON
     * @throws InternalServerErrorException when the document cannot be written, which only a
     *         programming error causes
     */
    public static String toCanonicalJson(SignedManifest manifest) {
        try {
            return CANONICAL_MAPPER.writeValueAsString(manifest);
        } catch (JacksonException e) {
            throw new InternalServerErrorException(ExceptionInternalError.JSON_SERIALIZATION);
        }
    }

    /**
     * The creation time as signed: UTC, millisecond precision. The database keeps microseconds,
     * so the truncation makes the stored and the signed time the same instant.
     *
     * @param createdAt the release's creation time
     * @return for example 2026-10-23T09:15:02.123Z
     */
    public static String formatCreatedAt(Instant createdAt) {
        return DateTimeFormatter.ISO_INSTANT.format(createdAt.truncatedTo(ChronoUnit.MILLIS));
    }
}

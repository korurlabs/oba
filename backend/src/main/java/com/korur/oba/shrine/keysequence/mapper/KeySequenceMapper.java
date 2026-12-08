package com.korur.oba.shrine.keysequence.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.keysequence.dto.response.KeySequencePrefixResponse;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;

/**
 * Purpose:
 * Maps the prefix in force of one key kind to its {@link KeySequencePrefixResponse}.
 *
 * Bigger picture:
 * The prefix comes from {@link com.korur.oba.shrine.keysequence.service.KeySequenceQueryService#getPrefix}, which
 * already falls back to the kind's default, so the mapper takes the kind and the prefix, not the entity.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface KeySequenceMapper {

    /**
     * Purpose:
     * Maps a kind and the prefix in force for it to the response entry.
     *
     * Bigger picture:
     * Shapes each entry of the key prefix list that the settings screens and the CLI show.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param kind   the kind of item
     * @param prefix the prefix in force for new keys of the kind
     * @return the response entry
     */
    KeySequencePrefixResponse toPrefixResponse(KeySequenceKind kind, String prefix);
}

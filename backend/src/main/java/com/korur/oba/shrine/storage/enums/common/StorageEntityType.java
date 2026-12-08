package com.korur.oba.shrine.storage.enums.common;

// 2. Third-party
import lombok.AllArgsConstructor;
import lombok.Getter;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.access.enums.ResourceAccessType;

/**
 * Entity types that can have attached storage files.
 *
 * uniqueContentAcrossType says whether an upload is refused when the same
 * content is already attached to any entity of the type. Chat messages and
 * Kalkan pages keep their own copy per entity instead: a file is sent in chat
 * again as a matter of course, and a Kalkan page holds its own evidence, which
 * cannot be deleted and must not depend on another page of any organization.
 *
 * uniqueContentPerEntity says whether an upload is refused when the same
 * content is already attached to the same entity. A Kalkan page, a mail, a
 * relation, a campaign content and a compliance evidence item keep one copy of a file each: the same
 * file attached twice to one of them would only be sent or listed twice. Another entity of the type may
 * hold the same content.
 *
 * resourceAccessType names the {@link ResourceAccessType} whose access rules
 * guard the attachments of the type. Every current type has one; a type added
 * without one would have no rule that could tie its files to an organization,
 * so its attachments are refused.
 */
@AllArgsConstructor
public enum StorageEntityType {
    TICKET("TICKET", true, false, ResourceAccessType.TICKET),
    CHAT_MESSAGE("CHAT_MESSAGE", false, false, ResourceAccessType.CHAT_MESSAGE),
    KALKAN_PAGE("KALKAN_PAGE", false, true, ResourceAccessType.KALKAN_PAGE),
    MAIL("MAIL", false, true, ResourceAccessType.MAIL),
    RELATION("RELATION", false, true, ResourceAccessType.RELATION),
    CAMPAIGN_CONTENT("CAMPAIGN_CONTENT", false, true, ResourceAccessType.CAMPAIGN_CONTENT),

    // Files of a compliance evidence item, guarded by the evidence access rules of its organization.
    EVIDENCE("EVIDENCE", false, true, ResourceAccessType.EVIDENCE);

    @Getter
    private final String type;
    @Getter
    private final boolean uniqueContentAcrossType;
    @Getter
    private final boolean uniqueContentPerEntity;
    private final ResourceAccessType resourceAccessType;

    /**
     * The access type whose rules guard the attachments of this entity type.
     *
     * @return the access type, or empty when attachments of this type are not reachable through storage
     */
    public Optional<ResourceAccessType> findResourceAccessType() {
        return Optional.ofNullable(resourceAccessType);
    }
}

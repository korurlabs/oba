package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;

/**
 * Purpose:
 * Maps the key prefixes in force of an organization to its {@link ComplianceSettingResponse}.
 *
 * Bigger picture:
 * Used by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}, which read the prefixes from
 * the key sequences of the organization. The response names each prefix as the clients send it back on an update, and
 * never carries a counter, which only the server raises when it creates an item.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-08
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceSettingMapper {

    /**
     * Purpose:
     * Maps the five key prefixes in force of an organization to their {@link ComplianceSettingResponse}.
     *
     * Bigger picture:
     * Shapes the compliance settings screen and the CLI, where admins choose the key prefixes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-08
     * @param controlKeyPrefix the prefix of new control keys
     * @param riskKeyPrefix the prefix of new risk keys
     * @param assetKeyPrefix the prefix of new asset keys
     * @param evidenceKeyPrefix the prefix of new evidence keys
     * @param policyKeyPrefix the prefix of new policy keys
     * @return the response
     */
    ComplianceSettingResponse toResponse(String controlKeyPrefix, String riskKeyPrefix, String assetKeyPrefix,
            String evidenceKeyPrefix, String policyKeyPrefix);
}

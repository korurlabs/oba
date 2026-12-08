package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceSettingResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceSetting;

/**
 * Purpose:
 * Maps the {@link ComplianceSetting} of an organization to its
 * {@link ComplianceSettingResponse}.
 *
 * Bigger picture:
 * Used by {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingQueryServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceSettingServiceImpl}. The response names the prefix
 * controlKeyPrefix, the name the clients send back on an update, and never carries the
 * counter, which only the server raises when it creates a control.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceSettingMapper {

    /**
     * Purpose:
     * Maps the settings of an organization to their {@link ComplianceSettingResponse}.
     *
     * Bigger picture:
     * Shapes the compliance settings screen, where admins choose the control key prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param setting the settings row of the organization
     * @return the response
     */
    ComplianceSettingResponse toResponse(ComplianceSetting setting);
}

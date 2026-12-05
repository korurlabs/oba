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
 * Maps the compliance settings of an organization to their response DTO.
 *
 * The response names the prefix controlKeyPrefix, the name the clients send back
 * on an update, and never carries the counter.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface ComplianceSettingMapper {

    /**
     * Maps the settings of an organization to their response.
     */
    ComplianceSettingResponse toResponse(ComplianceSetting setting);
}

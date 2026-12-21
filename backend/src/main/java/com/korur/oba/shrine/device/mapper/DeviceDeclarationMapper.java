package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 3. Java SDK
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceDeclarationConstant;
import com.korur.oba.shrine.device.dto.DeviceSyncTokens;
import com.korur.oba.shrine.device.dto.response.DeviceDeclarationItemsResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDeclarationTokensResponse;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;

/**
 * Purpose:
 * Builds the answers of the declarative management endpoints from the stored declarations.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
public class DeviceDeclarationMapper {

    /**
     * Purpose:
     * Builds the answer to the tokens endpoint.
     *
     * Bigger picture:
     * The timestamp is written in whole seconds in UTC, the RFC 3339 form of Apple's examples.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param syncTokens the organization's sync tokens
     * @return the TokensResponse body
     */
    public DeviceDeclarationTokensResponse toTokensResponse(DeviceSyncTokens syncTokens) {
        String timestamp = syncTokens.timestamp().truncatedTo(ChronoUnit.SECONDS).toString();
        return new DeviceDeclarationTokensResponse(
                new DeviceDeclarationTokensResponse.SyncTokens(syncTokens.declarationsToken(), timestamp));
    }

    /**
     * Purpose:
     * Builds the answer to the declaration-items endpoint: every declaration in the list of its class.
     *
     * Bigger picture:
     * Each list is present even when empty, as Apple's schema requires all four.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param declarations      the organization's declarations
     * @param declarationsToken the declarations token of the same rows
     * @return the DeclarationItemsResponse body
     */
    public DeviceDeclarationItemsResponse toItemsResponse(List<DeviceDeclaration> declarations,
            String declarationsToken) {
        List<DeviceDeclarationItemsResponse.Item> activations = new ArrayList<>();
        List<DeviceDeclarationItemsResponse.Item> assets = new ArrayList<>();
        List<DeviceDeclarationItemsResponse.Item> configurations = new ArrayList<>();
        List<DeviceDeclarationItemsResponse.Item> management = new ArrayList<>();
        for (DeviceDeclaration declaration : declarations) {
            DeviceDeclarationItemsResponse.Item item = new DeviceDeclarationItemsResponse.Item(
                    declaration.getIdentifier(), declaration.getServerToken());
            String type = declaration.getType();
            // The table's type check admits only these four classes, so every row lands in one list.
            if (type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_ACTIVATION)) {
                activations.add(item);
            } else if (type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_ASSET)) {
                assets.add(item);
            } else if (type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_CONFIGURATION)) {
                configurations.add(item);
            } else if (type.startsWith(DeviceDeclarationConstant.TYPE_PREFIX_MANAGEMENT)) {
                management.add(item);
            }
        }
        return new DeviceDeclarationItemsResponse(
                new DeviceDeclarationItemsResponse.Declarations(activations, assets, configurations, management),
                declarationsToken);
    }
}

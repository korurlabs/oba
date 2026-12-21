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
        // Each declaration class has its own list; the table's type check admits only these four classes, so
        // every row lands in one list.
        List<DeviceDeclarationItemsResponse.Item> activations =
                selectItemsOfClass(declarations, DeviceDeclarationConstant.TYPE_PREFIX_ACTIVATION);
        List<DeviceDeclarationItemsResponse.Item> assets =
                selectItemsOfClass(declarations, DeviceDeclarationConstant.TYPE_PREFIX_ASSET);
        List<DeviceDeclarationItemsResponse.Item> configurations =
                selectItemsOfClass(declarations, DeviceDeclarationConstant.TYPE_PREFIX_CONFIGURATION);
        List<DeviceDeclarationItemsResponse.Item> management =
                selectItemsOfClass(declarations, DeviceDeclarationConstant.TYPE_PREFIX_MANAGEMENT);
        // Apple's schema requires all four lists, each present even when empty.
        return new DeviceDeclarationItemsResponse(
                new DeviceDeclarationItemsResponse.Declarations(activations, assets, configurations, management),
                declarationsToken);
    }

    /** The identifier and server token of every declaration whose type belongs to one class, in list order. */
    private List<DeviceDeclarationItemsResponse.Item> selectItemsOfClass(List<DeviceDeclaration> declarations,
            String typePrefix) {
        List<DeviceDeclarationItemsResponse.Item> items = new ArrayList<>();
        // Look at every declaration of the organization.
        for (DeviceDeclaration declaration : declarations) {
            // Keep a declaration whose type names this class.
            if (declaration.getType().startsWith(typePrefix)) {
                items.add(new DeviceDeclarationItemsResponse.Item(declaration.getIdentifier(),
                        declaration.getServerToken()));
            }
        }
        return items;
    }
}

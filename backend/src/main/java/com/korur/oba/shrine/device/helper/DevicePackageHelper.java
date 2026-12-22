package com.korur.oba.shrine.device.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import com.dd.plist.NSArray;
import com.dd.plist.NSDictionary;
import com.dd.plist.NSString;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.constant.DevicePackageConstant;
import com.korur.oba.shrine.device.entity.DevicePackage;

/**
 * Purpose:
 * Builds the app manifest of a device package, the dictionary a Mac reads to download and check the
 * package before it installs it.
 *
 * Bigger picture:
 * The manifest is built here once, when the package is saved, and stored with it. Every
 * InstallEnterpriseApplication sends the stored copy, so the row shows exactly what a Mac received even
 * after this builder changes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Component
public class DevicePackageHelper {

    /**
     * Purpose:
     * Builds the manifest of a package: one software-package asset with its HTTPS address and one SHA-256
     * over the whole file, and the app's bundle identifier, version, title and size.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param devicePackage the package, with its address, hash, size, bundle identifier and version set
     * @return the manifest dictionary
     */
    public NSDictionary buildManifest(DevicePackage devicePackage) {
        // The asset tells the Mac where to download the package and how to check it.
        NSDictionary asset = new NSDictionary();
        asset.put(DevicePackageConstant.MANIFEST_KEY_KIND, DevicePackageConstant.MANIFEST_KIND_SOFTWARE_PACKAGE);
        asset.put(DevicePackageConstant.MANIFEST_KEY_URL, devicePackage.getPackageUrl());
        // One hash covers the whole file, so the chunk size is the package size.
        asset.put(DevicePackageConstant.MANIFEST_KEY_SHA256_SIZE, devicePackage.getPackageSizeBytes());
        asset.put(DevicePackageConstant.MANIFEST_KEY_SHA256S,
                new NSArray(new NSString(devicePackage.getPackageSha256())));
        // The metadata names the app the package installs, so the Mac can tell whether it already has it.
        NSDictionary metadata = new NSDictionary();
        metadata.put(DevicePackageConstant.MANIFEST_KEY_BUNDLE_IDENTIFIER, devicePackage.getIdentifier());
        metadata.put(DevicePackageConstant.MANIFEST_KEY_BUNDLE_VERSION, devicePackage.getBundleVersion());
        metadata.put(DevicePackageConstant.MANIFEST_KEY_KIND, DevicePackageConstant.MANIFEST_KIND_SOFTWARE);
        metadata.put(DevicePackageConstant.MANIFEST_KEY_TITLE, devicePackage.getDisplayName());
        metadata.put(DevicePackageConstant.MANIFEST_KEY_SIZE_IN_BYTES, devicePackage.getPackageSizeBytes());
        // A manifest lists its packages as items; Ulak sends one package per command.
        NSDictionary item = new NSDictionary();
        item.put(DevicePackageConstant.MANIFEST_KEY_ASSETS, new NSArray(asset));
        item.put(DevicePackageConstant.MANIFEST_KEY_METADATA, metadata);
        NSDictionary manifest = new NSDictionary();
        manifest.put(DevicePackageConstant.MANIFEST_KEY_ITEMS, new NSArray(item));
        return manifest;
    }
}

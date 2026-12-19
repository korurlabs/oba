package com.korur.oba.shrine.document.constant.document;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Map;

// 4. Internal

/**
 * Names and values of the editor config that Oba signs for the Euro Office editor, the formats
 * that open in it, and the integration paths the editor server calls back on. The config keys are
 * the editor's own protocol names, so they never change with Oba's naming.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentEditorConstant {

    private DocumentEditorConstant() {
        // Private constructor to prevent instantiation
    }

    // -------------Formats-----------//

    // The editor's document type per file extension; only these formats open in the editor.
    public static final Map<String, String> DOCUMENT_TYPE_BY_FILE_TYPE = Map.of(
            "docx", "word",
            "xlsx", "cell");

    public static final String EXTENSION_SEPARATOR = ".";
    public static final String PATH_SEPARATOR = "/";

    // -------------Integration paths-----------//

    // Called by the editor server inside the cluster, never by a browser.
    public static final String INTEGRATION_PATH = "/documents/integrations/euro-office/";
    public static final String FILE_PATH_SUFFIX = "/file";
    public static final String CALLBACK_PATH_SUFFIX = "/callback";

    // -------------Editor languages-----------//

    public static final String LANGUAGE_ENGLISH = "en";
    public static final String LANGUAGE_DUTCH = "nl";
    public static final String LANGUAGE_TURKISH = "tr";

    // -------------Config keys-----------//

    public static final String KEY_DOCUMENT = "document";
    public static final String KEY_FILE_TYPE = "fileType";
    public static final String KEY_KEY = "key";
    public static final String KEY_TITLE = "title";
    public static final String KEY_URL = "url";
    public static final String KEY_PERMISSIONS = "permissions";
    public static final String KEY_EDIT = "edit";
    public static final String KEY_DOWNLOAD = "download";
    public static final String KEY_PRINT = "print";
    public static final String KEY_DOCUMENT_TYPE = "documentType";
    public static final String KEY_EDITOR_CONFIG = "editorConfig";
    public static final String KEY_MODE = "mode";
    public static final String KEY_LANG = "lang";
    public static final String KEY_CALLBACK_URL = "callbackUrl";
    public static final String KEY_USER = "user";
    public static final String KEY_ID = "id";
    public static final String KEY_NAME = "name";
    public static final String KEY_CUSTOMIZATION = "customization";
    public static final String KEY_FORCESAVE = "forcesave";
    public static final String KEY_AUTOSAVE = "autosave";
    public static final String KEY_TOKEN = "token";
}

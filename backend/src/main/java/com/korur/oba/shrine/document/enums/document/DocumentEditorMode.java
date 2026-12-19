package com.korur.oba.shrine.document.enums.document;

// 1. Framework-level

// 2. Third-party
import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.access.enums.ResourceAccessAction;

/**
 * Purpose:
 * How a document opens in the editor: EDIT to change it, VIEW to read it.
 *
 * Bigger picture:
 * Editing writes the document, so it needs WRITE on the library; viewing needs READ. The editor
 * protocol names the mode in lower case.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@Getter
@RequiredArgsConstructor
public enum DocumentEditorMode {
    EDIT(ResourceAccessAction.WRITE, true, "edit"),
    VIEW(ResourceAccessAction.READ, false, "view");

    private final ResourceAccessAction requiredAction;
    private final boolean editing;
    private final String editorValue;
}

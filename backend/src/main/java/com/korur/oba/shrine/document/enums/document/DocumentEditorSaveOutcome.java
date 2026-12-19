package com.korur.oba.shrine.document.enums.document;

// 1. Framework-level

// 2. Third-party
import lombok.Getter;
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.eurooffice.constant.EuroOfficeConstant;

/**
 * Purpose:
 * What became of a save callback of the editor, and the error number the editor server is answered with.
 *
 * Bigger picture:
 * SAVED: the edited file replaced the stored one. ACKNOWLEDGED: nothing to store, and retrying would not
 * change that. FAILED: the edited file could not be stored, so the editor server keeps the changes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 */
@Getter
@RequiredArgsConstructor
public enum DocumentEditorSaveOutcome {
    SAVED(EuroOfficeConstant.CALLBACK_ANSWER_HANDLED),
    ACKNOWLEDGED(EuroOfficeConstant.CALLBACK_ANSWER_HANDLED),
    FAILED(EuroOfficeConstant.CALLBACK_ANSWER_FAILED);

    private final int editorError;
}

package com.korur.oba.connect.notification.dto;


/**
 * One file sent with a mail through Microsoft Graph, as a fileAttachment.
 *
 * An attachment with a content id is an inline picture: Graph sends it with isInline set, and
 * the HTML body shows it through an img element whose src is "cid:" followed by that id. An
 * attachment without one is an ordinary file the contact can open or save.
 *
 * @param filename - Not Nullable - Name of the file
 * @param content - Not Nullable - byte array content of the attachment
 * @param contentType - Not nullable - Content type
 * @param contentId - Nullable - Content id an inline picture is referenced by; null for an ordinary attachment
 */
public record AttachmentEmail(
        String filename,
        byte[] content,
        String contentType,
        String contentId
) {}

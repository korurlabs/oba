package com.korur.oba.shrine.document.constant.common;

/**
 * Multipart part names, file extensions, the PDF header check and the file validation
 * messages shared by every file kept in the document domain: the HTML and PDF of a template
 * and, later, of a document. Both hold the same pair of files and go through the same
 * storage helper, so the rules live here once.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class DocumentFileConstant {

    private DocumentFileConstant() {
        // Private constructor to prevent instantiation
    }

    // -------------Files-----------//

    public static final String PART_HTML = "html";
    public static final String PART_PDF = "pdf";
    public static final String HTML_EXTENSION = ".html";
    public static final String PDF_EXTENSION = ".pdf";

    /**
     * First bytes of every PDF file, checked so a file merely labelled as a PDF is refused.
     */
    public static final String PDF_MAGIC = "%PDF-";

    // -------------Stored files-----------//

    public static final String PART_FILE = "file";
    public static final String FIELD_LIMIT_BYTES = "limitBytes";

    // The largest file of the document library being moved in, with headroom; the servlet multipart
    // limits in application.properties match it.
    public static final long FILE_MAX_BYTES = 250L * 1024 * 1024;
    // The file_name and title columns hold 255 characters.
    public static final int FILE_NAME_MAX_LENGTH = 255;
    public static final int FILE_TITLE_MAX_LENGTH = 255;
    // A longer extension is dropped from the blob name.
    public static final int BLOB_EXTENSION_MAX_LENGTH = 10;

    // -------------Validation messages-----------//

    public static final String HTML_FILE_MESSAGE = "The html part must be a non-empty text/html file";
    public static final String PDF_FILE_MESSAGE = "The pdf part must be a non-empty application/pdf file";
    public static final String FILE_REQUIRED_MESSAGE = "The file part must be a non-empty file";
    public static final String FILE_NAME_MESSAGE = "The file must have a name of at most 255 characters";
    public static final String FILE_TITLE_SIZE_MESSAGE = "Title can not be longer than 255 characters";
}

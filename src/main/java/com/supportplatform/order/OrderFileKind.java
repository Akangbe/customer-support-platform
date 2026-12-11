package com.supportplatform.order;

import java.util.Set;

/** The documents the NERD form asks for, and the file types each accepts. */
public enum OrderFileKind {
    PASSPORT_PHOTO("Passport photo (white background)", Kind.IMAGE),
    NIN_PICTURE("NIN picture", Kind.IMAGE),
    CERTIFICATION_PAGE("Signed certification page", Kind.PDF),
    PROJECT_PDF("Full project", Kind.PDF),
    CERTIFICATE_OR_RESULT("Certificate or statement of result", Kind.PDF);

    enum Kind { IMAGE, PDF }

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png", "image/webp", "image/heic");

    private final String label;
    private final Kind kind;

    OrderFileKind(String label, Kind kind) {
        this.label = label;
        this.kind = kind;
    }

    public String getLabel() {
        return label;
    }

    public boolean accepts(String contentType) {
        return kind == Kind.PDF ? "application/pdf".equals(contentType) : IMAGE_TYPES.contains(contentType);
    }

    public String wrongTypeMessage() {
        return kind == Kind.PDF ? "Upload a PDF" : "Upload a photo (JPG, PNG, WebP or HEIC)";
    }
}

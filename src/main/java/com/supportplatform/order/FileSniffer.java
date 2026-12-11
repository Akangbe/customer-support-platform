package com.supportplatform.order;

/**
 * Names a file's type from its first bytes, for the few types the public
 * form accepts. A renamed .exe claiming to be a PDF is refused here.
 */
final class FileSniffer {

    private FileSniffer() {
    }

    /** The content type, or {@code null} when the bytes are none of PDF, JPEG, PNG, WebP or HEIC. */
    static String contentType(byte[] b) {
        if (startsWith(b, 0, 0x25, 0x50, 0x44, 0x46, 0x2D)) {           // %PDF-
            return "application/pdf";
        }
        if (startsWith(b, 0, 0xFF, 0xD8, 0xFF)) {
            return "image/jpeg";
        }
        if (startsWith(b, 0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "image/png";
        }
        if (startsWith(b, 0, 'R', 'I', 'F', 'F') && startsWith(b, 8, 'W', 'E', 'B', 'P')) {
            return "image/webp";
        }
        if (startsWith(b, 4, 'f', 't', 'y', 'p') && b.length >= 12) {   // ISO media: HEIC photos from iPhones
            String brand = new String(b, 8, 4, java.nio.charset.StandardCharsets.US_ASCII);
            if (brand.equals("heic") || brand.equals("heix") || brand.equals("mif1") || brand.equals("msf1")) {
                return "image/heic";
            }
        }
        return null;
    }

    private static boolean startsWith(byte[] b, int offset, int... expected) {
        if (b == null || b.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((b[offset + i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}

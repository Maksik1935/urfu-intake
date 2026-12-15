package com.smi.intake.attachment.constants;

import java.util.Set;

/** Разрешённые форматы, расширения и сигнатуры вложений. */
public enum AttachmentType {

    PDF("application/pdf", Set.of("pdf")),
    JPEG("image/jpeg", Set.of("jpg", "jpeg")),
    PNG("image/png", Set.of("png"));

    private final String mediaType;
    private final Set<String> extensions;

    AttachmentType(String mediaType, Set<String> extensions) {
        this.mediaType = mediaType;
        this.extensions = extensions;
    }

    /** Возвращает MIME разрешённого формата. */
    public String getMediaType() {
        return mediaType;
    }

    /** Проверяет расширение без учёта регистра. */
    public boolean supportsExtension(String extension) {
        return extensions.contains(extension.toLowerCase());
    }

    /** Сверяет MIME из multipart с разрешённым форматом. */
    public boolean supportsContentType(String contentType) {
        return mediaType.equalsIgnoreCase(contentType);
    }

    /** Определяет формат по заголовку файла. При неизвестной сигнатуре возвращает null. */
    public static AttachmentType detect(byte[] bytes) {
        if (startsWith(bytes, "%PDF-".getBytes())) {
            return PDF;
        }

        if (startsWith(bytes, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) {
            return JPEG;
        }

        if (startsWith(bytes, new byte[] {
                (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
        })) {
            return PNG;
        }

        return null;
    }

    private static boolean startsWith(byte[] bytes, byte[] prefix) {
        if (bytes.length < prefix.length) {
            return false;
        }

        for (int i = 0; i < prefix.length; i++) {
            if (bytes[i] != prefix[i]) {
                return false;
            }
        }

        return true;
    }
}

package com.smi.intake.attachment.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/** Файлы в локальном каталоге вне HTTP-раздачи. */
@Component
public class LocalAttachmentStorage implements AttachmentStorage {

    private final Path root;

    /** Создаёт корневой каталог хранилища при запуске. */
    public LocalAttachmentStorage(@Value("${app.attachments.directory:./data/attachments}") String directory) {
        this.root = Path.of(directory).toAbsolutePath().normalize();

        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Создаёт файл по ключу без перезаписи. */
    @Override
    public void save(String key, byte[] content) {
        try {
            Files.write(resolve(key), content, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Читает байты файла по ключу. */
    @Override
    public byte[] load(String key) {
        try {
            return Files.readAllBytes(resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Удаляет файл, если он ещё существует. */
    @Override
    public void delete(String key) {
        try {
            Files.deleteIfExists(resolve(key));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private Path resolve(String key) {
        Path path = root.resolve(key).normalize();

        if (!path.getParent().equals(root)) {
            throw new IllegalArgumentException("Invalid storage key");
        }

        return path;
    }
}

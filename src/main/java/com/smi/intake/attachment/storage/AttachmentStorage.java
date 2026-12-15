package com.smi.intake.attachment.storage;

/** Хранилище содержимого по внутреннему ключу. */
public interface AttachmentStorage {

    /** Записывает файл под внутренним ключом. */
    void save(String key, byte[] content);

    /** Читает байты файла по ключу. */
    byte[] load(String key);

    /** Удаляет файл по ключу. Повторный вызов допустим. */
    void delete(String key);
}

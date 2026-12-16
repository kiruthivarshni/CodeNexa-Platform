package com.codenexa.storage;

import java.nio.file.Path;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class StorageProperties {

    private final Path root;

    public StorageProperties(@Value("${codenexa.storage.root}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    public Path getRoot() {
        return root;
    }
}
package com.codenexa.storage;

import java.nio.file.Path;

/** Where uploaded source code lives. Local disk today; could be swapped for cloud storage later. */
public interface StorageService {

    /** A temporary folder where an upload is unpacked and checked before it is accepted. */
    Path createStagingDir();

    /** Folder path of a version, relative to the storage root (this is what the database stores). */
    String relativeVersionPath(long userId, long projectId, int versionNumber);

    /** Moves a checked staging folder into its permanent place. Never overwrites an existing version. */
    void commitVersion(Path stagingDir, String relativePath);

    void deleteQuietly(Path stagingDir);

    void deleteVersionFolder(String relativePath);

    void deleteProjectFolder(long userId, long projectId);
}
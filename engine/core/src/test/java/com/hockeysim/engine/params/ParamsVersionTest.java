package com.hockeysim.engine.params;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ParamsVersionTest {

    @Test
    void sameFilesProduceTheSameHash(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("a.toml");
        Files.writeString(file, "x = 1");

        ParamsVersion first = ParamsVersion.compute("0.1.0", tempDir, List.of(file));
        ParamsVersion second = ParamsVersion.compute("0.1.0", tempDir, List.of(file));

        assertEquals(first.sha256Hash(), second.sha256Hash());
    }

    @Test
    void differentFileContentsProduceDifferentHashes(@TempDir Path tempDir) throws IOException {
        Path file = tempDir.resolve("a.toml");

        Files.writeString(file, "x = 1");
        ParamsVersion first = ParamsVersion.compute("0.1.0", tempDir, List.of(file));

        Files.writeString(file, "x = 2");
        ParamsVersion second = ParamsVersion.compute("0.1.0", tempDir, List.of(file));

        assertNotEquals(first.sha256Hash(), second.sha256Hash());
    }

    @Test
    void theHashDependsOnTheRelativePathNotTheAbsoluteOne(@TempDir Path tempDir) throws IOException {
        Path subDir = Files.createDirectory(tempDir.resolve("sub"));
        Path file = subDir.resolve("a.toml");
        Files.writeString(file, "x = 1");

        ParamsVersion fromThisRoot = ParamsVersion.compute("0.1.0", tempDir, List.of(file));

        Path copy = Files.writeString(tempDir.resolve("a.toml"), "x = 1");
        ParamsVersion fromDifferentRelativePath = ParamsVersion.compute("0.1.0", tempDir, List.of(copy));

        assertNotEquals(fromThisRoot.sha256Hash(), fromDifferentRelativePath.sha256Hash());
    }
}

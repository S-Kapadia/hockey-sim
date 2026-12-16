package com.hockeysim.engine.params;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

public record ParamsVersion(String version, String sha256Hash) {

    public static ParamsVersion compute(String version, Path paramsDir, List<Path> files) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (Path file : files.stream().sorted().toList()) {
                String relativePath = paramsDir.relativize(file).toString().replace('\\', '/');
                // A NUL separator on both sides of the content prevents two
                // different (path, content) pairs from hashing identically
                // just because their bytes happen to concatenate the same way
                // (e.g. path "ab" + content "c" vs. path "a" + content "bc"),
                // and also marks where one file's record ends and the next
                // file's path begins.
                digest.update(relativePath.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
                digest.update(Files.readAllBytes(file));
                digest.update((byte) 0);
            }
            return new ParamsVersion(version, HexFormat.of().formatHex(digest.digest()));
        } catch (IOException e) {
            throw new ParamsException("failed to hash params files: " + e.getMessage(), e);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}

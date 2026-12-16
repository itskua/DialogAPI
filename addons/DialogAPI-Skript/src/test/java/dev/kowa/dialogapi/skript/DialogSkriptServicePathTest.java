package dev.kowa.dialogapi.skript;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DialogSkriptServicePathTest {

    @Test
    void allowsRelativeFilesInsideScriptDirectory(@TempDir Path tmp) throws Exception {
        Path root = tmp.resolve("scripts");
        Path assets = root.resolve("assets");
        Files.createDirectories(assets);
        Path file = assets.resolve("bg.png");
        Files.writeString(file, "png");

        assertEquals(file.toAbsolutePath().normalize(), DialogSkriptService.resolveAssetPath(root, "assets/bg.png"));
        assertEquals(root.resolve("bg.png").toAbsolutePath().normalize(), DialogSkriptService.resolveAssetPath(root, "./bg.png"));
        assertEquals(file.toAbsolutePath().normalize(), DialogSkriptService.resolveAssetPath(root, file.toAbsolutePath().toString()));
    }

    @Test
    void rejectsTraversalAndAbsolutePathsOutsideRoot(@TempDir Path tmp) throws Exception {
        Path root = tmp.resolve("scripts");
        Files.createDirectories(root);
        Path outside = tmp.resolve("secret.txt");
        Files.writeString(outside, "secret");

        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "../secret.txt"));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "assets/../../secret.txt"));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, outside.toAbsolutePath().toString()));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "/etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, ""));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "   "));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, null));
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(null, "bg.png"));
    }

    @Test
    void rejectsDirectSymlinkFileEvenWhenTargetIsInsideRoot(@TempDir Path tmp) throws Exception {
        Path root = tmp.resolve("scripts");
        Files.createDirectories(root);
        Path target = root.resolve("real.png");
        Files.writeString(target, "png");
        Path link = root.resolve("link.png");
        Files.createSymbolicLink(link, target);

        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "link.png"));
    }

    @Test
    void rejectsSymlinkToOutsideFile(@TempDir Path tmp) throws Exception {
        Path root = tmp.resolve("scripts");
        Files.createDirectories(root);
        Path outside = tmp.resolve("secret.txt");
        Files.writeString(outside, "secret");
        Path link = root.resolve("secret-link.txt");
        Files.createSymbolicLink(link, outside);

        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "secret-link.txt"));
    }

    @Test
    void rejectsSymlinkedParentDirectory(@TempDir Path tmp) throws Exception {
        Path root = tmp.resolve("scripts");
        Files.createDirectories(root);
        Path outsideDir = tmp.resolve("outside");
        Files.createDirectories(outsideDir);
        Files.writeString(outsideDir.resolve("secret.png"), "secret");
        Path linkedDir = root.resolve("linked");
        Files.createSymbolicLink(linkedDir, outsideDir);

        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "linked/secret.png"));

        Path insideDir = root.resolve("inside");
        Files.createDirectories(insideDir);
        Files.writeString(insideDir.resolve("ok.png"), "png");
        Path linkedInside = root.resolve("linked-inside");
        Files.createSymbolicLink(linkedInside, insideDir);
        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(root, "linked-inside/ok.png"));
    }

    @Test
    void rejectsSymlinkedRootDirectory(@TempDir Path tmp) throws Exception {
        Path realRoot = tmp.resolve("real-scripts");
        Files.createDirectories(realRoot);
        Files.writeString(realRoot.resolve("bg.png"), "png");
        Path linkRoot = tmp.resolve("link-scripts");
        Files.createSymbolicLink(linkRoot, realRoot);

        assertThrows(IllegalArgumentException.class, () -> DialogSkriptService.resolveAssetPath(linkRoot, "bg.png"));
    }
}

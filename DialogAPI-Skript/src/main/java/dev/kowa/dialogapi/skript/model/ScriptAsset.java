package dev.kowa.dialogapi.skript.model;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.pack.PackIO;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Asset registration requested by a Skript script, applied on every DialogAPI pack build. */
public sealed interface ScriptAsset {

    String key();

    default void apply(DialogEngine.AssetRegistrar registrar) throws Exception {
        throw new UnsupportedOperationException();
    }

    static BufferedImage readImage(Path file) throws IOException {
        if (!Files.isRegularFile(file)) throw new IOException("Asset file not found: " + file);
        return PackIO.readPng(new ByteArrayInputStream(Files.readAllBytes(file)));
    }

    /** A single PNG: images up to 24x24 register as icons, larger images register as standalone sprites. */
    record Sprite(String id, Path file) implements ScriptAsset {
        @Override
        public String key() { return "sprite:" + id; }

        @Override
        public void apply(DialogEngine.AssetRegistrar registrar) throws Exception {
            BufferedImage img = readImage(file);
            if (img.getWidth() <= 24 && img.getHeight() <= 24) registrar.icon(id, img);
            else registrar.standalone(id, img);
        }
    }

    record IconSheet(Path file, int cellWidth, int cellHeight, List<String> ids) implements ScriptAsset {
        @Override
        public String key() { return "iconsheet:" + file + ":" + cellWidth + "x" + cellHeight + ":" + String.join(",", ids); }

        @Override
        public void apply(DialogEngine.AssetRegistrar registrar) throws Exception {
            registrar.atlas().registerIconSheet(readImage(file), cellWidth, cellHeight, ids.toArray(String[]::new));
        }
    }

    record AnimatedStrip(String prefix, Path file, int frameWidth, int frameHeight) implements ScriptAsset {
        @Override
        public String key() { return "strip:" + prefix + ":" + file; }

        @Override
        public void apply(DialogEngine.AssetRegistrar registrar) throws Exception {
            registrar.atlas().registerAnimatedStrip(prefix, readImage(file), frameWidth, frameHeight);
        }
    }

    record RawFile(String packPath, Path file) implements ScriptAsset {
        @Override
        public String key() { return "raw:" + packPath; }

        @Override
        public void apply(DialogEngine.AssetRegistrar registrar) throws Exception {
            if (!Files.isRegularFile(file)) throw new IOException("Asset file not found: " + file);
            registrar.rawFile(PackIO.validateZipPath(packPath), Files.readAllBytes(file));
        }
    }
}

package dev.kowa.dialogapi;

import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.host.HttpPackHost;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Live ephemeral-port HTTP RFC 9110 compliance & concurrent reader/writer atomicity property tests (PT-13).
 */
class HttpPackHostPropertiesTest {

    @Test
    void pt13_httpRfcSemanticsAndConcurrentReaderWriterAtomicity() throws Exception {
        ResourcePackBuilder.BuiltPack packA = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(),
            Map.of("assets/dialogapi/meta_a.json", "{\"v\":1}".getBytes(StandardCharsets.UTF_8)));
        ResourcePackBuilder.BuiltPack packB = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(),
            Map.of("assets/dialogapi/meta_b.json", "{\"v\":2,\"pad\":\"abcdef0123456789\"}".getBytes(StandardCharsets.UTF_8)));
        assertNotEquals(packA.sha1Hex(), packB.sha1Hex());

        HttpPackHost host = new HttpPackHost(null, true);
        assertFalse(host.matchesPackUuid(UUID.randomUUID()), "Unstarted host owns no pack UUID");

        host.startStandalone(packA, "127.0.0.1", 0);
        try {
            HttpClient client = HttpClient.newHttpClient();
            String base = "http://127.0.0.1:" + host.boundPort();
            URI immutableUri = URI.create(base + "/" + packA.sha1Hex() + ".zip");
            URI aliasUri = URI.create(base + "/dialogapi-pack.zip");
            String etagA = "\"" + packA.sha1Hex() + "\"";

            // 1. Immutable /<sha1>.zip -> 200, immutable Cache-Control, strong ETag
            var getImm = client.send(HttpRequest.newBuilder(immutableUri).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, getImm.statusCode());
            assertArrayEquals(packA.zipBytes(), getImm.body());
            assertEquals("application/zip", getImm.headers().firstValue("Content-Type").orElse(""));
            assertEquals("nosniff", getImm.headers().firstValue("X-Content-Type-Options").orElse(""));
            assertEquals("attachment; filename=\"" + packA.sha1Hex() + ".zip\"", getImm.headers().firstValue("Content-Disposition").orElse(""));
            assertEquals("public, max-age=31536000, immutable", getImm.headers().firstValue("Cache-Control").orElse(""));
            assertEquals(etagA, getImm.headers().firstValue("ETag").orElse(""));

            // 2. Mutable alias /dialogapi-pack.zip -> 200, no-cache (NEVER immutable!)
            var getAlias = client.send(HttpRequest.newBuilder(aliasUri).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, getAlias.statusCode());
            assertArrayEquals(packA.zipBytes(), getAlias.body());
            assertEquals("no-cache", getAlias.headers().firstValue("Cache-Control").orElse(""));
            assertEquals("nosniff", getAlias.headers().firstValue("X-Content-Type-Options").orElse(""));
            assertEquals("attachment; filename=\"dialogapi-pack.zip\"", getAlias.headers().firstValue("Content-Disposition").orElse(""));

            // 3. HEAD returns 200 + exact Content-Length + empty body
            var head = client.send(HttpRequest.newBuilder(immutableUri).method("HEAD", HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, head.statusCode());
            assertEquals(String.valueOf(packA.zipBytes().length), head.headers().firstValue("Content-Length").orElse(""));
            assertEquals(0, head.body().length);

            // 4. POST with matching If-None-Match MUST return 405 (method checked BEFORE If-None-Match!)
            var postWithEtag = client.send(HttpRequest.newBuilder(immutableUri)
                .header("If-None-Match", etagA)
                .POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding());
            assertEquals(405, postWithEtag.statusCode(), "POST must return 405 even when If-None-Match matches");
            assertEquals("GET, HEAD", postWithEtag.headers().firstValue("Allow").orElse(""));

            var putAlias = client.send(HttpRequest.newBuilder(aliasUri).PUT(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.discarding());
            assertEquals(405, putAlias.statusCode());
            assertEquals("GET, HEAD", putAlias.headers().firstValue("Allow").orElse(""));

            // 5. ETag variants: strong, weak W/, comma-separated list, wildcard *, mismatch
            for (String inm : List.of(etagA, "W/" + etagA, "\"other\", W/" + etagA + ", \"x\"", "*")) {
                var r304 = client.send(HttpRequest.newBuilder(immutableUri).header("If-None-Match", inm).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
                assertEquals(304, r304.statusCode(), "Expected 304 for If-None-Match=" + inm);
            }
            var mismatch = client.send(HttpRequest.newBuilder(immutableUri).header("If-None-Match", "\"000000\"").GET().build(),
                HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, mismatch.statusCode());
            assertFalse(HttpPackHost.matchesIfNoneMatch(List.of("\"x\",".repeat(70) + etagA), etagA), "If-None-Match must cap tag count");
            assertFalse(HttpPackHost.matchesIfNoneMatch(List.of(" ".repeat(5000) + etagA), etagA), "If-None-Match must cap header length");

            // 6. Path traversal & unknown paths return 404
            for (String badPath : List.of("/../dialogapi-pack.zip", "/%2e%2e/dialogapi-pack.zip", "/etc/passwd", "/missing.zip")) {
                var r404 = client.send(HttpRequest.newBuilder(URI.create(base + badPath)).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
                assertEquals(404, r404.statusCode(), "Expected 404 for path " + badPath);
            }

            // 7. UUID matching & hot-swap preserves bound port when bind/port unchanged
            int portBefore = host.boundPort();
            UUID expectedUuid = UUID.nameUUIDFromBytes(("dialogapi:" + packA.sha1Hex()).getBytes(StandardCharsets.UTF_8));
            assertTrue(host.matchesPackUuid(expectedUuid));
            assertFalse(host.matchesPackUuid(UUID.randomUUID()));
            host.startStandalone(packB, "127.0.0.1", portBefore);
            assertEquals(portBefore, host.boundPort(), "Hot-swap on unchanged bind/port must keep the live socket");

            // 8. Concurrent reader/writer atomicity hammer test (1,000 live requests): body SHA-1 MUST ALWAYS match ETag
            AtomicBoolean running = new AtomicBoolean(true);
            AtomicReference<Throwable> failure = new AtomicReference<>();
            int readerThreads = 8, requestsPerReader = 125;
            ExecutorService pool = Executors.newFixedThreadPool(readerThreads + 1);
            try {
                Future<?> writer = pool.submit(() -> {
                    int iter = 0;
                    while (running.get()) {
                        host.updatePack((iter++ & 1) == 0 ? packB : packA);
                        Thread.onSpinWait();
                    }
                });
                List<Future<?>> readers = new ArrayList<>();
                for (int r = 0; r < readerThreads; r++) {
                    readers.add(pool.submit(() -> {
                        for (int k = 0; k < requestsPerReader && failure.get() == null; k++) {
                            try {
                                var resp = client.send(HttpRequest.newBuilder(aliasUri).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
                                assertEquals(200, resp.statusCode());
                                byte[] body = resp.body();
                                String sha = PackIO.sha1Hex(PackIO.sha1Bytes(body));
                                String etag = resp.headers().firstValue("ETag").orElse("");
                                assertEquals("\"" + sha + "\"", etag, "Torn read: body SHA-1 != ETag header!");
                                assertTrue(Arrays.equals(body, packA.zipBytes()) || Arrays.equals(body, packB.zipBytes()),
                                    "Body must match either complete packA or complete packB");
                            } catch (Throwable t) {
                                failure.compareAndSet(null, t);
                            }
                        }
                    }));
                }
                for (Future<?> f : readers) f.get(30, TimeUnit.SECONDS);
                running.set(false);
                writer.get(5, TimeUnit.SECONDS);
            } finally {
                pool.shutdownNow();
            }
            if (failure.get() != null) fail("Concurrent atomicity test failed", failure.get());
        } finally {
            host.stop();
        }
    }
}

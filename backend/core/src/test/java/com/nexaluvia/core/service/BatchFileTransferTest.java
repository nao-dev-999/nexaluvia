package com.nexaluvia.core.service;

import static com.nexaluvia.core.service.BatchFileTransfer.Inbound.PRODUCT;
import static com.nexaluvia.core.service.BatchFileTransfer.Inbound.STOCK;
import static com.nexaluvia.core.service.BatchFileTransfer.Outbound.SALES;
import static com.nexaluvia.core.service.BatchFileTransfer.Outbound.SHIPPING;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.nexaluvia.core.service.BatchFileTransfer;
import com.nexaluvia.core.service.CsvImportStorage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.nexaluvia.core.client.FileStorage;
import com.nexaluvia.core.client.SftpFileClient;
import com.nexaluvia.core.service.BatchFileTransfer.OutboundSet;

class BatchFileTransferTest {
    private static final Instant NOW = Instant.parse("2026-12-29T15:01:02Z");
    private static final String PRODUCT_FILE = "product_20261230.csv";
    private static final String PRODUCT_REMOTE = "/out/product/" + PRODUCT_FILE;
    private static final String PRODUCT_MARKER = "/out/product/product_20261230.end";
    private static final String PRODUCT_KEY = "inbound/product/" + PRODUCT_FILE;
    private static final byte[] DATA = "code\nA\n".getBytes(StandardCharsets.UTF_8);

    @TempDir Path temp;
    private Memory storage;
    private Memory remote;
    private BatchFileTransfer transfer;
    private Path csv;
    private Path pdf;

    @BeforeEach
    void setup() throws IOException {
        storage = new Memory();
        remote = new Memory();
        transfer = new BatchFileTransfer(storage, remote);
        csv = Files.write(temp.resolve("fixture.csv"), DATA);
        pdf = Files.write(temp.resolve("fixture.pdf"), new byte[]{1, 2, 3});
    }

    @Test
    void receivesOnlyAfterEndMarkerAndPreservesOriginalBytes() throws Exception {
        remote.objects.put(PRODUCT_REMOTE, DATA);
        assertTrue(transfer.receive(PRODUCT, PRODUCT_FILE).isEmpty());
        assertFalse(storage.objects.containsKey(PRODUCT_KEY));
        remote.objects.put(PRODUCT_MARKER, new byte[0]);
        assertEquals(PRODUCT_KEY, transfer.receive(PRODUCT, PRODUCT_FILE).orElseThrow());
        assertArrayEquals(DATA, storage.objects.get(PRODUCT_KEY));
        assertEquals(1, remote.events.stream().filter(e -> e.equals("open:" + PRODUCT_REMOTE)).count());
    }

    @Test
    void reusesUnprocessedCopyAndDoesNotReimportArchivedCopy() throws Exception {
        storage.objects.put(PRODUCT_KEY, DATA);
        assertEquals(PRODUCT_KEY, transfer.receive(PRODUCT, PRODUCT_FILE).orElseThrow());
        assertTrue(remote.events.isEmpty());
        transfer.completeInbound(PRODUCT, PRODUCT_FILE);
        transfer.completeInbound(PRODUCT, PRODUCT_FILE);
        assertTrue(transfer.receive(PRODUCT, PRODUCT_FILE).isEmpty());
        assertArrayEquals(DATA, storage.objects.get("inbound/product/done/" + PRODUCT_FILE));
    }

    @Test
    void rejectsUnexpectedNamesBeforeExternalCalls() {
        assertThrows(IllegalArgumentException.class, () -> transfer.receive(PRODUCT, "../product_20261230.csv"));
        assertThrows(IllegalArgumentException.class, () -> transfer.receive(STOCK, PRODUCT_FILE));
        assertThrows(java.time.format.DateTimeParseException.class,
                () -> transfer.receive(PRODUCT, "product_20260230.csv"));
        assertTrue(remote.events.isEmpty());
        assertTrue(storage.events.isEmpty());
    }

    @Test
    void stagesBothShippingFilesAndOnlyPublishesMarkerAfterBothRenames() throws Exception {
        var set = OutboundSet.at(SHIPPING, NOW);
        assertEquals("shipping_instruction_20261230000102.csv", set.csvName());
        assertEquals("delivery_note_20261230000102.pdf", set.names().get(1));
        transfer.stage(set, csv, pdf);
        assertEquals(2, storage.objects.size());
        assertTrue(remote.events.isEmpty());
        transfer.sendStaged(set);
        String csvName = set.csvName();
        String pdfName = set.names().get(1);
        assertEquals(List.of("put:/in/" + csvName + ".tmp", "put:/in/" + pdfName + ".tmp",
                "size:/in/" + csvName + ".tmp", "size:/in/" + pdfName + ".tmp",
                "rename:/in/" + csvName + ".tmp", "rename:/in/" + pdfName + ".tmp",
                "put:/in/" + set.markerName()), remote.events.stream()
                        .filter(e -> !e.startsWith("exists:")).toList());
        assertArrayEquals(DATA, remote.objects.get("/in/" + csvName));
        assertEquals(0, remote.objects.get("/in/" + set.markerName()).length);
        assertEquals(2, storage.objects.size());
        transfer.completeOutbound(set);
        transfer.completeOutbound(set);
        assertTrue(storage.objects.keySet().stream().allMatch(k -> k.contains("/sent/")));
    }

    @Test
    void lengthMismatchLeavesPendingAndNeverPublishesMarker() throws Exception {
        var set = OutboundSet.at(SHIPPING, NOW);
        transfer.stage(set, csv, pdf);
        remote.wrongSize = "/in/" + set.names().get(1) + ".tmp";
        assertThrows(IOException.class, () -> transfer.sendStaged(set));
        assertFalse(remote.objects.containsKey("/in/" + set.markerName()));
        assertFalse(remote.events.stream().anyMatch(e -> e.startsWith("rename:")));
        assertEquals(2, storage.objects.size());
    }

    @Test
    void deliveredMarkerInWarehouseDonePreventsAnyResend() throws Exception {
        var set = OutboundSet.at(SHIPPING, NOW);
        transfer.stage(set, csv, pdf);
        remote.objects.put("/in/done/" + set.markerName(), new byte[0]);
        transfer.sendStaged(set);
        assertTrue(remote.events.stream().allMatch(e -> e.startsWith("exists:")));
        assertEquals(2, storage.objects.size());
    }

    @Test
    void markerCheckFailureAbortsInsteadOfResending() throws Exception {
        var set = OutboundSet.at(SALES, NOW);
        transfer.stage(set, csv, null);
        remote.failExists = "/in/" + set.markerName();
        assertThrows(IOException.class, () -> transfer.sendStaged(set));
        assertFalse(remote.events.stream().anyMatch(e -> e.startsWith("put:")));
        assertTrue(storage.objects.containsKey(set.pendingPrefix() + set.csvName()));
    }

    @Test
    void markerDiscoveredAfterLostAcknowledgementPreventsResend() throws Exception {
        var set = OutboundSet.at(SALES, NOW);
        transfer.stage(set, csv, null);
        remote.failAfterPut = "/in/" + set.markerName();
        assertThrows(IOException.class, () -> transfer.sendStaged(set));
        assertTrue(remote.objects.containsKey("/in/" + set.markerName()));
        remote.failAfterPut = null;
        remote.events.clear();
        transfer.sendStaged(set);
        assertTrue(remote.events.stream().allMatch(e -> e.startsWith("exists:")));
        assertTrue(storage.objects.containsKey(set.pendingPrefix() + set.csvName()));
    }

    @Test
    void stagingFailureCleansNewCopiesAndExistingStageIsNotOverwritten() throws Exception {
        var set = OutboundSet.at(SHIPPING, NOW);
        storage.failAfterPut = set.pendingPrefix() + set.names().get(1);
        assertThrows(IOException.class, () -> transfer.stage(set, csv, pdf));
        assertTrue(storage.objects.isEmpty());
        storage.failAfterPut = null;
        transfer.stage(set, csv, pdf);
        assertThrows(IOException.class, () -> transfer.stage(set, csv, pdf));
        assertEquals(2, storage.objects.size());
    }

    @Test
    void salesRequiresOnlyCsvAndPreservesPendingUntilCommit() throws Exception {
        var set = OutboundSet.at(SALES, NOW);
        assertThrows(IllegalArgumentException.class, () -> transfer.stage(set, csv, pdf));
        transfer.stage(set, csv, null);
        transfer.sendStaged(set);
        assertEquals(1, storage.objects.size());
        assertTrue(storage.objects.containsKey(set.pendingPrefix() + set.csvName()));
        assertEquals(2, remote.objects.size());
        transfer.completeOutbound(set);
        assertTrue(storage.objects.containsKey("outbound/sales/sent/" + set.csvName()));
    }

    @Test
    void importStorageGeneratesSeparateKeysAndPreservesBytes() throws Exception {
        var imports = new CsvImportStorage(storage);
        String a = imports.saveOriginal(CsvImportStorage.Kind.PRODUCTS, csv, NOW);
        String b = imports.saveOriginal(CsvImportStorage.Kind.PRICES, csv, NOW);
        String c = imports.saveOriginal(CsvImportStorage.Kind.PRODUCTS, csv, NOW);
        assertTrue(a.matches("import/products/20261230000102_[0-9a-f]{32}\\.csv"));
        assertTrue(b.startsWith("import/prices/"));
        assertNotEquals(a, c);
        assertArrayEquals(DATA, storage.objects.get(a));
        assertArrayEquals(DATA, storage.objects.get(b));
    }

    private static final class Memory implements FileStorage, SftpFileClient {
        final Map<String, byte[]> objects = new HashMap<>();
        final List<String> events = new ArrayList<>();
        String wrongSize;
        String failExists;
        String failAfterPut;

        @Override
        public boolean exists(String key) throws IOException {
            events.add("exists:" + key);
            if (key.equals(failExists)) throw new IOException("Fixture exists failure");
            return objects.containsKey(key);
        }

        @Override
        public long size(String key) throws IOException {
            events.add("size:" + key);
            if (!objects.containsKey(key)) throw new IOException("Fixture missing object");
            return objects.get(key).length + (key.equals(wrongSize) ? 1 : 0);
        }

        @Override
        public InputStream open(String key) throws IOException {
            events.add("open:" + key);
            if (!objects.containsKey(key)) throw new IOException("Fixture missing object");
            return new ByteArrayInputStream(objects.get(key));
        }

        @Override
        public void put(String key, InputStream content, long length) throws IOException {
            events.add("put:" + key);
            var bytes = content.readAllBytes();
            assertEquals(length, bytes.length);
            objects.put(key, bytes);
            if (key.equals(failAfterPut)) throw new IOException("Fixture lost acknowledgement");
        }

        @Override
        public List<String> list(String prefix) {
            return objects.keySet().stream().filter(k -> k.startsWith(prefix)).sorted().toList();
        }

        @Override
        public void delete(String key) {
            events.add("delete:" + key);
            objects.remove(key);
        }

        @Override
        public void move(String source, String destination) throws IOException {
            var content = objects.remove(source);
            if (content == null) throw new IOException("Fixture missing source");
            objects.put(destination, content);
        }

        @Override
        public void rename(String source, String destination) throws IOException {
            events.add("rename:" + source);
            move(source, destination);
        }
    }
}

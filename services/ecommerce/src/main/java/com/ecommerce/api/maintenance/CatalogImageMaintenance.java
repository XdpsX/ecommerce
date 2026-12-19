package com.ecommerce.api.maintenance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Offline inventory and CAS importer for Category/Brand public image snapshots. */
public final class CatalogImageMaintenance {
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
    private static final int BATCH_SIZE = 25;

    private CatalogImageMaintenance() {}

    public static void main(String[] args) throws Exception {
        Arguments arguments = Arguments.parse(args);
        Database database = Database.fromEnvironment();
        try (Connection connection = database.open()) {
            String fingerprint = fingerprint(connection);
            if (arguments.expectedTarget() != null
                    && !arguments.expectedTarget().equals(fingerprint)) {
                throw new IllegalStateException("Target fingerprint does not match the reviewed target.");
            }
            switch (arguments.operation()) {
                case "inventory" -> write(arguments.output(), inventory(connection, fingerprint));
                case "validate-import" -> validateImport(connection, fingerprint, arguments);
                case "import" -> importSnapshots(database, connection, fingerprint, arguments);
                case "verify" -> write(arguments.output(), verify(connection, fingerprint, arguments));
                default -> throw new IllegalArgumentException("Unsupported maintenance operation.");
            }
        }
    }

    private static Inventory inventory(Connection connection, String fingerprint) throws SQLException {
        List<Reference> rows = readReferences(connection);
        String inventoryHash = sha256(rows.stream()
                .map(row -> row.kind() + ":" + row.id() + ":" + row.assetId() + ":" + row.version() + ":"
                        + row.updatedBy() + ":" + row.snapshotFingerprint() + "\n")
                .sorted()
                .collect(java.util.stream.Collectors.joining()));
        return new Inventory(1, fingerprint, inventoryHash, rows);
    }

    private static void validateImport(Connection connection, String fingerprint, Arguments arguments)
            throws IOException, SQLException {
        requireReviewInputs(arguments);
        Inventory inventory = readInventory(arguments.inventoryManifest());
        if (!fingerprint.equals(arguments.expectedTarget())
                || !fingerprint.equals(inventory.targetFingerprint())
                || !inventory.inventoryHash().equals(arguments.expectedInventory())) {
            throw new IllegalStateException("Reviewed catalog inventory is stale or belongs to another target.");
        }
        requireRowsUnchangedOrImported(readReferences(connection), inventory, Map.of(), null);
        PublicDeliveryExport export = readExport(arguments.manifest());
        if (!export.targetFingerprint().equals(arguments.expectedMediaTarget())) {
            throw new IllegalStateException("Media export fingerprint does not match the reviewed Media target.");
        }
        Map<UUID, DeliveryMapping> mappings = validateExport(export);
        Set<UUID> referenced =
                inventory.rows().stream().map(Reference::assetId).collect(java.util.stream.Collectors.toSet());
        requireReferencesClassified(referenced, mappings);
        System.out.println("delivery import valid refs=" + inventory.rows().size() + " mappings=" + mappings.size()
                + " ecommerceFingerprint=" + fingerprint + " inventoryHash=" + inventory.inventoryHash());
    }

    private static void importSnapshots(Database database, Connection opened, String fingerprint, Arguments arguments)
            throws IOException, SQLException {
        if (!arguments.apply()
                || arguments.expectedTarget() == null
                || arguments.expectedInventory() == null
                || arguments.planHash() == null
                || arguments.actor() == null
                || arguments.inventoryManifest() == null
                || arguments.expectedMediaTarget() == null) {
            throw new IllegalArgumentException(
                    "Import requires -Apply, -ExpectedTarget, -ExpectedInventory, -PlanHash and -Actor.");
        }
        byte[] manifestBytes = Files.readAllBytes(arguments.manifest());
        if (!sha256(manifestBytes).equals(arguments.planHash())) {
            throw new IllegalStateException("Media export hash does not match the reviewed hash.");
        }
        Inventory baseline = readInventory(arguments.inventoryManifest());
        if (!fingerprint.equals(baseline.targetFingerprint())
                || !baseline.inventoryHash().equals(arguments.expectedInventory())) {
            throw new IllegalStateException("Reviewed catalog inventory is stale or belongs to another target.");
        }
        PublicDeliveryExport export = readExport(arguments.manifest());
        if (!export.targetFingerprint().equals(arguments.expectedMediaTarget())) {
            throw new IllegalStateException("Media export fingerprint does not match the reviewed Media target.");
        }
        Map<UUID, DeliveryMapping> mappings = validateExport(export);
        List<Reference> currentRows = readReferences(opened);
        requireRowsUnchangedOrImported(currentRows, baseline, mappings, arguments.actor());
        Set<UUID> referenced =
                baseline.rows().stream().map(Reference::assetId).collect(java.util.stream.Collectors.toSet());
        requireReferencesClassified(referenced, mappings);
        int applied = 0;
        List<Reference> rows = baseline.rows();
        for (int start = 0; start < rows.size(); start += BATCH_SIZE) {
            try (Connection connection = database.open()) {
                connection.setAutoCommit(false);
                try {
                    for (Reference row : rows.subList(start, Math.min(start + BATCH_SIZE, rows.size()))) {
                        DeliveryMapping mapping = mappings.get(row.assetId());
                        Reference current = currentReference(connection, row);
                        if (alreadyCurrent(current, mapping)) continue;
                        if (!sameBaseline(row, current)) {
                            throw new IllegalStateException("A catalog row changed after inventory; import stopped.");
                        }
                        String sql = row.kind().equals("CATEGORY")
                                ? "UPDATE categories SET image_url=?, image_thumbnail_url=?, image_preview_url=?, version=version+1, updated_at=?, updated_by=? WHERE id=? AND image_asset_id=? AND version=?"
                                : "UPDATE brands SET logo_url=?, logo_thumbnail_url=?, logo_preview_url=?, version=version+1, updated_at=?, updated_by=? WHERE id=? AND logo_asset_id=? AND version=?";
                        try (PreparedStatement statement = connection.prepareStatement(sql)) {
                            statement.setString(1, mapping.url());
                            statement.setString(2, mapping.thumbnailUrl());
                            statement.setString(3, mapping.previewUrl());
                            statement.setObject(4, java.sql.Timestamp.from(Instant.now()));
                            statement.setObject(5, arguments.actor());
                            statement.setObject(6, row.id());
                            statement.setObject(7, row.assetId());
                            statement.setLong(8, row.version());
                            if (statement.executeUpdate() != 1) {
                                throw new IllegalStateException(
                                        "A catalog row changed after inventory; import stopped.");
                            }
                            applied++;
                        }
                    }
                    connection.commit();
                } catch (RuntimeException | SQLException exception) {
                    connection.rollback();
                    throw exception;
                }
            }
        }
        System.out.println(
                "delivery snapshots imported=" + applied + " target=" + fingerprint + " actor=" + arguments.actor());
    }

    private static Receipt verify(Connection connection, String fingerprint, Arguments arguments)
            throws SQLException, IOException {
        List<Reference> rows = readReferences(connection);
        Map<UUID, DeliveryMapping> reviewedUnavailable = Map.of();
        if (arguments.manifest() != null) {
            PublicDeliveryExport export = readExport(arguments.manifest());
            if (arguments.expectedMediaTarget() == null
                    || !arguments.expectedMediaTarget().equals(export.targetFingerprint())) {
                throw new IllegalStateException("Media export fingerprint does not match the reviewed Media target.");
            }
            reviewedUnavailable = validateExport(export);
        }
        int verifiedUnavailable = requireSnapshotsOrVerifiedUnavailable(rows, reviewedUnavailable);
        String receipt = sha256(rows.stream()
                .map(row -> row.kind() + ":" + row.id() + ":" + row.assetId() + ":" + row.version() + ":"
                        + row.updatedBy() + ":" + row.snapshotFingerprint() + "\n")
                .sorted()
                .collect(java.util.stream.Collectors.joining()));
        return new Receipt(1, fingerprint, rows.size(), verifiedUnavailable, receipt, Instant.now());
    }

    static int requireSnapshotsOrVerifiedUnavailable(
            List<Reference> rows, Map<UUID, DeliveryMapping> reviewedUnavailable) {
        int unavailable = 0;
        for (Reference row : rows) {
            boolean complete = row.url() != null && row.thumbnailUrl() != null && row.previewUrl() != null;
            if (complete) continue;
            boolean empty = row.url() == null && row.thumbnailUrl() == null && row.previewUrl() == null;
            DeliveryMapping reviewed = reviewedUnavailable.get(row.assetId());
            if (empty
                    && reviewed != null
                    && Set.of("DELETED", "MISSING_VERIFIED").contains(reviewed.status())) {
                unavailable++;
                continue;
            }
            throw new IllegalStateException("Catalog delivery validation found an unclassified missing snapshot.");
        }
        return unavailable;
    }

    private static List<Reference> readReferences(Connection connection) throws SQLException {
        List<Reference> rows = new ArrayList<>();
        readTable(
                connection,
                rows,
                "CATEGORY",
                "categories",
                "image_asset_id",
                "image_url",
                "image_thumbnail_url",
                "image_preview_url");
        readTable(
                connection,
                rows,
                "BRAND",
                "brands",
                "logo_asset_id",
                "logo_url",
                "logo_thumbnail_url",
                "logo_preview_url");
        return rows;
    }

    private static void readTable(
            Connection connection,
            List<Reference> rows,
            String kind,
            String table,
            String assetColumn,
            String urlColumn,
            String thumbnailColumn,
            String previewColumn)
            throws SQLException {
        String sql = "SELECT id," + assetColumn + ",version," + urlColumn + "," + thumbnailColumn + "," + previewColumn
                + ",updated_by"
                + " FROM " + table + " WHERE " + assetColumn + " IS NOT NULL ORDER BY id";
        try (var statement = connection.createStatement();
                ResultSet result = statement.executeQuery(sql)) {
            while (result.next()) {
                UUID id = result.getObject(1, UUID.class);
                UUID assetId = result.getObject(2, UUID.class);
                long version = result.getLong(3);
                String url = result.getString(4);
                String thumbnail = result.getString(5);
                String preview = result.getString(6);
                UUID updatedBy = result.getObject(7, UUID.class);
                String rowFingerprint = sha256(kind + "|" + id + "|" + assetId + "|" + version + "|" + url + "|"
                        + thumbnail + "|" + preview + "|" + updatedBy);
                rows.add(new Reference(kind, id, assetId, version, updatedBy, url, thumbnail, preview, rowFingerprint));
            }
        }
    }

    private static boolean alreadyCurrent(Reference reference, DeliveryMapping mapping) {
        return java.util.Objects.equals(mapping.url(), reference.url())
                && java.util.Objects.equals(mapping.thumbnailUrl(), reference.thumbnailUrl())
                && java.util.Objects.equals(mapping.previewUrl(), reference.previewUrl());
    }

    private static Reference currentReference(Connection connection, Reference baseline) throws SQLException {
        List<Reference> current = new ArrayList<>();
        readTable(
                connection,
                current,
                baseline.kind(),
                baseline.kind().equals("CATEGORY") ? "categories" : "brands",
                baseline.kind().equals("CATEGORY") ? "image_asset_id" : "logo_asset_id",
                baseline.kind().equals("CATEGORY") ? "image_url" : "logo_url",
                baseline.kind().equals("CATEGORY") ? "image_thumbnail_url" : "logo_thumbnail_url",
                baseline.kind().equals("CATEGORY") ? "image_preview_url" : "logo_preview_url");
        return current.stream()
                .filter(row -> row.id().equals(baseline.id()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("A catalog reference disappeared after inventory."));
    }

    private static void requireRowsUnchangedOrImported(
            List<Reference> currentRows, Inventory baseline, Map<UUID, DeliveryMapping> mappings, UUID actor) {
        Map<String, Reference> current = new HashMap<>();
        currentRows.forEach(row -> current.put(row.kind() + ":" + row.id(), row));
        if (current.size() != baseline.rows().size())
            throw new IllegalStateException("Catalog reference set changed after inventory.");
        for (Reference expected : baseline.rows()) {
            Reference actual = current.get(expected.kind() + ":" + expected.id());
            if (actual == null) throw new IllegalStateException("Catalog reference disappeared after inventory.");
            if (sameBaseline(expected, actual)) continue;
            DeliveryMapping mapping = mappings.get(expected.assetId());
            if (actor != null
                    && mapping != null
                    && alreadyCurrent(actual, mapping)
                    && actual.assetId().equals(expected.assetId())
                    && actual.version() == expected.version() + 1
                    && actor.equals(actual.updatedBy())) continue;
            throw new IllegalStateException("Catalog row changed after inventory; import stopped.");
        }
    }

    private static boolean sameBaseline(Reference expected, Reference actual) {
        return expected.id().equals(actual.id())
                && expected.assetId().equals(actual.assetId())
                && expected.version() == actual.version()
                && expected.updatedBy().equals(actual.updatedBy())
                && expected.snapshotFingerprint().equals(actual.snapshotFingerprint());
    }

    static Map<UUID, DeliveryMapping> validateExport(PublicDeliveryExport export) {
        if (export.formatVersion() != 1 || export.rows() == null || export.targetFingerprint() == null) {
            throw new IllegalStateException("Media export is invalid.");
        }
        Map<UUID, DeliveryMapping> mappings = new HashMap<>();
        for (DeliveryMapping row : export.rows()) {
            boolean ready = "READY".equals(row.status());
            boolean confirmedUnavailable = Set.of("DELETED", "MISSING_VERIFIED").contains(row.status());
            String expectedFingerprint = ready
                    ? sha256(row.mediaId() + "|PLATFORM|READY|" + row.url() + "|" + row.thumbnailUrl() + "|"
                            + row.previewUrl())
                    : sha256(row.mediaId() + "|PLATFORM|" + row.status());
            if (row.mediaId() == null
                    || !"PLATFORM".equals(row.scope())
                    || !(ready
                            ? allowedUrl(row.url(), "")
                                    && allowedUrl(row.thumbnailUrl(), "c_limit,h_96,w_96/")
                                    && allowedUrl(row.previewUrl(), "c_limit,h_480,w_480/")
                            : confirmedUnavailable
                                    && row.url() == null
                                    && row.thumbnailUrl() == null
                                    && row.previewUrl() == null)
                    || !expectedFingerprint.equals(row.mappingFingerprint())
                    || mappings.put(row.mediaId(), row) != null) {
                throw new IllegalStateException("Media export contains invalid or duplicate delivery mapping.");
            }
        }
        String actualHash = sha256(export.rows().stream()
                .map(row -> row.mediaId() + ":" + row.mappingFingerprint() + "\n")
                .collect(java.util.stream.Collectors.joining()));
        if (!actualHash.equals(export.mappingHash()))
            throw new IllegalStateException("Media export mapping hash is invalid.");
        return mappings;
    }

    static void requireReferencesClassified(Set<UUID> references, Map<UUID, DeliveryMapping> mappings) {
        if (!mappings.keySet().containsAll(references)) {
            throw new IllegalStateException("Media export does not classify every referenced asset.");
        }
    }

    private static boolean allowedUrl(String value, String transform) {
        if (value == null || !value.startsWith("https://res.cloudinary.com/")) return false;
        String remainder = value.substring("https://res.cloudinary.com/".length());
        int slash = remainder.indexOf('/');
        if (slash < 1) return false;
        String path = remainder.substring(slash + 1);
        return path.startsWith("image/upload/" + transform)
                && !value.contains("?")
                && !value.contains("#")
                && !value.contains("@");
    }

    private static void requireReviewInputs(Arguments arguments) {
        if (arguments.manifest() == null
                || arguments.inventoryManifest() == null
                || arguments.expectedInventory() == null
                || arguments.expectedTarget() == null
                || arguments.expectedMediaTarget() == null) {
            throw new IllegalArgumentException(
                    "-Manifest, -InventoryManifest, -ExpectedInventory, -ExpectedTarget and -ExpectedMediaTarget are required.");
        }
    }

    private static PublicDeliveryExport readExport(Path path) throws IOException {
        return JSON.readValue(path.toFile(), PublicDeliveryExport.class);
    }

    private static Inventory readInventory(Path path) throws IOException {
        if (path == null) throw new IllegalArgumentException("-InventoryManifest is required.");
        return JSON.readValue(path.toFile(), Inventory.class);
    }

    private static String fingerprint(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT current_database(), current_schema()")) {
            result.next();
            return sha256(connection.getMetaData().getURL() + "/" + result.getString(1) + "/" + result.getString(2));
        }
    }

    private static String sha256(String value) {
        return sha256(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha256(byte[] value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static void write(Path path, Object value) throws IOException {
        if (path == null) throw new IllegalArgumentException("-Output is required.");
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        JSON.writeValue(path.toFile(), value);
    }

    public record Reference(
            String kind,
            UUID id,
            UUID assetId,
            long version,
            UUID updatedBy,
            String url,
            String thumbnailUrl,
            String previewUrl,
            String snapshotFingerprint) {}

    public record Inventory(int formatVersion, String targetFingerprint, String inventoryHash, List<Reference> rows) {}

    public record DeliveryMapping(
            UUID mediaId,
            String scope,
            String status,
            String url,
            String thumbnailUrl,
            String previewUrl,
            String mappingFingerprint) {}

    public record PublicDeliveryExport(
            int formatVersion, String targetFingerprint, String mappingHash, List<DeliveryMapping> rows) {}

    public record Receipt(
            int formatVersion,
            String targetFingerprint,
            int referencedRows,
            int verifiedUnavailableRows,
            String coverageHash,
            Instant generatedAt) {}

    private record Database(String url, String user, String password) {
        static Database fromEnvironment() {
            String url = System.getenv("ECOMMERCE_DB_URL");
            String user = System.getenv("ECOMMERCE_DB_USERNAME");
            String password = System.getenv("ECOMMERCE_DB_PASSWORD");
            if (url == null || user == null || password == null || !url.startsWith("jdbc:postgresql:")) {
                throw new IllegalStateException(
                        "ECOMMERCE_DB_URL, ECOMMERCE_DB_USERNAME and ECOMMERCE_DB_PASSWORD are required.");
            }
            return new Database(url, user, password);
        }

        Connection open() throws SQLException {
            return DriverManager.getConnection(url, user, password);
        }
    }

    private record Arguments(
            String operation,
            Path output,
            Path manifest,
            Path inventoryManifest,
            String expectedTarget,
            String expectedMediaTarget,
            String expectedInventory,
            String planHash,
            UUID actor,
            boolean apply) {
        static Arguments parse(String[] args) {
            String operation = null,
                    expectedTarget = null,
                    expectedMediaTarget = null,
                    expectedInventory = null,
                    planHash = null;
            Path output = null, manifest = null, inventoryManifest = null;
            UUID actor = null;
            boolean apply = false;
            for (int index = 0; index < args.length; index++) {
                switch (args[index]) {
                    case "-Operation" -> operation = args[++index];
                    case "-Output" -> output = Path.of(args[++index]);
                    case "-Manifest" -> manifest = Path.of(args[++index]);
                    case "-InventoryManifest" -> inventoryManifest = Path.of(args[++index]);
                    case "-ExpectedTarget" -> expectedTarget = args[++index];
                    case "-ExpectedMediaTarget" -> expectedMediaTarget = args[++index];
                    case "-ExpectedInventory" -> expectedInventory = args[++index];
                    case "-PlanHash" -> planHash = args[++index];
                    case "-Actor" -> actor = UUID.fromString(args[++index]);
                    case "-Apply" -> apply = true;
                    default -> throw new IllegalArgumentException("Unknown maintenance argument.");
                }
            }
            if (operation == null) throw new IllegalArgumentException("-Operation is required.");
            return new Arguments(
                    operation,
                    output,
                    manifest,
                    inventoryManifest,
                    expectedTarget,
                    expectedMediaTarget,
                    expectedInventory,
                    planHash,
                    actor,
                    apply);
        }
    }
}

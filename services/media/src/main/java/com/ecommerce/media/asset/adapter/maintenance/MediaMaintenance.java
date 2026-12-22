package com.ecommerce.media.asset.adapter.maintenance;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Standalone, fail-closed maintenance commands for Media schema classification. */
public final class MediaMaintenance {
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
    private static final String[] ROW_TABLES = {"media_assets", "media_upload_intents"};

    private MediaMaintenance() {}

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
                case "migrate" -> migrate(database, arguments, fingerprint);
                case "export-classification" -> exportClassification(connection, fingerprint, arguments.output());
                case "validate-classification" -> validateClassification(connection, fingerprint, arguments.manifest());
                case "classify" -> classify(database, connection, fingerprint, arguments);
                case "export-public-delivery" ->
                    exportPublicDelivery(
                            connection, fingerprint, arguments.output(), requiredEnvironment("CLOUDINARY_CLOUD_NAME"));
                case "plan-public-transition" ->
                    LegacyCatalogTransition.writeManifest(
                            arguments.output(),
                            LegacyCatalogTransition.plan(
                                    connection, fingerprint, requiredEnvironment("CLOUDINARY_CLOUD_NAME")));
                case "prepare-public-transition" -> preparePublicTransition(connection, fingerprint, arguments);
                case "verify-public-transition" -> verifyPublicTransition(connection, fingerprint, arguments);
                case "apply-public-transition" -> applyPublicTransition(connection, fingerprint, arguments);
                case "status-public-transition" -> statusPublicTransition(connection, fingerprint, arguments);
                case "validate" -> validateDatabase(connection, fingerprint);
                default -> throw new IllegalArgumentException("Unsupported maintenance operation.");
            }
        }
    }

    private static void preparePublicTransition(Connection connection, String fingerprint, Arguments args)
            throws Exception {
        requireTransitionWriteArgs(args, fingerprint);
        LegacyCatalogTransition.Plan plan = LegacyCatalogTransition.readPlan(args.manifest());
        LegacyCatalogTransition.validate(connection, plan, fingerprint);
        String manifestHash = hashFile(args.manifest());
        LegacyCatalogTransition.Journal journal =
                LegacyCatalogTransition.readJournal(args.journal(), plan, manifestHash);
        LegacyCatalogTransition.prepare(plan, journal, args.journal(), manifestHash);
        System.out.println("Provider preparation finished; review the durable transition journal.");
    }

    private static void verifyPublicTransition(Connection connection, String fingerprint, Arguments args)
            throws Exception {
        requireTransitionReadArgs(args, fingerprint);
        LegacyCatalogTransition.Plan plan = LegacyCatalogTransition.readPlan(args.manifest());
        if (plan.formatVersion() != 1 || !plan.targetFingerprint().equals(fingerprint)) {
            throw new IllegalStateException("Transition plan format or target fingerprint is stale.");
        }
        String manifestHash = hashFile(args.manifest());
        LegacyCatalogTransition.Journal journal =
                LegacyCatalogTransition.readJournal(args.journal(), plan, manifestHash);
        LegacyCatalogTransition.verify(plan, journal, args.journal(), requiredEnvironment("CLOUDINARY_CLOUD_NAME"));
        System.out.println("Anonymous original and variant verification finished.");
    }

    private static void applyPublicTransition(Connection connection, String fingerprint, Arguments args)
            throws Exception {
        requireTransitionWriteArgs(args, fingerprint);
        if (args.actor() == null) throw new IllegalArgumentException("-Actor operator UUID is required.");
        LegacyCatalogTransition.Plan plan = LegacyCatalogTransition.readPlan(args.manifest());
        String manifestHash = hashFile(args.manifest());
        LegacyCatalogTransition.Journal journal =
                LegacyCatalogTransition.readJournal(args.journal(), plan, manifestHash);
        LegacyCatalogTransition.apply(
                connection, plan, journal, manifestHash, fingerprint, UUID.fromString(args.actor()), args.journal());
        System.out.println("Media identity cutover finished; inspect the transition audit and journal.");
    }

    private static void statusPublicTransition(Connection connection, String fingerprint, Arguments args)
            throws Exception {
        requireTransitionReadArgs(args, fingerprint);
        LegacyCatalogTransition.Plan plan = LegacyCatalogTransition.readPlan(args.manifest());
        if (!plan.targetFingerprint().equals(fingerprint)) {
            throw new IllegalStateException("Target fingerprint does not match the reviewed transition plan.");
        }
        LegacyCatalogTransition.Journal journal =
                LegacyCatalogTransition.readJournal(args.journal(), plan, hashFile(args.manifest()));
        LegacyCatalogTransition.Journal reconciled = LegacyCatalogTransition.reconcileStatus(
                connection, plan, journal, hashFile(args.manifest()), args.journal());
        write(args.output(), reconciled);
    }

    private static void requireTransitionReadArgs(Arguments args, String fingerprint) throws Exception {
        if (args.manifest() == null
                || args.journal() == null
                || args.planHash() == null
                || !args.planHash().equals(hashFile(args.manifest()))) {
            throw new IllegalArgumentException("A matching -Manifest, -Journal and reviewed -PlanHash are required.");
        }
        if (args.expectedTarget() != null && !args.expectedTarget().equals(fingerprint)) {
            throw new IllegalStateException("Target fingerprint does not match the reviewed target.");
        }
    }

    private static void requireTransitionWriteArgs(Arguments args, String fingerprint) throws Exception {
        requireTransitionReadArgs(args, fingerprint);
        if (!args.apply()
                || args.expectedTarget() == null
                || !args.expectedTarget().equals(fingerprint)) {
            throw new IllegalArgumentException(
                    "Transition writes require -Apply and the exact -ExpectedTarget fingerprint.");
        }
    }

    private static String requiredEnvironment(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank())
            throw new IllegalStateException(name + " is required for this operation.");
        return value;
    }

    private static String hashFile(Path path) throws IOException {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path)));
        } catch (Exception exception) {
            if (exception instanceof IOException io) throw io;
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static void migrate(Database database, Arguments args, String fingerprint) throws SQLException {
        if (!args.apply() || args.expectedTarget() == null) {
            throw new IllegalArgumentException("Migration requires -Apply and -ExpectedTarget.");
        }
        if (!Set.of(3, 4, 5).contains(args.target())) throw new IllegalArgumentException("Target must be 3, 4 or 5.");
        try (Connection connection = database.open()) {
            int current = currentVersion(connection);
            if (current > args.target()) throw new IllegalStateException("Target version cannot move backward.");
        }
        Flyway.configure()
                .dataSource(database.url(), database.user(), database.password())
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .baselineOnMigrate(false)
                .outOfOrder(false)
                .validateOnMigrate(true)
                .target(MigrationVersion.fromVersion(Integer.toString(args.target())))
                .load()
                .migrate();
        try (Connection connection = database.open()) {
            System.out.println("migration target=" + args.target() + " schema=" + currentVersion(connection)
                    + " fingerprint=" + fingerprint);
        }
    }

    private static String inventory(Connection connection, String fingerprint) throws SQLException, IOException {
        return JSON.writeValueAsString(new Inventory(
                fingerprint,
                currentVersion(connection),
                count(connection, "media_assets"),
                count(connection, "media_upload_intents"),
                countUnknown(connection)));
    }

    static void exportClassification(Connection connection, String fingerprint, Path output)
            throws SQLException, IOException {
        requireVersion(connection, 3);
        List<Classification> rows = new ArrayList<>();
        for (String table : ROW_TABLES) {
            try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT id, " + normalizedRowJson(table) + " FROM " + table + " t ORDER BY id");
                    ResultSet result = statement.executeQuery()) {
                while (result.next()) {
                    rows.add(new Classification(
                            table.equals("media_assets") ? "ASSET" : "INTENT",
                            result.getObject(1, UUID.class),
                            sha256(result.getString(2)),
                            null,
                            null,
                            null,
                            null,
                            null,
                            null));
                }
            }
        }
        write(output, new Manifest(1, fingerprint, 3, inventoryHash(rows), rows));
    }

    private static void validateClassification(Connection connection, String fingerprint, Path manifestPath)
            throws SQLException, IOException {
        Manifest manifest = readManifest(manifestPath);
        validateManifest(connection, fingerprint, manifest);
        System.out.println("classification valid rows=" + manifest.rows().size() + " fingerprint=" + fingerprint);
    }

    private static void classify(Database database, Connection opened, String fingerprint, Arguments args)
            throws SQLException, IOException {
        if (!args.apply() || args.expectedTarget() == null || args.planHash() == null) {
            throw new IllegalArgumentException("Classification requires -Apply, -ExpectedTarget and -PlanHash.");
        }
        Manifest manifest = readManifest(args.manifest());
        if (!sha256(Files.readString(args.manifest(), StandardCharsets.UTF_8)).equals(args.planHash())) {
            throw new IllegalStateException("Manifest hash does not match the reviewed hash.");
        }
        validateManifest(opened, fingerprint, manifest);
        try (Connection connection = database.open()) {
            connection.setAutoCommit(false);
            try {
                for (Classification row : manifest.rows()) {
                    validateClassificationRow(row);
                    String table = table(row.kind());
                    String currentJson;
                    try (PreparedStatement statement = connection.prepareStatement(
                            "SELECT " + normalizedRowJson(table) + " FROM " + table + " t WHERE id = ? FOR UPDATE")) {
                        statement.setObject(1, row.id());
                        try (ResultSet result = statement.executeQuery()) {
                            if (!result.next()) throw new IllegalStateException("Classification row is missing.");
                            currentJson = result.getString(1);
                        }
                    }
                    if (!sha256(currentJson).equals(row.rowFingerprint())) {
                        throw new IllegalStateException("Classification row changed after export.");
                    }
                    if (alreadyClassified(connection, table, row)) continue;
                    String sql = table.equals("media_assets")
                            ? "UPDATE media_assets SET scope_type = ?, shop_id = ?, expected_resource_type = ?, expected_delivery_type = ? WHERE id = ? AND scope_type IS NULL"
                            : "UPDATE media_upload_intents SET scope_type = ?, shop_id = ?, expected_resource_type = ?, expected_delivery_type = ?, discovery_delivery_type = ? WHERE id = ? AND scope_type IS NULL";
                    try (PreparedStatement statement = connection.prepareStatement(sql)) {
                        statement.setString(1, row.scopeType());
                        statement.setObject(2, row.shopId());
                        statement.setString(3, row.expectedResourceType());
                        statement.setString(4, row.expectedDeliveryType());
                        int idIndex = 5;
                        if (table.equals("media_upload_intents")) {
                            statement.setString(5, row.discoveryDeliveryType());
                            idIndex = 6;
                        }
                        statement.setObject(idIndex, row.id());
                        if (statement.executeUpdate() != 1)
                            throw new IllegalStateException("Classification row was already changed.");
                    }
                }
                connection.commit();
            } catch (RuntimeException | SQLException exception) {
                connection.rollback();
                throw exception;
            }
        }
        System.out.println("classified rows=" + manifest.rows().size() + " fingerprint=" + fingerprint);
    }

    static void validateManifest(Connection connection, String fingerprint, Manifest manifest) throws SQLException {
        requireVersion(connection, 3);
        if (manifest.formatVersion() != 1
                || manifest.targetFingerprint() == null
                || !manifest.targetFingerprint().equals(fingerprint)
                || manifest.schemaVersion() != 3
                || manifest.rows() == null)
            throw new IllegalStateException("Classification manifest target is stale or invalid.");
        Set<String> seen = new HashSet<>();
        for (Classification row : manifest.rows()) {
            if (row.id() == null || row.rowFingerprint() == null || !seen.add(row.kind() + ":" + row.id())) {
                throw new IllegalStateException("Classification manifest has a missing or duplicate row.");
            }
            String table = table(row.kind());
            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT " + normalizedRowJson(table) + " FROM " + table + " t WHERE id = ?")) {
                statement.setObject(1, row.id());
                try (ResultSet result = statement.executeQuery()) {
                    if (!result.next() || !sha256(result.getString(1)).equals(row.rowFingerprint())) {
                        throw new IllegalStateException("Classification manifest row is missing or stale.");
                    }
                }
            }
        }
        if (seen.size() != count(connection, "media_assets") + count(connection, "media_upload_intents")) {
            throw new IllegalStateException("Classification manifest does not cover every asset and intent.");
        }
        if (!manifest.inventoryHash().equals(inventoryHash(manifest.rows()))) {
            throw new IllegalStateException("Classification manifest inventory hash is invalid.");
        }
        Map<UUID, UUID> linkedAssets = new java.util.HashMap<>();
        try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT id, media_id FROM media_upload_intents WHERE media_id IS NOT NULL");
                ResultSet result = statement.executeQuery()) {
            while (result.next()) linkedAssets.put(result.getObject(1, UUID.class), result.getObject(2, UUID.class));
        }
        validateLinkedScopes(manifest.rows(), linkedAssets);
    }

    static void validateLinkedScopes(List<Classification> rows, java.util.Map<UUID, UUID> linkedAssets) {
        java.util.Map<UUID, Classification> assets = new java.util.HashMap<>();
        for (Classification row : rows) {
            validateClassificationRow(row);
            if ("ASSET".equals(row.kind())) assets.put(row.id(), row);
        }
        for (Classification intent : rows) {
            if (!"INTENT".equals(intent.kind())) continue;
            UUID assetId = linkedAssets.get(intent.id());
            if (assetId == null) continue;
            Classification asset = assets.get(assetId);
            if (asset == null
                    || !intent.scopeType().equals(asset.scopeType())
                    || !java.util.Objects.equals(intent.shopId(), asset.shopId())) {
                throw new IllegalStateException(
                        "Completed intent and linked asset have conflicting scope classification.");
            }
        }
    }

    private static boolean alreadyClassified(Connection connection, String table, Classification row)
            throws SQLException {
        String sql = "SELECT scope_type, shop_id, expected_resource_type, expected_delivery_type"
                + (table.equals("media_upload_intents") ? ", discovery_delivery_type" : "")
                + " FROM " + table + " WHERE id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, row.id());
            try (ResultSet result = statement.executeQuery()) {
                if (!result.next()) throw new IllegalStateException("Classification row is missing.");
                String scope = result.getString(1);
                if (scope == null) return false;
                boolean same = scope.equals(row.scopeType())
                        && java.util.Objects.equals(result.getObject(2, UUID.class), row.shopId())
                        && row.expectedResourceType().equals(result.getString(3))
                        && row.expectedDeliveryType().equals(result.getString(4));
                if (table.equals("media_upload_intents"))
                    same &= row.discoveryDeliveryType().equals(result.getString(5));
                if (!same)
                    throw new IllegalStateException("Classification conflicts with an existing immutable value.");
                return true;
            }
        }
    }

    private static String normalizedRowJson(String table) {
        String json = "to_jsonb(t)";
        List<String> fields = table.equals("media_assets")
                ? List.of("scope_type", "shop_id", "expected_resource_type", "expected_delivery_type")
                : List.of(
                        "scope_type",
                        "shop_id",
                        "expected_resource_type",
                        "expected_delivery_type",
                        "discovery_delivery_type");
        for (String field : fields) json = "jsonb_set(" + json + ", '{" + field + "}', 'null'::jsonb)";
        return json + "::text";
    }

    private static String inventoryHash(List<Classification> rows) {
        String source = rows.stream()
                .map(row -> row.kind() + ":" + row.id() + ":" + row.rowFingerprint() + "\n")
                .sorted()
                .collect(java.util.stream.Collectors.joining());
        return sha256(source);
    }

    private static void validateClassificationRow(Classification row) {
        boolean platform = "PLATFORM".equals(row.scopeType()) && row.shopId() == null;
        boolean shop = "SHOP".equals(row.scopeType()) && row.shopId() != null;
        if ((!platform && !shop)
                || !Set.of("image", "raw", "video").contains(row.expectedResourceType())
                || !Set.of("upload", "authenticated").contains(row.expectedDeliveryType())
                || "INTENT".equals(row.kind())
                        && !Set.of("upload", "authenticated").contains(row.discoveryDeliveryType())
                || row.evidence() == null
                || row.evidence().isBlank()) {
            throw new IllegalArgumentException(
                    "Every row requires valid scope, provider identity and provenance evidence.");
        }
    }

    static void validateDatabase(Connection connection, String fingerprint) throws SQLException {
        if (currentVersion(connection) != 5 || countUnknown(connection) != 0) {
            throw new IllegalStateException("Media schema validation failed.");
        }
        System.out.println("schema valid version=5 fingerprint=" + fingerprint);
    }

    static void exportPublicDelivery(Connection connection, String fingerprint, Path output, String cloudName)
            throws SQLException, IOException {
        requireVersion(connection, 5);
        if (cloudName == null || !cloudName.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalStateException("CLOUDINARY_CLOUD_NAME must identify the reviewed Media account.");
        }
        List<DeliveryMapping> rows = new ArrayList<>();
        try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT id, media_type, provider_public_id, status FROM media_assets "
                                + "WHERE scope_type = 'PLATFORM' AND (status = 'DELETED' OR (status = 'READY' "
                                + "AND expected_resource_type = 'image' AND expected_delivery_type = 'upload')) "
                                + "ORDER BY id");
                ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                UUID id = result.getObject(1, UUID.class);
                String mediaType = result.getString(2);
                String publicId = result.getString(3);
                String status = result.getString(4);
                if ("DELETED".equals(status)) {
                    rows.add(new DeliveryMapping(
                            id, "PLATFORM", "DELETED", null, null, null, sha256(id + "|PLATFORM|DELETED")));
                    continue;
                }
                if (!Set.of("image/jpeg", "image/png").contains(mediaType) || publicId == null || publicId.isBlank()) {
                    throw new IllegalStateException("A READY public image has incomplete delivery identity.");
                }
                String extension = "image/jpeg".equals(mediaType) ? "jpg" : "png";
                String encoded = java.util.Arrays.stream(publicId.split("/", -1))
                        .map(segment -> URLEncoder.encode(segment, StandardCharsets.UTF_8)
                                .replace("+", "%20"))
                        .collect(java.util.stream.Collectors.joining("/"));
                String root = "https://res.cloudinary.com/" + cloudName + "/image/upload/";
                String path = encoded + "." + extension;
                String url = root + path;
                String thumbnail = root + "c_limit,h_96,w_96/" + path;
                String preview = root + "c_limit,h_480,w_480/" + path;
                String mapping = id + "|PLATFORM|READY|" + url + "|" + thumbnail + "|" + preview;
                rows.add(new DeliveryMapping(id, "PLATFORM", "READY", url, thumbnail, preview, sha256(mapping)));
            }
        }
        String mappingHash = sha256(rows.stream()
                .map(row -> row.mediaId() + ":" + row.mappingFingerprint() + "\n")
                .collect(java.util.stream.Collectors.joining()));
        write(output, new PublicDeliveryExport(1, fingerprint, mappingHash, rows));
    }

    private static long countUnknown(Connection connection) throws SQLException {
        if (currentVersion(connection) < 3) return -1;
        try (var statement = connection.createStatement();
                var result = statement.executeQuery(
                        "SELECT (SELECT COUNT(*) FROM media_assets WHERE scope_type IS NULL OR expected_resource_type IS NULL OR expected_delivery_type IS NULL) + "
                                + "(SELECT COUNT(*) FROM media_upload_intents WHERE scope_type IS NULL OR expected_resource_type IS NULL OR expected_delivery_type IS NULL OR discovery_delivery_type IS NULL)")) {
            result.next();
            return result.getLong(1);
        }
    }

    private static int currentVersion(Connection connection) throws SQLException {
        try (var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT to_regclass('flyway_schema_history')")) {
            result.next();
            if (result.getString(1) == null) return 0;
        }
        try (var statement = connection.createStatement();
                var result = statement.executeQuery(
                        "SELECT COALESCE(MAX(version::INT), 0) FROM flyway_schema_history WHERE success")) {
            result.next();
            return result.getInt(1);
        }
    }

    private static void requireVersion(Connection connection, int version) throws SQLException {
        if (currentVersion(connection) != version)
            throw new IllegalStateException("Operation requires schema version " + version + ".");
    }

    private static long count(Connection connection, String table) throws SQLException {
        if (!Set.of(ROW_TABLES).contains(table)) throw new IllegalArgumentException("Unknown table.");
        try (var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT to_regclass('" + table + "')")) {
            result.next();
            if (result.getString(1) == null) return 0;
        }
        try (var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            result.next();
            return result.getLong(1);
        }
    }

    private static String fingerprint(Connection connection) throws SQLException {
        String identity;
        try (var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT current_database(), current_schema()")) {
            result.next();
            identity = result.getString(1) + "/" + result.getString(2);
        }
        return sha256(connection.getMetaData().getURL() + "/" + identity);
    }

    private static String table(String kind) {
        return switch (kind) {
            case "ASSET" -> "media_assets";
            case "INTENT" -> "media_upload_intents";
            default -> throw new IllegalArgumentException("Unknown classification row kind.");
        };
    }

    static Manifest readManifest(Path path) throws IOException {
        return JSON.readValue(path.toFile(), Manifest.class);
    }

    private static void write(Path path, Object value) throws IOException {
        if (path == null) throw new IllegalArgumentException("An output path is required.");
        Path parent = path.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        JSON.writeValue(path.toFile(), value);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    public record Inventory(String targetFingerprint, int schemaVersion, long assets, long intents, long unknownRows) {}

    public record Manifest(
            int formatVersion,
            String targetFingerprint,
            int schemaVersion,
            String inventoryHash,
            List<Classification> rows) {}

    public record Classification(
            String kind,
            UUID id,
            String rowFingerprint,
            String scopeType,
            UUID shopId,
            String expectedResourceType,
            String expectedDeliveryType,
            String discoveryDeliveryType,
            String evidence) {}

    public record PublicDeliveryExport(
            int formatVersion, String targetFingerprint, String mappingHash, List<DeliveryMapping> rows) {}

    public record DeliveryMapping(
            UUID mediaId,
            String scope,
            String status,
            String url,
            String thumbnailUrl,
            String previewUrl,
            String mappingFingerprint) {}

    private record Database(String url, String user, String password) {
        static Database fromEnvironment() {
            String url = System.getenv("MEDIA_DB_URL");
            String user = System.getenv("MEDIA_DB_USER");
            if (user == null || user.isBlank()) user = System.getenv("MEDIA_DB_USERNAME");
            String password = System.getenv("MEDIA_DB_PASSWORD");
            if (url == null || user == null || password == null || !url.startsWith("jdbc:postgresql:")) {
                throw new IllegalStateException(
                        "MEDIA_DB_URL, MEDIA_DB_USER (or MEDIA_DB_USERNAME) and MEDIA_DB_PASSWORD are required.");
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
            Path journal,
            String expectedTarget,
            String planHash,
            String actor,
            int target,
            boolean apply) {
        static Arguments parse(String[] args) {
            String operation = null, expected = null, hash = null, actor = null;
            Path output = null, manifest = null, journal = null;
            int target = 0;
            boolean apply = false;
            for (int index = 0; index < args.length; index++) {
                switch (args[index]) {
                    case "-Operation" -> operation = args[++index];
                    case "-Output" -> output = Path.of(args[++index]);
                    case "-Manifest" -> manifest = Path.of(args[++index]);
                    case "-Journal" -> journal = Path.of(args[++index]);
                    case "-ExpectedTarget" -> expected = args[++index];
                    case "-PlanHash" -> hash = args[++index];
                    case "-Actor" -> actor = args[++index];
                    case "-Target" -> target = Integer.parseInt(args[++index]);
                    case "-Apply" -> apply = true;
                    default -> throw new IllegalArgumentException("Unknown maintenance argument.");
                }
            }
            if (operation == null) throw new IllegalArgumentException("-Operation is required.");
            return new Arguments(operation, output, manifest, journal, expected, hash, actor, target, apply);
        }
    }
}

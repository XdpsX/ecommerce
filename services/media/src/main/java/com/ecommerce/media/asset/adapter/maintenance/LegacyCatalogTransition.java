package com.ecommerce.media.asset.adapter.maintenance;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Semaphore;

import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import com.ecommerce.media.asset.application.model.CanonicalImage;
import com.ecommerce.media.asset.application.model.ImagePolicy;
import com.ecommerce.media.asset.application.service.ImageCanonicalizer;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Offline, resumable operator transition for reviewed legacy catalog images. */
public final class LegacyCatalogTransition {
    private static final int MAX_INPUT_BYTES = 5 * 1024 * 1024;
    private static final int MAX_OUTPUT_BYTES = 4 * 1024 * 1024;
    private static final long MAX_PIXELS = 20_000_000;
    private static final int MAX_SIDE = 10_000;
    private static final JsonMapper JSON =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(1))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private LegacyCatalogTransition() {}

    public static Plan plan(java.sql.Connection connection, String targetFingerprint, String cloudName)
            throws Exception {
        List<PlanRow> rows = new ArrayList<>();
        try (var statement = connection.prepareStatement(
                        "SELECT id, version, provider_public_id, provider_asset_id, media_type, byte_size, width, height "
                                + "FROM media_assets WHERE scope_type='PLATFORM' AND status='READY' "
                                + "AND expected_resource_type='image' AND expected_delivery_type='authenticated' ORDER BY id");
                var result = statement.executeQuery()) {
            while (result.next()) {
                UUID id = result.getObject("id", UUID.class);
                long version = result.getLong("version");
                String publicId = result.getString("provider_public_id");
                String assetId = result.getString("provider_asset_id");
                String mediaType = result.getString("media_type");
                long byteSize = result.getLong("byte_size");
                int width = result.getInt("width");
                int height = result.getInt("height");
                rows.add(new PlanRow(
                        id,
                        "PLATFORM",
                        null,
                        version,
                        rowHash(id, version, publicId, assetId, mediaType, byteSize, width, height),
                        publicId,
                        assetId,
                        mediaType,
                        byteSize,
                        width,
                        height,
                        false,
                        "migration/catalog/" + id));
            }
        }
        if (rows.isEmpty()) throw new IllegalStateException("No READY legacy PLATFORM image rows were found.");
        return new Plan(1, targetFingerprint, providerFingerprint(cloudName), rows);
    }

    public static void validate(java.sql.Connection connection, Plan plan, String targetFingerprint) throws Exception {
        if (plan.formatVersion() != 1
                || plan.rows().isEmpty()
                || !plan.targetFingerprint().equals(targetFingerprint)
                || !plan.providerAccountFingerprint().equals(providerFingerprint(requiredCloudName()))) {
            throw new IllegalStateException("Transition plan format or target fingerprint is stale.");
        }
        for (PlanRow row : plan.rows()) {
            if (!"PLATFORM".equals(row.scopeType())
                    || row.shopId() != null
                    || !row.approvedNonConfidential()
                    || !row.destinationPublicId().equals("migration/catalog/" + row.mediaId())) {
                throw new IllegalStateException(
                        "Every row requires explicit non-confidential approval and its deterministic destination.");
            }
            try (var statement = connection.prepareStatement(
                    "SELECT version, provider_public_id, provider_asset_id, media_type, byte_size, width, height "
                            + "FROM media_assets WHERE id=? AND status='READY' AND scope_type='PLATFORM' "
                            + "AND expected_resource_type='image' AND expected_delivery_type='authenticated'")) {
                statement.setObject(1, row.mediaId());
                try (var result = statement.executeQuery()) {
                    if (!result.next()
                            || !row.rowFingerprint()
                                    .equals(rowHash(
                                            row.mediaId(),
                                            result.getLong("version"),
                                            result.getString("provider_public_id"),
                                            result.getString("provider_asset_id"),
                                            result.getString("media_type"),
                                            result.getLong("byte_size"),
                                            result.getInt("width"),
                                            result.getInt("height")))) {
                        throw new IllegalStateException("Transition row changed after planning: " + row.mediaId());
                    }
                }
            }
        }
    }

    public static void prepare(Plan plan, Journal journal, Path journalPath, String manifestHash) throws Exception {
        try (OperationLock ignored = operationLock(journalPath)) {
            requireProviderTarget(plan, requiredCloudName());
            Cloudinary cloudinary = cloudinary();
            ImageCanonicalizer canonicalizer = new ImageCanonicalizer(
                    new ImagePolicy(MAX_INPUT_BYTES, MAX_OUTPUT_BYTES, MAX_PIXELS, MAX_SIDE), new Semaphore(1));
            Journal current = requireJournal(plan, journal, manifestHash);
            for (PlanRow row : plan.rows()) {
                if (!row.approvedNonConfidential()) continue;
                Checkpoint checkpoint = checkpoint(current, row.mediaId());
                if (checkpoint != null
                        && List.of("PREPARED", "VERIFIED", "MEDIA_SWITCHED").contains(checkpoint.state())) continue;
                if (checkpoint == null) {
                    checkpoint = new Checkpoint(
                            row.mediaId(),
                            row.rowFingerprint(),
                            row.destinationPublicId(),
                            "PLANNED",
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null);
                    current = put(current, checkpoint);
                    writeJournal(journalPath, current);
                }
                try {
                    long sourceVersion = requireSourceIdentity(row, inspectSource(cloudinary, row.sourcePublicId()));
                    byte[] source = download(sourceUrl(cloudinary, row.sourcePublicId(), sourceVersion));
                    long confirmedSourceVersion =
                            requireSourceIdentity(row, inspectSource(cloudinary, row.sourcePublicId()));
                    if (confirmedSourceVersion != sourceVersion) {
                        throw new IllegalStateException("Cloudinary source changed while it was being downloaded.");
                    }
                    CanonicalImage image = canonicalizer.canonicalize(new java.io.ByteArrayInputStream(source));
                    String sourceDigest = sha256(image.bytes());
                    if (checkpoint.contentSha256() != null
                            && !checkpoint.contentSha256().equals(sourceDigest)) {
                        throw new IllegalStateException(
                                "Canonical source content changed after the upload checkpoint.");
                    }
                    Map<?, ?> existing = inspectDestination(cloudinary, row.destinationPublicId());
                    if (existing != null) {
                        if (!Set.of("UPLOAD_IN_FLIGHT", "UNCERTAIN").contains(checkpoint.state())
                                || checkpoint.contentSha256() == null
                                || !matches(
                                        existing,
                                        row.destinationPublicId(),
                                        image,
                                        checkpoint.contentSha256(),
                                        download(destinationUrl(
                                                requiredCloudName(), row.destinationPublicId(), image)))) {
                            throw new IllegalStateException(
                                    "Migration destination lacks matching upload checkpoint provenance or content.");
                        }
                        checkpoint = prepared(row, image, text(existing.get("asset_id")));
                        current = put(current, checkpoint);
                        writeJournal(journalPath, current);
                        continue;
                    }
                    if (!uploadPermitted(checkpoint.state())) {
                        throw new IllegalStateException(
                                "Uncertain upload is absent at its deterministic destination; operator review is required before retry.");
                    }
                    checkpoint = uploadInFlight(row, checkpoint, image);
                    current = put(current, checkpoint);
                    writeJournal(journalPath, current);
                    Map<?, ?> result = cloudinary
                            .uploader()
                            .upload(
                                    image.bytes(),
                                    ObjectUtils.asMap(
                                            "public_id",
                                            row.destinationPublicId(),
                                            "resource_type",
                                            "image",
                                            "type",
                                            "upload",
                                            "overwrite",
                                            false,
                                            "unique_filename",
                                            false,
                                            "use_filename",
                                            false,
                                            "format",
                                            image.format()));
                    String providerId = text(result.get("asset_id"));
                    if (!row.destinationPublicId().equals(text(result.get("public_id")))
                            || !"image".equals(text(result.get("resource_type")))
                            || !"upload".equals(text(result.get("type")))
                            || providerId == null
                            || !image.format().equals(text(result.get("format")))) {
                        throw new IllegalStateException(
                                "Provider returned a mismatched migration destination identity.");
                    }
                    checkpoint = prepared(row, image, providerId);
                    current = put(current, checkpoint);
                    writeJournal(journalPath, current);
                } catch (Exception error) {
                    current = put(current, withState(checkpoint, "UNCERTAIN"));
                    writeJournal(journalPath, current);
                    throw error;
                }
            }
        }
    }

    public static void verify(Plan plan, Journal journal, Path journalPath, String cloudName) throws Exception {
        try (OperationLock ignored = operationLock(journalPath)) {
            requireProviderTarget(plan, cloudName);
            Cloudinary cloudinary = cloudinary();
            Journal current = journal;
            for (PlanRow row : plan.rows()) {
                Checkpoint checkpoint = checkpoint(current, row.mediaId());
                if (checkpoint == null || !List.of("PREPARED", "VERIFIED").contains(checkpoint.state())) {
                    throw new IllegalStateException("A prepared destination is required before verification.");
                }
                Map<?, ?> inspected = cloudinary
                        .api()
                        .resource(
                                checkpoint.destinationPublicId(),
                                ObjectUtils.asMap("resource_type", "image", "type", "upload"));
                if (!checkpoint.assetId().equals(text(inspected.get("asset_id")))
                        || !checkpoint.destinationPublicId().equals(text(inspected.get("public_id")))
                        || !"image".equals(text(inspected.get("resource_type")))
                        || !"upload".equals(text(inspected.get("type")))
                        || !checkpoint.format().equals(text(inspected.get("format")))
                        || number(inspected.get("bytes"), -1) != checkpoint.byteSize()
                        || number(inspected.get("width"), -1) != checkpoint.width()
                        || number(inspected.get("height"), -1) != checkpoint.height()) {
                    throw new IllegalStateException(
                            "Destination identity did not match the durable preparation checkpoint.");
                }
                String root = "https://res.cloudinary.com/" + cloudName + "/image/upload/";
                String encoded = encodePath(checkpoint.destinationPublicId()) + "." + checkpoint.format();
                String url = root + encoded;
                String thumb = root + "c_limit,h_96,w_96/" + encoded;
                String preview = root + "c_limit,h_480,w_480/" + encoded;
                int variantIndex = 0;
                for (String candidate : List.of(url, thumb, preview)) {
                    byte[] bytes = download(candidate);
                    if (variantIndex++ == 0
                            && (checkpoint.contentSha256() == null
                                    || !checkpoint.contentSha256().equals(sha256(bytes)))) {
                        throw new IllegalStateException(
                                "Anonymous destination bytes did not match the prepared content digest.");
                    }
                    if (javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(bytes)) == null) {
                        throw new IllegalStateException("Anonymous original or image variant did not decode.");
                    }
                }
                current = put(
                        current,
                        new Checkpoint(
                                row.mediaId(),
                                row.rowFingerprint(),
                                checkpoint.destinationPublicId(),
                                "VERIFIED",
                                checkpoint.assetId(),
                                checkpoint.contentSha256(),
                                checkpoint.format(),
                                checkpoint.byteSize(),
                                checkpoint.width(),
                                checkpoint.height(),
                                url,
                                thumb,
                                preview));
                writeJournal(journalPath, current);
            }
        }
    }

    public static void apply(
            java.sql.Connection connection,
            Plan plan,
            Journal journal,
            String manifestHash,
            String targetFingerprint,
            UUID operatorId,
            Path journalPath)
            throws Exception {
        try (OperationLock ignored = operationLock(journalPath)) {
            if (plan.formatVersion() != 1 || !plan.targetFingerprint().equals(targetFingerprint)) {
                throw new IllegalStateException("Transition plan format or target fingerprint is stale.");
            }
            requireProviderTarget(plan, requiredCloudName());
            Journal current = requireJournal(plan, journal, manifestHash);
            for (PlanRow row : plan.rows()) {
                Checkpoint checkpoint = checkpoint(current, row.mediaId());
                if (checkpoint == null) {
                    throw new IllegalStateException("All selected rows must be independently verified before cutover.");
                }
                if (!row.approvedNonConfidential())
                    throw new IllegalStateException("The plan contains an unapproved row.");
                UUID transitionId = transitionId(manifestHash, row.mediaId());
                if (isAlreadySwitched(connection, row, checkpoint, transitionId)) {
                    current = put(current, withState(checkpoint, "MEDIA_SWITCHED"));
                    writeJournal(journalPath, current);
                    continue;
                }
                if (!"VERIFIED".equals(checkpoint.state())) {
                    throw new IllegalStateException("All selected rows must be independently verified before cutover.");
                }
                verifySourceRow(connection, row);
                Map<?, ?> inspected = cloudinary()
                        .api()
                        .resource(
                                checkpoint.destinationPublicId(),
                                ObjectUtils.asMap("resource_type", "image", "type", "upload"));
                if (!checkpoint.assetId().equals(text(inspected.get("asset_id")))
                        || !checkpoint.destinationPublicId().equals(text(inspected.get("public_id")))
                        || !"upload".equals(text(inspected.get("type")))) {
                    throw new IllegalStateException("Verified provider destination changed before the Media cutover.");
                }
                connection.setAutoCommit(false);
                try (var statement = connection.prepareStatement(
                        "SELECT apply_media_provider_identity_transition(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                    statement.setObject(1, transitionId);
                    statement.setObject(2, row.mediaId());
                    statement.setLong(3, row.version());
                    statement.setString(4, row.sourcePublicId());
                    statement.setString(5, row.sourceAssetId());
                    statement.setString(6, checkpoint.destinationPublicId());
                    statement.setString(7, checkpoint.assetId());
                    statement.setString(
                            8, "image/" + ("jpg".equals(checkpoint.format()) ? "jpeg" : checkpoint.format()));
                    statement.setLong(9, checkpoint.byteSize());
                    statement.setInt(10, checkpoint.width());
                    statement.setInt(11, checkpoint.height());
                    statement.setObject(12, operatorId);
                    statement.setString(13, manifestHash);
                    statement.setString(14, targetFingerprint);
                    statement.executeQuery().close();
                    connection.commit();
                } catch (Exception error) {
                    connection.rollback();
                    throw error;
                } finally {
                    connection.setAutoCommit(true);
                }
                current = put(current, withState(checkpoint, "MEDIA_SWITCHED"));
                writeJournal(journalPath, current);
            }
        }
    }

    public static void writeManifest(Path path, Plan plan) throws IOException {
        writeJson(path, plan);
    }

    public static Plan readPlan(Path path) throws IOException {
        return JSON.readValue(path.toFile(), Plan.class);
    }

    public static Journal readJournal(Path path, Plan plan, String manifestHash) throws IOException {
        if (!Files.exists(path)) return new Journal(1, plan.targetFingerprint(), manifestHash, List.of());
        Journal journal = JSON.readValue(path.toFile(), Journal.class);
        return requireJournal(plan, journal, manifestHash);
    }

    public static Journal reconcileStatus(
            java.sql.Connection connection, Plan plan, Journal journal, String manifestHash, Path journalPath)
            throws Exception {
        try (OperationLock ignored = operationLock(journalPath)) {
            Journal current = requireJournal(plan, journal, manifestHash);
            for (PlanRow row : plan.rows()) {
                Checkpoint checkpoint = checkpoint(current, row.mediaId());
                if (checkpoint == null) continue;
                boolean switched =
                        isAlreadySwitched(connection, row, checkpoint, transitionId(manifestHash, row.mediaId()));
                if (switched && !"MEDIA_SWITCHED".equals(checkpoint.state())) {
                    current = put(current, withState(checkpoint, "MEDIA_SWITCHED"));
                } else if ("MEDIA_SWITCHED".equals(checkpoint.state()) && !switched) {
                    throw new IllegalStateException(
                            "Journal claims a Media cutover that is absent from the target database.");
                }
            }
            writeJournal(journalPath, current);
            return current;
        }
    }

    private static Journal requireJournal(Plan plan, Journal journal, String hash) {
        if (journal.formatVersion() != 1
                || !journal.targetFingerprint().equals(plan.targetFingerprint())
                || !journal.manifestHash().equals(hash)) {
            throw new IllegalStateException("Transition journal belongs to another manifest or target.");
        }
        return journal;
    }

    private static Cloudinary cloudinary() {
        String cloudName = System.getenv("CLOUDINARY_CLOUD_NAME");
        String apiKey = System.getenv("CLOUDINARY_API_KEY");
        String apiSecret = System.getenv("CLOUDINARY_API_SECRET");
        if (blank(cloudName) || blank(apiKey) || blank(apiSecret)) {
            throw new IllegalStateException("Cloudinary credentials are required only for prepare/verify operations.");
        }
        Cloudinary cloudinary = new Cloudinary(
                ObjectUtils.asMap("cloud_name", cloudName, "api_key", apiKey, "api_secret", apiSecret, "secure", true));
        cloudinary.config.timeout = 30;
        return cloudinary;
    }

    private static String requiredCloudName() {
        String value = System.getenv("CLOUDINARY_CLOUD_NAME");
        if (blank(value)) throw new IllegalStateException("CLOUDINARY_CLOUD_NAME is required.");
        return value;
    }

    private static void requireProviderTarget(Plan plan, String cloudName) {
        if (!plan.providerAccountFingerprint().equals(providerFingerprint(cloudName))) {
            throw new IllegalStateException("Cloudinary target does not match the reviewed transition manifest.");
        }
    }

    private static String providerFingerprint(String cloudName) {
        if (blank(cloudName)) throw new IllegalArgumentException("Cloudinary target name is required.");
        return sha256("cloudinary/" + cloudName);
    }

    private static Map<?, ?> inspectDestination(Cloudinary cloudinary, String publicId) throws Exception {
        try {
            return cloudinary.api().resource(publicId, ObjectUtils.asMap("resource_type", "image", "type", "upload"));
        } catch (Exception error) {
            String message =
                    error.getMessage() == null ? "" : error.getMessage().toLowerCase(java.util.Locale.ROOT);
            if (message.contains("not found") || message.contains("404")) return null;
            throw error;
        }
    }

    static boolean matches(
            Map<?, ?> response, String publicId, CanonicalImage image, String expectedDigest, byte[] destinationBytes) {
        return publicId.equals(text(response.get("public_id")))
                && text(response.get("asset_id")) != null
                && "image".equals(text(response.get("resource_type")))
                && "upload".equals(text(response.get("type")))
                && image.format().equals(text(response.get("format")))
                && number(response.get("bytes"), -1) == image.bytes().length
                && number(response.get("width"), -1) == image.width()
                && number(response.get("height"), -1) == image.height()
                && expectedDigest != null
                && expectedDigest.equals(sha256(image.bytes()))
                && expectedDigest.equals(sha256(destinationBytes));
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static Checkpoint uploadInFlight(PlanRow row, Checkpoint checkpoint, CanonicalImage image) {
        return new Checkpoint(
                row.mediaId(),
                row.rowFingerprint(),
                row.destinationPublicId(),
                "UPLOAD_IN_FLIGHT",
                null,
                sha256(image.bytes()),
                image.format(),
                image.bytes().length,
                image.width(),
                image.height(),
                null,
                null,
                null);
    }

    private static String destinationUrl(String cloudName, String publicId, CanonicalImage image) {
        return "https://res.cloudinary.com/" + cloudName + "/image/upload/" + encodePath(publicId) + "."
                + image.format();
    }

    static boolean uploadPermitted(String checkpointState) {
        return "PLANNED".equals(checkpointState);
    }

    private static Checkpoint prepared(PlanRow row, CanonicalImage image, String assetId) {
        if (assetId == null || assetId.isBlank())
            throw new IllegalStateException("Provider destination asset identity is missing.");
        return new Checkpoint(
                row.mediaId(),
                row.rowFingerprint(),
                row.destinationPublicId(),
                "PREPARED",
                assetId,
                sha256(image.bytes()),
                image.format(),
                image.bytes().length,
                image.width(),
                image.height(),
                null,
                null,
                null);
    }

    private static long number(Object value, long fallback) {
        return value instanceof Number number ? number.longValue() : fallback;
    }

    private static Map<?, ?> inspectSource(Cloudinary cloudinary, String publicId) throws Exception {
        return cloudinary
                .api()
                .resource(publicId, ObjectUtils.asMap("resource_type", "image", "type", "authenticated"));
    }

    static long requireSourceIdentity(PlanRow row, Map<?, ?> response) {
        long version = number(response.get("version"), -1);
        if (!row.sourcePublicId().equals(text(response.get("public_id")))
                || !row.sourceAssetId().equals(text(response.get("asset_id")))
                || !"image".equals(text(response.get("resource_type")))
                || !"authenticated".equals(text(response.get("type")))
                || version < 1) {
            throw new IllegalStateException("Cloudinary source identity did not match the reviewed manifest.");
        }
        return version;
    }

    static URI sourceUrl(Cloudinary cloudinary, String publicId, long version) {
        URI uri = URI.create(cloudinary
                .url()
                .resourceType("image")
                .type("authenticated")
                .version(version)
                .signed(true)
                .generate(publicId));
        if (!"https".equals(uri.getScheme())
                || !"res.cloudinary.com".equals(uri.getHost())
                || uri.getUserInfo() != null) {
            throw new IllegalStateException("Signed source URL did not match the trusted Cloudinary delivery origin.");
        }
        return uri;
    }

    private static byte[] download(String value) throws Exception {
        return download(URI.create(value));
    }

    private static byte[] download(URI uri) throws Exception {
        if (!"https".equals(uri.getScheme())
                || !"res.cloudinary.com".equals(uri.getHost())
                || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("Only the trusted Cloudinary HTTPS origin is accepted.");
        }
        HttpRequest request =
                HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(3)).GET().build();
        HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200
                || !response.headers().firstValue("Content-Type").orElse("").startsWith("image/")) {
            response.body().close();
            throw new IOException("Cloudinary source or anonymous delivery verification failed.");
        }
        try (InputStream input = response.body();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int read; (read = input.read(buffer)) >= 0; ) {
                total += read;
                if (total > MAX_INPUT_BYTES) throw new IOException("Image response exceeded the migration byte limit.");
                output.write(buffer, 0, read);
            }
            if (total == 0) throw new IOException("Cloudinary returned an empty image.");
            return output.toByteArray();
        }
    }

    private static void writeJournal(Path path, Journal journal) throws IOException {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path lockPath = absolute.resolveSibling(absolute.getFileName() + ".lock");
        try (FileChannel lockChannel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                var lock = lockChannel.tryLock()) {
            if (lock == null) throw new IOException("Another transition process holds the journal lock.");
            Path temporary = absolute.resolveSibling(absolute.getFileName() + ".tmp");
            byte[] bytes = JSON.writeValueAsBytes(journal);
            try (FileChannel output = FileChannel.open(
                    temporary,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE)) {
                output.write(java.nio.ByteBuffer.wrap(bytes));
                output.force(true);
            }
            Files.move(temporary, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        }
    }

    private static OperationLock operationLock(Path journalPath) throws IOException {
        if (journalPath == null) throw new IllegalArgumentException("A transition journal path is required.");
        Path absolute = journalPath.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        Path lockPath = absolute.resolveSibling(absolute.getFileName() + ".operation.lock");
        FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        try {
            var lock = channel.tryLock();
            if (lock == null) throw new IOException("Another transition operation holds the journal lock.");
            return new OperationLock(channel, lock);
        } catch (IOException | RuntimeException error) {
            channel.close();
            throw error;
        }
    }

    private static void writeJson(Path path, Object value) throws IOException {
        Path absolute = path.toAbsolutePath();
        Path parent = absolute.getParent();
        if (parent != null) Files.createDirectories(parent);
        JSON.writeValue(absolute.toFile(), value);
    }

    private static Journal put(Journal journal, Checkpoint checkpoint) {
        List<Checkpoint> rows = new ArrayList<>(journal.rows());
        rows.removeIf(row -> row.mediaId().equals(checkpoint.mediaId()));
        rows.add(checkpoint);
        rows.sort(java.util.Comparator.comparing(row -> row.mediaId().toString()));
        return new Journal(journal.formatVersion(), journal.targetFingerprint(), journal.manifestHash(), rows);
    }

    private static Checkpoint checkpoint(Journal journal, UUID id) {
        return journal.rows().stream()
                .filter(row -> row.mediaId().equals(id))
                .findFirst()
                .orElse(null);
    }

    private static Checkpoint withState(Checkpoint checkpoint, String state) {
        return new Checkpoint(
                checkpoint.mediaId(),
                checkpoint.rowFingerprint(),
                checkpoint.destinationPublicId(),
                state,
                checkpoint.assetId(),
                checkpoint.contentSha256(),
                checkpoint.format(),
                checkpoint.byteSize(),
                checkpoint.width(),
                checkpoint.height(),
                checkpoint.url(),
                checkpoint.thumbnailUrl(),
                checkpoint.previewUrl());
    }

    private static UUID transitionId(String manifestHash, UUID mediaId) {
        return UUID.nameUUIDFromBytes((manifestHash + ":" + mediaId).getBytes(StandardCharsets.UTF_8));
    }

    private static String rowHash(
            UUID id,
            long version,
            String publicId,
            String assetId,
            String mediaType,
            long bytes,
            int width,
            int height) {
        return sha256(id + "|" + version + "|" + publicId + "|" + assetId + "|" + mediaType + "|" + bytes + "|" + width
                + "|" + height);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static String encodePath(String value) {
        return java.util.Arrays.stream(value.split("/", -1))
                .map(segment -> java.net.URLEncoder.encode(segment, StandardCharsets.UTF_8)
                        .replace("+", "%20"))
                .collect(java.util.stream.Collectors.joining("/"));
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static void verifySourceRow(java.sql.Connection connection, PlanRow row) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT version, provider_public_id, provider_asset_id, media_type, byte_size, width, height "
                        + "FROM media_assets WHERE id=? AND status='READY' AND scope_type='PLATFORM' "
                        + "AND expected_resource_type='image' AND expected_delivery_type='authenticated'")) {
            statement.setObject(1, row.mediaId());
            try (var result = statement.executeQuery()) {
                if (!result.next()
                        || !row.rowFingerprint()
                                .equals(rowHash(
                                        row.mediaId(),
                                        result.getLong("version"),
                                        result.getString("provider_public_id"),
                                        result.getString("provider_asset_id"),
                                        result.getString("media_type"),
                                        result.getLong("byte_size"),
                                        result.getInt("width"),
                                        result.getInt("height")))) {
                    throw new IllegalStateException("Transition source changed before Media cutover: " + row.mediaId());
                }
            }
        }
    }

    private static boolean isAlreadySwitched(
            java.sql.Connection connection, PlanRow row, Checkpoint checkpoint, UUID transitionId) throws Exception {
        try (var statement = connection.prepareStatement(
                "SELECT a.provider_public_id, a.provider_asset_id, a.expected_delivery_type, a.version, "
                        + "t.old_public_id, t.old_asset_id, t.expected_version "
                        + "FROM media_assets a JOIN media_provider_identity_transition_audit t ON t.media_id=a.id "
                        + "WHERE a.id=? AND t.transition_id=? AND t.switched_at IS NOT NULL")) {
            statement.setObject(1, row.mediaId());
            statement.setObject(2, transitionId);
            try (var result = statement.executeQuery()) {
                return result.next()
                        && checkpoint.destinationPublicId().equals(result.getString(1))
                        && checkpoint.assetId().equals(result.getString(2))
                        && "upload".equals(result.getString(3))
                        && result.getLong(4) == row.version() + 1
                        && row.sourcePublicId().equals(result.getString(5))
                        && row.sourceAssetId().equals(result.getString(6))
                        && result.getLong(7) == row.version();
            }
        }
    }

    public record Plan(
            int formatVersion, String targetFingerprint, String providerAccountFingerprint, List<PlanRow> rows) {}

    public record PlanRow(
            UUID mediaId,
            String scopeType,
            UUID shopId,
            long version,
            String rowFingerprint,
            String sourcePublicId,
            String sourceAssetId,
            String sourceMediaType,
            long sourceByteSize,
            int sourceWidth,
            int sourceHeight,
            boolean approvedNonConfidential,
            String destinationPublicId) {}

    public record Journal(int formatVersion, String targetFingerprint, String manifestHash, List<Checkpoint> rows) {}

    public record Checkpoint(
            UUID mediaId,
            String rowFingerprint,
            String destinationPublicId,
            String state,
            String assetId,
            String contentSha256,
            String format,
            Integer byteSize,
            Integer width,
            Integer height,
            String url,
            String thumbnailUrl,
            String previewUrl) {}

    private record OperationLock(FileChannel channel, java.nio.channels.FileLock lock) implements AutoCloseable {
        @Override
        public void close() throws IOException {
            try {
                lock.release();
            } finally {
                channel.close();
            }
        }
    }
}

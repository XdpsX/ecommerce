package com.ecommerce.media.adapter.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.client.JdbcRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.ecommerce.media.asset.application.model.CanonicalImage;
import com.ecommerce.media.asset.application.model.DirectUploadPolicy;
import com.ecommerce.media.asset.application.model.TrustedProviderInspection;
import com.ecommerce.media.asset.application.port.DirectUploadStorage;
import com.ecommerce.media.asset.application.port.DirectUploadStorage.DiscoveredObject;
import com.ecommerce.media.asset.application.port.DirectUploadStorage.DiscoveryPage;
import com.ecommerce.media.asset.application.port.DirectUploadStorage.SignedUpload;
import com.ecommerce.media.asset.application.port.MediaStorage;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;

@SpringBootTest(
        properties = {
            "media.cleanup.enabled=false",
            "media.direct-upload.enabled=true",
            "CLOUDINARY_CLOUD_NAME=test-cloud",
            "CLOUDINARY_API_KEY=test-key",
            "CLOUDINARY_API_SECRET=test-secret"
        })
@AutoConfigureMockMvc
@Import(IdentityMediaFlowIT.StorageFixtureConfiguration.class)
class IdentityMediaFlowIT {
    private static final String CLIENT_ID = "media-cross-service-it";
    private static final String CLIENT_SECRET = "media-cross-service-client-secret-123";
    private static final String REDIRECT_URI = "http://localhost:4189/callback";
    private static final String USERNAME = "media-cross-service.admin";
    private static final String PASSWORD = "Media-cross-service-password-123!";
    private static final String OWNER_USERNAME = "media-cross-service.owner";
    private static final String OWNER_PASSWORD = "Media-cross-service-owner-123!";
    private static final String FOREIGN_OWNER_USERNAME = "media-cross-service.foreign-owner";
    private static final String FOREIGN_OWNER_PASSWORD = "Media-cross-service-foreign-owner-123!";
    private static final String VERIFIER = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFG";
    private static PostgreSQLContainer postgres;
    private static Process identity;
    private static Process ecommerce;
    private static Path keyFile;
    private static String issuer;
    private static String ecommerceUri;
    private static String identityJdbcUrl;
    private static String mediaJdbcUrl;
    private static String ecommerceJdbcUrl;
    private static String maintenanceJdbcUrl;
    private static String dbUsername;
    private static String dbPassword;

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        startFixture();
        registry.add("spring.datasource.url", () -> mediaJdbcUrl);
        registry.add("spring.datasource.username", () -> dbUsername);
        registry.add("spring.datasource.password", () -> dbPassword);
        registry.add("identity.issuer", () -> issuer);
        registry.add("identity.jwk-set-uri", () -> issuer + "/oauth2/jwks");
        registry.add("media.ecommerce-uri", () -> ecommerceUri);
    }

    @AfterAll
    static void stopFixture() throws Exception {
        if (identity != null) {
            identity.destroy();
            if (!identity.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) identity.destroyForcibly();
        }
        if (ecommerce != null) {
            ecommerce.destroy();
            if (!ecommerce.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) ecommerce.destroyForcibly();
        }
        if (postgres != null) postgres.stop();
        if (keyFile != null) Files.deleteIfExists(keyFile);
    }

    @Test
    void realIdentityPkceTokenAuthorizesMediaAndMissingMediaScopeIsDenied() throws Exception {
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class))
                .isEqualTo("media");
        try (Connection connection = DriverManager.getConnection(identityJdbcUrl, dbUsername, dbPassword);
                var statement = connection.createStatement();
                var result = statement.executeQuery("SELECT current_database()")) {
            assertThat(result.next()).isTrue();
            assertThat(result.getString(1)).isEqualTo("identity");
        }
        String token = authorizeAndExchange("openid media.api");
        byte[] image = png();
        var uploaded = mvc.perform(multipart("/api/admin/media")
                        .file(new MockMultipartFile("file", "image.png", "image/png", image))
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("READY"))
                .andExpect(jsonPath("$.image.id").isNotEmpty())
                .andExpect(jsonPath("$.image.url")
                        .value(startsWith("https://res.cloudinary.com/test-cloud/image/upload/")))
                .andReturn();
        Matcher id = Pattern.compile("\\\"id\\\":\\\"([0-9a-f-]{36})\\\"")
                .matcher(uploaded.getResponse().getContentAsString());
        assertThat(id.find()).isTrue();
        mvc.perform(get("/api/admin/media/{id}", id.group(1)).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());

        String tokenWithoutMediaScope = authorizeAndExchange("openid");
        mvc.perform(get("/api/admin/media/{id}", id.group(1))
                        .header("Authorization", "Bearer " + tokenWithoutMediaScope))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void realShopOwnerTokenNeedsBothResourceAudiencesAndShopMediaPermission() throws Exception {
        String ownerToken = authorizeAndExchange("openid ecommerce.api media.api", OWNER_USERNAME, OWNER_PASSWORD);
        UUID shopId = provisionedShopId;
        assertThat(callEcommerceAccess(shopId, ownerToken)).isEqualTo(204);
        UUID mediaId = createShopMedia(shopId, ownerToken);
        mvc.perform(get("/api/shops/{shopId}/media/{id}", shopId, mediaId)
                        .header("Authorization", "Bearer " + ownerToken))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.id")
                        .value(mediaId.toString()))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.scope")
                        .value("SHOP"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.shopId")
                        .value(shopId.toString()));
        Map<String, Object> assetBeforeRejection = jdbc.queryForMap(
                "SELECT status, version, updated_at, scope_type, shop_id, provider_asset_id FROM media_assets WHERE id = ?",
                mediaId);

        String foreignOwnerToken =
                authorizeAndExchange("openid ecommerce.api media.api", FOREIGN_OWNER_USERNAME, FOREIGN_OWNER_PASSWORD);
        assertThat(callEcommerceAccess(shopId, foreignOwnerToken)).isEqualTo(404);
        mvc.perform(get("/api/shops/{shopId}/media/{id}", shopId, mediaId)
                        .header("Authorization", "Bearer " + foreignOwnerToken))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForMap(
                        "SELECT status, version, updated_at, scope_type, shop_id, provider_asset_id FROM media_assets WHERE id = ?",
                        mediaId))
                .isEqualTo(assetBeforeRejection);

        String missingEcommerceAudience = authorizeAndExchange("openid media.api", OWNER_USERNAME, OWNER_PASSWORD);
        mvc.perform(get("/api/shops/{shopId}/media/{id}", shopId, mediaId)
                        .header("Authorization", "Bearer " + missingEcommerceAudience))
                .andExpect(status().isForbidden());
    }

    private UUID createShopMedia(UUID shopId, String ownerToken) throws Exception {
        var created = mvc.perform(
                        post("/api/shops/{shopId}/media/upload-intents", shopId)
                                .header("Authorization", "Bearer " + ownerToken)
                                .contentType("application/json")
                                .content(
                                        "{\"files\":[{\"clientFileId\":\"shop-image\",\"filename\":\"shop.png\",\"contentType\":\"image/png\",\"sizeBytes\":1000}]}"))
                .andExpect(status().isCreated())
                .andReturn();
        Matcher intentId = Pattern.compile("\\\"intentId\\\":\\\"([0-9a-f-]{36})\\\"")
                .matcher(created.getResponse().getContentAsString());
        assertThat(intentId.find()).isTrue();
        var completed = mvc.perform(post("/api/shops/{shopId}/media/upload-intents/complete", shopId)
                        .header("Authorization", "Bearer " + ownerToken)
                        .contentType("application/json")
                        .content("{\"intentIds\":[\"" + intentId.group(1) + "\"]}"))
                .andExpect(status().isOk())
                .andExpect(
                        org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.items[0].status")
                                .value("READY"))
                .andReturn();
        Matcher mediaId = Pattern.compile("\\\"mediaId\\\":\\\"([0-9a-f-]{36})\\\"")
                .matcher(completed.getResponse().getContentAsString());
        assertThat(mediaId.find()).isTrue();
        return UUID.fromString(mediaId.group(1));
    }

    private static UUID provisionedShopId;

    private int callEcommerceAccess(UUID shopId, String token) throws Exception {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(ecommerceUri + "/api/shops/" + shopId + "/access"))
                .header("Authorization", "Bearer " + token)
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private String authorizeAndExchange(String scope) throws Exception {
        return authorizeAndExchange(scope, USERNAME, PASSWORD);
    }

    private String authorizeAndExchange(String scope, String username, String password) throws Exception {
        CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        String challenge = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII)));
        String authorizeUrl = issuer + "/oauth2/authorize?response_type=code"
                + "&client_id=" + encode(CLIENT_ID) + "&redirect_uri=" + encode(REDIRECT_URI)
                + "&scope=" + encode(scope) + "&state="
                + encode(UUID.randomUUID().toString())
                + "&code_challenge=" + encode(challenge) + "&code_challenge_method=S256";
        HttpResponse<String> authorization = send(
                client, HttpRequest.newBuilder(URI.create(authorizeUrl)).GET().build());
        assertThat(authorization.statusCode()).isEqualTo(302);
        HttpResponse<String> login = send(
                client,
                HttpRequest.newBuilder(URI.create(issuer + "/login")).GET().build());
        Matcher csrf = Pattern.compile("name=\"_csrf\"[^>]*value=\"([^\"]+)\"").matcher(login.body());
        assertThat(csrf.find()).isTrue();
        String loginBody =
                "username=" + encode(username) + "&password=" + encode(password) + "&_csrf=" + encode(csrf.group(1));
        send(
                client,
                HttpRequest.newBuilder(URI.create(issuer + "/login"))
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(loginBody))
                        .build());
        authorization = send(
                client, HttpRequest.newBuilder(URI.create(authorizeUrl)).GET().build());
        URI callback = URI.create(authorization.headers().firstValue("Location").orElseThrow());
        String code = java.util.Arrays.stream(callback.getRawQuery().split("&"))
                .filter(part -> part.startsWith("code="))
                .map(part -> java.net.URLDecoder.decode(part.substring(5), StandardCharsets.UTF_8))
                .findFirst()
                .orElseThrow();
        String form = "grant_type=authorization_code&code=" + encode(code) + "&redirect_uri=" + encode(REDIRECT_URI)
                + "&code_verifier=" + encode(VERIFIER);
        String basic =
                Base64.getEncoder().encodeToString((CLIENT_ID + ":" + CLIENT_SECRET).getBytes(StandardCharsets.UTF_8));
        HttpResponse<String> tokens = send(
                client,
                HttpRequest.newBuilder(URI.create(issuer + "/oauth2/token"))
                        .header("Authorization", "Basic " + basic)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(form))
                        .build());
        assertThat(tokens.statusCode()).isEqualTo(200);
        Matcher accessToken =
                Pattern.compile("\\\"access_token\\\":\\\"([^\\\"]+)\\\"").matcher(tokens.body());
        assertThat(accessToken.find()).isTrue();
        return accessToken.group(1);
    }

    private static HttpResponse<String> send(HttpClient client, HttpRequest request) throws Exception {
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static byte[] png() throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB), "png", bytes);
        return bytes.toByteArray();
    }

    private static synchronized void startFixture() {
        if (identity != null) return;
        try {
            postgres = new PostgreSQLContainer("postgres:18.6");
            postgres.start();
            maintenanceJdbcUrl = postgres.getJdbcUrl();
            dbUsername = postgres.getUsername();
            dbPassword = postgres.getPassword();
            try (Connection connection = DriverManager.getConnection(maintenanceJdbcUrl, dbUsername, dbPassword);
                    Statement statement = connection.createStatement()) {
                statement.execute("CREATE DATABASE identity");
                statement.execute("CREATE DATABASE media");
                statement.execute("CREATE DATABASE ecommerce");
            }
            identityJdbcUrl = databaseUrl("identity");
            mediaJdbcUrl = databaseUrl("media");
            ecommerceJdbcUrl = databaseUrl("ecommerce");
            int port;
            try (ServerSocket socket = new ServerSocket(0)) {
                port = socket.getLocalPort();
            }
            issuer = "http://127.0.0.1:" + port;
            try (ServerSocket socket = new ServerSocket(0)) {
                ecommerceUri = "http://127.0.0.1:" + socket.getLocalPort();
            }
            RSAKey key = new RSAKeyGenerator(2048)
                    .keyID("media-flow-it-key")
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .generate();
            keyFile = Files.createTempFile("media-flow-it-key", ".json");
            Files.writeString(keyFile, new JWKSet(key).toString(false));
            Path jar = Path.of("..", "identity", "target", "identity-0.0.1-SNAPSHOT.jar")
                    .toAbsolutePath()
                    .normalize();
            if (!Files.isRegularFile(jar))
                throw new IllegalStateException("Build the Identity JAR before Media IT: " + jar);
            ProcessBuilder process = new ProcessBuilder("java", "-jar", jar.toString());
            process.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            process.environment().put("IDENTITY_DB_URL", identityJdbcUrl);
            process.environment().put("IDENTITY_DB_USERNAME", dbUsername);
            process.environment().put("IDENTITY_DB_PASSWORD", dbPassword);
            process.environment().put("IDENTITY_PORT", Integer.toString(port));
            process.environment().put("IDENTITY_ISSUER", issuer);
            process.environment().put("IDENTITY_JWK_SET_PATH", keyFile.toString());
            process.environment().put("IDENTITY_ACTIVE_KEY_ID", "media-flow-it-key");
            process.environment().put("IDENTITY_CLIENT_REDIRECT_URIS", REDIRECT_URI);
            identity = process.start();
            awaitIdentity();
            provisionIdentity();
            startEcommerce();
            awaitEcommerce();
            provisionedShopId = provisionShop();
        } catch (Exception exception) {
            if (identity != null) {
                identity.destroyForcibly();
                identity = null;
            }
            if (ecommerce != null) {
                ecommerce.destroyForcibly();
                ecommerce = null;
            }
            if (postgres != null) {
                postgres.stop();
                postgres = null;
            }
            if (keyFile != null) {
                try {
                    Files.deleteIfExists(keyFile);
                } catch (Exception ignored) {
                    // Preserve the fixture startup error.
                }
                keyFile = null;
            }
            throw new IllegalStateException("Could not start the Identity to Media test fixture.", exception);
        }
    }

    private static void awaitIdentity() throws Exception {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (System.nanoTime() < deadline) {
            if (!identity.isAlive()) throw new IllegalStateException("Identity exited before becoming ready.");
            try {
                var response = client.send(
                        HttpRequest.newBuilder(URI.create(issuer + "/.well-known/openid-configuration"))
                                .timeout(Duration.ofSeconds(2))
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() == 200) return;
            } catch (Exception ignored) {
                Thread.sleep(250);
            }
        }
        throw new IllegalStateException("Identity did not become ready within 90 seconds.");
    }

    private static void startEcommerce() throws Exception {
        Path jar = Path.of("..", "ecommerce", "target", "ecommerce-0.0.1-SNAPSHOT.jar")
                .toAbsolutePath()
                .normalize();
        if (!Files.isRegularFile(jar)) {
            throw new IllegalStateException("Build the Ecommerce JAR before Media IT: " + jar);
        }
        int port = URI.create(ecommerceUri).getPort();
        ProcessBuilder process = new ProcessBuilder("java", "-jar", jar.toString());
        process.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
        process.environment().put("ECOMMERCE_DB_URL", ecommerceJdbcUrl);
        process.environment().put("ECOMMERCE_DB_USERNAME", dbUsername);
        process.environment().put("ECOMMERCE_DB_PASSWORD", dbPassword);
        process.environment().put("SERVER_PORT", Integer.toString(port));
        process.environment().put("IDENTITY_ISSUER", issuer);
        process.environment().put("IDENTITY_JWK_SET_URI", issuer + "/oauth2/jwks");
        process.environment().put("ECOMMERCE_MEDIA_URI", "http://127.0.0.1:1");
        ecommerce = process.start();
    }

    private static UUID provisionShop() throws Exception {
        UUID shopId = UUID.randomUUID();
        Instant now = Instant.now();
        try (Connection connection = DriverManager.getConnection(ecommerceJdbcUrl, dbUsername, dbPassword);
                PreparedStatement insert = connection.prepareStatement(
                        "INSERT INTO shops(id,owner_id,name,slug,description,currency,status,visibility,version,created_at,created_by,updated_at,updated_by) VALUES (?, ?, ?, ?, NULL, 'VND', 'PENDING', 'PRIVATE', 0, ?, ?, ?, ?)")) {
            insert.setObject(1, shopId);
            insert.setObject(2, ownerId);
            insert.setString(3, "Media Integration Shop");
            insert.setString(4, "media-integration-" + shopId.toString().substring(0, 8));
            insert.setTimestamp(5, java.sql.Timestamp.from(now));
            insert.setObject(6, ownerId);
            insert.setTimestamp(7, java.sql.Timestamp.from(now));
            insert.setObject(8, ownerId);
            insert.executeUpdate();
        }
        return shopId;
    }

    private static UUID ownerId;

    private static void awaitEcommerce() throws Exception {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + Duration.ofSeconds(90).toNanos();
        while (System.nanoTime() < deadline) {
            if (!ecommerce.isAlive()) throw new IllegalStateException("Ecommerce exited before becoming ready.");
            try {
                var response = client.send(
                        HttpRequest.newBuilder(URI.create(ecommerceUri + "/api/shops/" + UUID.randomUUID() + "/access"))
                                .timeout(Duration.ofSeconds(2))
                                .GET()
                                .build(),
                        HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() == 401) return;
            } catch (Exception ignored) {
                Thread.sleep(250);
            }
        }
        throw new IllegalStateException("Ecommerce did not become ready within 90 seconds.");
    }

    private static void provisionIdentity() throws Exception {
        try (Connection connection = DriverManager.getConnection(identityJdbcUrl, dbUsername, dbPassword);
                PreparedStatement admin = connection.prepareStatement(
                        "INSERT INTO administrators(id, username, display_name, password_hash, enabled) VALUES (?, ?, ?, ?, TRUE)");
                PreparedStatement roleQuery =
                        connection.prepareStatement("SELECT id FROM roles WHERE code = 'SUPER_ADMIN'");
                PreparedStatement roleAssignment = connection.prepareStatement(
                        "INSERT INTO administrator_roles(administrator_id, role_id) VALUES (?, ?)")) {
            UUID administratorId = UUID.randomUUID();
            admin.setObject(1, administratorId);
            admin.setString(2, USERNAME);
            admin.setString(3, "Media Demo");
            admin.setString(
                    4,
                    PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(PASSWORD));
            admin.executeUpdate();
            UUID roleId;
            try (var result = roleQuery.executeQuery()) {
                result.next();
                roleId = result.getObject(1, UUID.class);
            }
            roleAssignment.setObject(1, administratorId);
            roleAssignment.setObject(2, roleId);
            roleAssignment.executeUpdate();
        }
        try (Connection connection = DriverManager.getConnection(identityJdbcUrl, dbUsername, dbPassword);
                PreparedStatement owner = connection.prepareStatement(
                        "INSERT INTO administrators(id, username, display_name, password_hash, enabled) VALUES (?, ?, ?, ?, TRUE)");
                PreparedStatement roleQuery =
                        connection.prepareStatement("SELECT id FROM roles WHERE code = 'SHOP_OWNER'");
                PreparedStatement roleAssignment = connection.prepareStatement(
                        "INSERT INTO administrator_roles(administrator_id, role_id) VALUES (?, ?)")) {
            UUID createdOwnerId = UUID.randomUUID();
            IdentityMediaFlowIT.ownerId = createdOwnerId;
            owner.setObject(1, createdOwnerId);
            owner.setString(2, OWNER_USERNAME);
            owner.setString(3, "Media Shop Owner");
            owner.setString(
                    4,
                    PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(OWNER_PASSWORD));
            owner.executeUpdate();
            UUID roleId;
            try (var result = roleQuery.executeQuery()) {
                result.next();
                roleId = result.getObject(1, UUID.class);
            }
            roleAssignment.setObject(1, createdOwnerId);
            roleAssignment.setObject(2, roleId);
            roleAssignment.executeUpdate();
        }
        try (Connection connection = DriverManager.getConnection(identityJdbcUrl, dbUsername, dbPassword);
                PreparedStatement owner = connection.prepareStatement(
                        "INSERT INTO administrators(id, username, display_name, password_hash, enabled) VALUES (?, ?, ?, ?, TRUE)");
                PreparedStatement roleQuery =
                        connection.prepareStatement("SELECT id FROM roles WHERE code = 'SHOP_OWNER'");
                PreparedStatement roleAssignment = connection.prepareStatement(
                        "INSERT INTO administrator_roles(administrator_id, role_id) VALUES (?, ?)")) {
            UUID foreignOwnerId = UUID.randomUUID();
            owner.setObject(1, foreignOwnerId);
            owner.setString(2, FOREIGN_OWNER_USERNAME);
            owner.setString(3, "Foreign Media Shop Owner");
            owner.setString(
                    4,
                    PasswordEncoderFactories.createDelegatingPasswordEncoder().encode(FOREIGN_OWNER_PASSWORD));
            owner.executeUpdate();
            UUID roleId;
            try (var result = roleQuery.executeQuery()) {
                result.next();
                roleId = result.getObject(1, UUID.class);
            }
            roleAssignment.setObject(1, foreignOwnerId);
            roleAssignment.setObject(2, roleId);
            roleAssignment.executeUpdate();
        }
        var dataSource = new DriverManagerDataSource(identityJdbcUrl, dbUsername, dbPassword);
        RegisteredClient client = RegisteredClient.withId(UUID.randomUUID().toString())
                .clientId(CLIENT_ID)
                .clientSecret(PasswordEncoderFactories.createDelegatingPasswordEncoder()
                        .encode(CLIENT_SECRET))
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(REDIRECT_URI)
                .scope("openid")
                .scope("profile")
                .scope("media.api")
                .scope("ecommerce.api")
                .clientSettings(ClientSettings.builder()
                        .requireProofKey(true)
                        .requireAuthorizationConsent(false)
                        .build())
                .tokenSettings(TokenSettings.builder().reuseRefreshTokens(false).build())
                .build();
        new JdbcRegisteredClientRepository(new JdbcTemplate(dataSource)).save(client);
    }

    private static String databaseUrl(String database) {
        int pathStart = maintenanceJdbcUrl.lastIndexOf('/') + 1;
        int queryStart = maintenanceJdbcUrl.indexOf('?', pathStart);
        String suffix = queryStart < 0 ? "" : maintenanceJdbcUrl.substring(queryStart);
        return maintenanceJdbcUrl.substring(0, pathStart) + database + suffix;
    }

    @TestConfiguration
    static class StorageFixtureConfiguration {
        @Bean
        @Primary
        MediaStorage mediaStorage() {
            return new MediaStorage() {
                @Override
                public String allocateObjectKey(UUID mediaId) {
                    return mediaId.toString();
                }

                @Override
                public StoredAsset upload(String id, CanonicalImage image, String deliveryType) {
                    return new StoredAsset("fixture-asset", id, "image", deliveryType, image.format());
                }

                @Override
                public StoredAsset inspect(String id, String resourceType, String deliveryType) {
                    return new StoredAsset("fixture-asset", id, resourceType, deliveryType, "png");
                }

                @Override
                public DeleteResult delete(String id, String resourceType, String deliveryType) {
                    return DeleteResult.DELETED;
                }
            };
        }

        @Bean
        @Primary
        DirectUploadStorage directUploadStorage() {
            return new DirectUploadStorage() {
                @Override
                public SignedUpload sign(DirectUploadPolicy policy) {
                    return new SignedUpload("https://upload.example.test", Map.of("signature", "fixture"));
                }

                @Override
                public TrustedProviderInspection inspect(
                        String publicId, String resourceType, String deliveryType, Duration timeout) {
                    UUID intentId = UUID.fromString(publicId.substring(publicId.lastIndexOf('/') + 1));
                    return new TrustedProviderInspection(
                            "shop-fixture-asset-" + intentId,
                            publicId,
                            resourceType,
                            deliveryType,
                            "png",
                            100L,
                            4,
                            4,
                            "direct-a1-v1",
                            intentId,
                            100L,
                            4,
                            4,
                            "png",
                            "direct_intent=" + intentId);
                }

                @Override
                public DiscoveryPage discover(
                        String publicIdPrefix,
                        String resourceType,
                        String deliveryType,
                        String nextCursor,
                        int pageSize) {
                    return new DiscoveryPage(List.of(), null);
                }

                @Override
                public void delete(DiscoveredObject object) {}

                @Override
                public boolean verifyNotification(
                        String body, String timestamp, String signature, long toleranceSeconds) {
                    return false;
                }
            };
        }
    }
}

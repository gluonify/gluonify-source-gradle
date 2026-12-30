package io.gluonify.source.security;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.jose4j.jwk.EcJwkGenerator;
import org.jose4j.jwk.EllipticCurveJsonWebKey;
import org.jose4j.jwk.JsonWebKey;
import org.jose4j.jwk.JsonWebKeySet;
import org.jose4j.jws.AlgorithmIdentifiers;
import org.jose4j.jws.JsonWebSignature;
import org.jose4j.jwt.JwtClaims;
import org.jose4j.keys.EllipticCurves;
import org.jose4j.lang.JoseException;

/**
 * A local stand-in for Charm, so that Quarkus OIDC verifies tokens for real in a test: discovery and the public key (ES256) of the platform's realm and of an
 * organization's realm, served over HTTP on the loopback. As with Charm, the issuer a realm announces is a public address, not the one discovery is read at. Only
 * {@code GLUONIFY_SERVICE_CHARM_URL} points at it: every OIDC property stays as {@code application.properties} writes it. One key signs for both realms, so that
 * the issuer is the only difference between two tokens. The key goes through a system property, read in the test's class loader.
 *
 * @author David CABILLIC
 */
public class LocalCharm implements QuarkusTestResourceLifecycleManager {

    /** The issuer announced by the platform's realm. */
    static final String PLATFORM_ISSUER = "https://charm.example/realms/gluonify";

    /** The issuer announced by the realm of the organization acme. */
    static final String ACME_ISSUER = "https://charm.example/realms/org-acme";

    private static final String KEY_PROPERTY = "gluonify.source.test.charm.key";

    private HttpServer server;

    @Override
    public Map<String, String> start() {

        try {
            final EllipticCurveJsonWebKey key = EcJwkGenerator.generateJwk(EllipticCurves.P256);
            key.setKeyId("local-test-key");
            key.setAlgorithm(AlgorithmIdentifiers.ECDSA_USING_P256_CURVE_AND_SHA256);
            System.setProperty(KEY_PROPERTY, key.toJson(JsonWebKey.OutputControlLevel.INCLUDE_PRIVATE));
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
            final String address = "http://127.0.0.1:" + server.getAddress().getPort();
            final String keys = new JsonWebKeySet(key).toJson(JsonWebKey.OutputControlLevel.PUBLIC_ONLY);
            for (final String issuer : List.of(PLATFORM_ISSUER, ACME_ISSUER)) {
                serveRealm(address, issuer, keys);
            }
            server.start();
            return Map.of("GLUONIFY_SERVICE_CHARM_URL", address);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (JoseException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void stop() {

        if (server != null) server.stop(0);
        System.clearProperty(KEY_PROPERTY);
    }

    /**
     * A token signed by the realm's key, valid for five minutes, for this application and with the role that reads the notes.
     *
     * @param issuer the {@code iss} claim, null for a token without one
     * @return the compact token
     */
    static String token(final String issuer) {

        final JwtClaims claims = new JwtClaims();
        if (issuer != null) claims.setIssuer(issuer);
        claims.setSubject("ada");
        claims.setAudience("gluonify-source");
        claims.setIssuedAtToNow();
        claims.setExpirationTimeMinutesInTheFuture(5);
        claims.setGeneratedJwtId();
        claims.setStringListClaim("roles", "source:read");
        try {
            final EllipticCurveJsonWebKey key = (EllipticCurveJsonWebKey) JsonWebKey.Factory.newJwk(System.getProperty(KEY_PROPERTY));
            final JsonWebSignature signature = new JsonWebSignature();
            signature.setPayload(claims.toJson());
            signature.setKey(key.getPrivateKey());
            signature.setKeyIdHeaderValue(key.getKeyId());
            signature.setAlgorithmHeaderValue(key.getAlgorithm());
            return signature.getCompactSerialization();
        } catch (JoseException e) {
            throw new IllegalStateException(e);
        }
    }

    private void serveRealm(final String address, final String issuer, final String keys) {

        final String realm = issuer.substring(issuer.indexOf("/realms/"));
        final String certs = realm + "/protocol/openid-connect/certs";
        final String discovery = "{\"issuer\":\"%s\",\"jwks_uri\":\"%s\"}".formatted(issuer, address + certs);
        server.createContext(realm + "/.well-known/openid-configuration", exchange -> answer(exchange, discovery));
        server.createContext(certs, exchange -> answer(exchange, keys));
    }

    private static void answer(final HttpExchange exchange, final String json) throws IOException {

        final byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}

package io.gluonify.source.security;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The application starts without {@code GLUONIFY_SOURCE_OIDC_ISSUER} nor {@code GLUONIFY_OIDC_ISSUER}, tokens really verified ({@link LocalCharm}): the only
 * issuer accepted is the one Charm announces, and the interface is given no address Charm did not announce to it.
 *
 * @author David CABILLIC
 */
@QuarkusTest
@TestProfile(TokenIssuerTest.NoIssuer.class)
class TokenIssuerTest {

    private static final String NOTES = "/api/notes";

    /**
     * OIDC on (the tests run without it by default), a client for the interface, no issuer.
     *
     * @author David CABILLIC
     */
    public static class NoIssuer implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {

            return Map.of("quarkus.oidc.enabled", "true", "GLUONIFY_SOURCE_OIDC_CLIENT_ID", "source-ui");
        }

        @Override
        public List<TestResourceEntry> testResources() {

            return List.of(new TestResourceEntry(LocalCharm.class));
        }
    }

    @Test
    void theAnnouncedIssuerIsAccepted() {

        given().auth().oauth2(LocalCharm.token(LocalCharm.PLATFORM_ISSUER)).when().get(NOTES).then().statusCode(200);
    }

    @Test
    void anotherIssuerIsRefusedEvenWellSigned() {

        given().auth().oauth2(LocalCharm.token("https://other.example/realms/gluonify")).when().get(NOTES).then().statusCode(401);
        given().auth().oauth2(LocalCharm.token(LocalCharm.ACME_ISSUER)).when().get(NOTES).then().statusCode(401);
    }

    @Test
    void aTokenWithoutIssuerIsRefused() {

        given().auth().oauth2(LocalCharm.token(null)).when().get(NOTES).then().statusCode(401);
    }

    @Test
    void theInterfaceGetsNoEndpointWithoutAKnownPublicAddress() {

        given().when().get("/api/auth-config").then().statusCode(200)
                .body("signInRequired", is(true)).body("clientId", nullValue()).body("authorizationUrl", nullValue());
    }
}

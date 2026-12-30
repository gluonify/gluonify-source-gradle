package io.gluonify.source.security;

import static io.restassured.RestAssured.given;

import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * An application of an organization without an issuer variable: the issuer is the one the organization's realm announces, so its users' tokens are accepted and
 * those of the platform's realm are not.
 *
 * @author David CABILLIC
 */
@QuarkusTest
@TestProfile(TokenIssuerRealmTest.AcmeRealm.class)
class TokenIssuerRealmTest {

    private static final String NOTES = "/api/notes";

    /**
     * OIDC on, the realm of the organization acme, no issuer.
     *
     * @author David CABILLIC
     */
    public static class AcmeRealm implements QuarkusTestProfile {

        @Override
        public Map<String, String> getConfigOverrides() {

            return Map.of("quarkus.oidc.enabled", "true", "GLUONIFY_OIDC_REALM", "org-acme");
        }

        @Override
        public List<TestResourceEntry> testResources() {

            return List.of(new TestResourceEntry(LocalCharm.class));
        }
    }

    @Test
    void theOrganizationsIssuerIsAcceptedAndThePlatformsIsNot() {

        given().auth().oauth2(LocalCharm.token(LocalCharm.ACME_ISSUER)).when().get(NOTES).then().statusCode(200);
        given().auth().oauth2(LocalCharm.token(LocalCharm.PLATFORM_ISSUER)).when().get(NOTES).then().statusCode(401);
    }
}

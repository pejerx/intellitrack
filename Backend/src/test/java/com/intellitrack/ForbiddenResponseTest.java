package com.intellitrack;

import com.intellitrack.entity.User;
import com.intellitrack.repository.UserRepository;
import com.intellitrack.security.JwtTokenProvider;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

/** A real server is required: MockMvc never forwards rejected requests to /error. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
    "spring.datasource.url=jdbc:h2:mem:forbidden;DB_CLOSE_DELAY=-1", "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa","spring.datasource.password=","spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
    "spring.jpa.hibernate.ddl-auto=create-drop","spring.sql.init.mode=never","jwt.secret=test-only-signing-secret-at-least-thirty-two-characters",
    "spring.security.oauth2.client.registration.google.client-id=test-client","spring.security.oauth2.client.registration.google.client-secret=test-secret",
    "ai.api.key=","google.cloud.service-account-json=","google.token-encryption-key=","spring.mail.test-connection=false"
})
@ActiveProfiles("test")
class ForbiddenResponseTest {
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired JwtTokenProvider jwt;

    @Test void wrongRoleGetsForbiddenInsteadOfGoogleRedirect() throws Exception {
        User adviser = users.save(new User("Adviser","Forbidden","forbidden-adviser@test.invalid","hash","adviser"));
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();
        for (String path : new String[]{"/api/groups", "/api/admin/overview", "/api/submissions"}) {
            HttpResponse<String> response = client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                    .header("Authorization", "Bearer " + jwt.generateToken(adviser)).GET().build(), HttpResponse.BodyHandlers.ofString());
            assertEquals(403, response.statusCode(), path + " should be forbidden for an adviser");
            assertTrue(response.headers().firstValue("location").isEmpty(), path + " must not redirect to Google sign-in");
        }
    }
}

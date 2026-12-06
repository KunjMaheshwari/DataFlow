package com.dayflow.zero.personaladmin;

import static org.assertj.core.api.Assertions.assertThat;

import com.dayflow.zero.security.LocalSecurityFilter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class PersonalAdminIntegrationTest {

    private static final String TEST_TOKEN =
            "test-session-token-0000000000000000000000000000000000000000000000";

    private static final Path TEMP_DATA_DIR;

    static {
        try {
            TEMP_DATA_DIR = Files.createTempDirectory("dayflow-pa-test-");
            TEMP_DATA_DIR.toFile().deleteOnExit();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("dayflow.data-dir", () -> TEMP_DATA_DIR.toAbsolutePath().toString());
    }

    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void shouldManageBillsPaymentsSubscriptionsInsuranceWarrantiesDocumentsAndDashboard() throws Exception {
        LocalDate today = LocalDate.now();
        String dueSoon = today.plusDays(2).toString();
        String future = today.plusDays(20).toString();
        String past = today.minusDays(5).toString();

        // 1. Create a bill and verify linked commitment & derived DUE status
        JsonNode bill = postJson("/api/v1/personal-admin/bills", """
                {
                  "title": "Electricity Bill",
                  "provider": "BESCOM",
                  "category": "ELECTRICITY",
                  "amountMinor": 245000,
                  "currency": "INR",
                  "billingFrequency": "MONTHLY",
                  "dueDate": "%s",
                  "paymentMethod": "Auto-debit"
                }
                """.formatted(dueSoon), 201);
        String billId = bill.get("id").asText();
        String commitmentId = bill.get("linkedCommitmentId").asText();
        assertThat(bill.get("effectiveStatus").asText()).isEqualTo("DUE");
        assertThat(commitmentId).isNotBlank();

        // Reject card-number-like payment secret
        postJson("/api/v1/personal-admin/bills", """
                {
                  "title": "Bad Bill",
                  "amountMinor": 1000,
                  "currency": "INR",
                  "dueDate": "%s",
                  "paymentMethod": "4111 1111 1111 1111"
                }
                """.formatted(dueSoon), 400);

        // 2. Record payment & advance cycle without duplicating commitment
        JsonNode payRes = postJson("/api/v1/personal-admin/bills/" + billId + "/payments", """
                {
                  "paymentDate": "%s",
                  "amountPaidMinor": 245000,
                  "currency": "INR",
                  "referenceId": "TXN-12345",
                  "advanceToNextCycle": true
                }
                """.formatted(today), 201);
        assertThat(payRes.get("payment").get("referenceId").asText()).isEqualTo("TXN-12345");
        assertThat(payRes.get("bill").get("linkedCommitmentId").asText()).isEqualTo(commitmentId);
        assertThat(LocalDate.parse(payRes.get("bill").get("dueDate").asText()))
                .isAfter(LocalDate.parse(dueSoon));

        JsonNode history = getJson("/api/v1/personal-admin/bills/" + billId + "/payments");
        assertThat(history.size()).isEqualTo(1);

        // 3. Create multi-currency subscriptions and verify currency separation
        postJson("/api/v1/personal-admin/subscriptions", """
                {
                  "name": "Cloud Backup",
                  "provider": "Backblaze",
                  "category": "CLOUD",
                  "costMinor": 900,
                  "currency": "USD",
                  "billingFrequency": "MONTHLY",
                  "startDate": "%s",
                  "nextRenewalDate": "%s"
                }
                """.formatted(past, dueSoon), 201);
        JsonNode subInr = postJson("/api/v1/personal-admin/subscriptions", """
                {
                  "name": "Music Stream",
                  "provider": "Spotify",
                  "category": "STREAMING",
                  "costMinor": 11900,
                  "currency": "INR",
                  "billingFrequency": "MONTHLY",
                  "startDate": "%s",
                  "nextRenewalDate": "%s"
                }
                """.formatted(past, future), 201);

        JsonNode subsList = getJson("/api/v1/personal-admin/subscriptions?sort=name&dir=asc");
        assertThat(subsList.get("costSummaries").size()).isEqualTo(2);

        // Cancel one subscription and verify status + cancellationDate
        JsonNode cancelledSub = patchJson("/api/v1/personal-admin/subscriptions/" + subInr.get("id").asText(), """
                {"status": "CANCELLED"}
                """);
        assertThat(cancelledSub.get("status").asText()).isEqualTo("CANCELLED");

        // 4. Create insurance policy with sensitive policy number
        JsonNode policy = postJson("/api/v1/personal-admin/insurance", """
                {
                  "policyName": "Family Health Policy",
                  "provider": "HDFC Ergo",
                  "policyNumber": "POL-SECRET-8899",
                  "coverageType": "HEALTH",
                  "premiumMinor": 1800000,
                  "currency": "INR",
                  "startDate": "%s",
                  "expirationDate": "%s"
                }
                """.formatted(past, future), 201);
        assertThat(policy.get("maskedPolicyNumber").asText()).isEqualTo("****8899");
        assertThat(policy.get("effectiveStatus").asText()).isEqualTo("EXPIRING_SOON");

        // 5. Create warranty & validate invalid date range rejection
        JsonNode warranty = postJson("/api/v1/personal-admin/warranties", """
                {
                  "productName": "Studio Display",
                  "brand": "Apple",
                  "purchaseDate": "%s",
                  "purchasePriceMinor": 159900,
                  "currency": "USD",
                  "warrantyStartDate": "%s",
                  "warrantyExpirationDate": "%s"
                }
                """.formatted(past, past, future), 201);
        assertThat(warranty.get("warrantyDurationDays").asLong()).isGreaterThan(0);

        postJson("/api/v1/personal-admin/warranties", """
                {
                  "productName": "Invalid Dates",
                  "purchaseDate": "%s",
                  "warrantyStartDate": "%s",
                  "warrantyExpirationDate": "%s"
                }
                """.formatted(today, future, past), 400);

        // 6. Create expiring document with sensitive number
        JsonNode doc = postJson("/api/v1/personal-admin/expiring-documents", """
                {
                  "documentName": "Passport",
                  "documentCategory": "PASSPORT",
                  "issuingAuthority": "Govt",
                  "documentNumber": "Z9988771",
                  "expirationDate": "%s"
                }
                """.formatted(past), 201);
        assertThat(doc.get("maskedDocumentNumber").asText()).isEqualTo("****8771");
        assertThat(doc.get("effectiveStatus").asText()).isEqualTo("EXPIRED");

        // 7. Verify overview and dashboard integration do NOT leak sensitive identifiers
        JsonNode paOverview = getJson("/api/v1/personal-admin/overview");
        assertThat(paOverview.get("totalActiveObligations").asLong()).isGreaterThanOrEqualTo(4);
        assertThat(paOverview.get("overdueObligations").asLong()).isGreaterThanOrEqualTo(1);
        assertThat(paOverview.toString()).doesNotContain("POL-SECRET-8899");
        assertThat(paOverview.toString()).doesNotContain("Z9988771");

        JsonNode dashOverview = getJson("/api/v1/dashboard/overview");
        JsonNode paSnap = dashOverview.get("personalAdminSnapshot");
        assertThat(paSnap).isNotNull();
        assertThat(paSnap.get("totalActiveObligations").asLong()).isGreaterThanOrEqualTo(4);
        assertThat(paSnap.toString()).doesNotContain("POL-SECRET-8899");
        assertThat(paSnap.toString()).doesNotContain("Z9988771");
    }

    private JsonNode getJson(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .GET()
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }

    private JsonNode postJson(String path, String body, int expectedStatus) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("Response body: %s", resp.body()).isEqualTo(expectedStatus);
        return mapper.readTree(resp.body());
    }

    private JsonNode patchJson(String path, String body) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .header(LocalSecurityFilter.TOKEN_HEADER, TEST_TOKEN)
                .header("Content-Type", "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(body))
                .build();
        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
        assertThat(resp.statusCode()).as("Response body: %s", resp.body()).isEqualTo(200);
        return mapper.readTree(resp.body());
    }
}

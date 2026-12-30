package dev.langchain4j.cdi.example.advisor;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.equalTo;

import io.quarkus.test.junit.QuarkusTest;
import io.restassured.http.ContentType;
import org.junit.jupiter.api.Test;

@QuarkusTest
class RentalAdvisorTest {

    @Test
    void anInquiryRunsTheWorkflowAndGetsItsAdvice() {
        given().contentType(ContentType.TEXT)
                .body("a week in the mountains with two kids")
                .when()
                .post("/advice")
                .then()
                .statusCode(200)
                .body(equalTo("A family car, for a week in the mountains with two kids"));
    }

    @Test
    void theDecisionStopsTheWorkflowOfAnEmptyInquiry() {
        given().contentType(ContentType.TEXT)
                .body("   ")
                .when()
                .post("/advice")
                .then()
                .statusCode(400);
    }
}

package com.ddashekov.cist2ics;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_OCTET_STREAM;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.GET;

@DisplayName("CistClient")
class CistClientTest {

    private static final String PRIMARY = "https://primary.test/tt";
    private static final String FALLBACK = "https://fallback.test/tt";

    private MockRestServiceServer server;
    private CistClient client;

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CistClient(builder, PRIMARY, FALLBACK);
    }

    @Test
    @DisplayName("decode a windows-1251 body from the primary host")
    void primaryHost() {
        server.expect(requestTo(PRIMARY + "/P_API_FACULTIES_JSON"))
              .andExpect(method(GET))
              .andRespond(withSuccess(Fixtures.bytes("faculties.json"), APPLICATION_OCTET_STREAM));

        var body = client.fetchFaculties();

        assertThat(body).contains("Харківський Національний Університет Радіоелектроніки");
        server.verify();
    }

    @Test
    @DisplayName("send the teacher CSV request with the teacher ID, no department, and CIST dates")
    void teacherCsvRequest() {
        server.expect(requestTo(org.hamcrest.Matchers.startsWith(
                      PRIMARY + "/WEB_IAS_TT_GNR_RASP.GEN_TEACHER_KAF_RASP?")))
              .andExpect(queryParam("ATypeDoc", "3"))
              .andExpect(queryParam("Aid_sotr", "393"))
              .andExpect(queryParam("Aid_kaf", "0"))
              .andExpect(queryParam("ADateStart", "01.09.2026"))
              .andExpect(queryParam("ADateEnd", "31.08.2027"))
              .andExpect(queryParam("AMultiWorkSheet", "0"))
              .andRespond(withSuccess(Fixtures.bytes("teacher-393.csv"), APPLICATION_OCTET_STREAM));

        var csv = client.fetchTeacherCsv(393, LocalDate.of(2026, 9, 1), LocalDate.of(2027, 8, 31));

        assertThat(csv).startsWith("\"Тема\",\"Дата начала\"");
        server.verify();
    }

    @Test
    @DisplayName("use the fallback host when the primary host returns 5xx")
    void fallbackOnServerError() {
        server.expect(requestTo(PRIMARY + "/P_API_PODR_JSON")).andRespond(withServerError());
        server.expect(requestTo(FALLBACK + "/P_API_PODR_JSON"))
              .andRespond(withSuccess("{\"university\":{}}", APPLICATION_OCTET_STREAM));

        assertThat(client.fetchStructure()).isEqualTo("{\"university\":{}}");
        server.verify();
    }

    @Test
    @DisplayName("use the fallback host when the primary host does not connect")
    void fallbackOnNetworkError() {
        server.expect(requestTo(PRIMARY + "/P_API_PODR_JSON"))
              .andRespond(withException(new IOException("Connection timed out")));
        server.expect(requestTo(FALLBACK + "/P_API_PODR_JSON"))
              .andRespond(withSuccess("{}", APPLICATION_OCTET_STREAM));

        assertThat(client.fetchStructure()).isEqualTo("{}");
        server.verify();
    }

    @Test
    @DisplayName("use the fallback host on an Oracle backend error")
    void fallbackOnOracleError() {
        server.expect(requestTo(PRIMARY + "/P_API_PODR_JSON"))
              .andRespond(withSuccess("ORA-06502: PL/SQL: numeric or value error", APPLICATION_OCTET_STREAM));
        server.expect(requestTo(FALLBACK + "/P_API_PODR_JSON"))
              .andRespond(withSuccess("{}", APPLICATION_OCTET_STREAM));

        assertThat(client.fetchStructure()).isEqualTo("{}");
        server.verify();
    }

    @Test
    @DisplayName("throw CistUnavailableException when both hosts fail")
    void bothHostsDown() {
        server.expect(requestTo(PRIMARY + "/P_API_PODR_JSON")).andRespond(withServerError());
        server.expect(requestTo(FALLBACK + "/P_API_PODR_JSON"))
              .andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.fetchStructure())
                .isInstanceOf(CistUnavailableException.class)
                .satisfies(e -> assertThat(e.getSuppressed()).hasSize(1));
        server.verify();
    }

    @Test
    @DisplayName("do not use the fallback host on a 4xx status")
    void noFallbackOnClientError() {
        server.expect(requestTo(PRIMARY + "/P_API_PODR_JSON")).andRespond(withStatus(HttpStatus.NOT_FOUND));
        server.expect(never(), requestTo(FALLBACK + "/P_API_PODR_JSON"));

        assertThatThrownBy(() -> client.fetchStructure()).isInstanceOf(CistUnavailableException.class);
        server.verify();
    }
}

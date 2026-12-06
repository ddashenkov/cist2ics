package com.ddashekov.cist2ics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.ZonedDateTime;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ConverterController.class)
@Import(IcsSerializer.class)
@DisplayName("ConverterController")
class ConverterControllerTest {

    private static final String PATH = "/teacher/calendar.ics";
    private static final Calendar CALENDAR = new Calendar("Дорошенко В. О.", List.of(
            new Event("ВМ Лк",
                      ZonedDateTime.of(2026, 9, 21, 11, 15, 0, 0, CalendarConverter.KYIV),
                      ZonedDateTime.of(2026, 9, 21, 12, 50, 0, 0, CalendarConverter.KYIV),
                      "ВМ Лк DL КІУКІу-26-1")));

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private CalendarService calendars;

    @Test
    @DisplayName("return the calendar for URL-encoded Cyrillic names")
    void ok() throws Exception {
        when(calendars.calendar("ITM", "ВМ", "Дорошенко В. О.")).thenReturn(CALENDAR);

        // A URI object is not encoded again by MockMvc, like a real calendar client request.
        mvc.perform(get(URI.create(PATH + "?faculty=ITM&department=%D0%92%D0%9C"
                            + "&teacher=%D0%94%D0%BE%D1%80%D0%BE%D1%88%D0%B5%D0%BD%D0%BA%D0%BE"
                            + "%20%D0%92.%20%D0%9E.")))
           .andExpect(status().isOk())
           .andExpect(header().string("Content-Type", "text/calendar;charset=UTF-8"))
           .andExpect(header().string("Content-Disposition", startsWith("inline")))
           .andExpect(header().string("ETag", "W/\"" + CALENDAR.hash() + "\""))
           .andExpect(content().encoding(StandardCharsets.UTF_8))
           .andExpect(content().string(containsString("SUMMARY:ВМ Лк")));
    }

    @Test
    @DisplayName("answer 304 when the entity tag matches")
    void notModified() throws Exception {
        when(calendars.calendar("a", "b", "c")).thenReturn(CALENDAR);

        mvc.perform(get(PATH).param("faculty", "a").param("department", "b").param("teacher", "c")
                             .header("If-None-Match", "W/\"" + CALENDAR.hash() + "\""))
           .andExpect(status().isNotModified());
    }

    @Test
    @DisplayName("answer 400 on a missing or blank parameter")
    void badRequest() throws Exception {
        mvc.perform(get(PATH).param("faculty", "a").param("department", "b"))
           .andExpect(status().isBadRequest());
        mvc.perform(get(PATH).param("faculty", "a").param("department", " ").param("teacher", "c"))
           .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("answer 404 with the level that does not match")
    void notFound() throws Exception {
        when(calendars.calendar("a", "b", "Немає"))
                .thenThrow(new TeacherNotFoundException("teacher", "Немає"));

        mvc.perform(get(PATH).param("faculty", "a").param("department", "b").param("teacher", "Немає")
                             .header("Accept", "text/calendar"))
           .andExpect(status().isNotFound())
           .andExpect(content().string("Unknown teacher: \"Немає\"."));
    }

    @Test
    @DisplayName("answer 502 when CIST is unavailable")
    void badGateway() throws Exception {
        when(calendars.calendar("a", "b", "c")).thenThrow(new CistUnavailableException("down"));

        mvc.perform(get(PATH).param("faculty", "a").param("department", "b").param("teacher", "c"))
           .andExpect(status().isBadGateway());
    }
}

package com.ddashekov.cist2ics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("CalendarConverter")
class CalendarConverterTest {

    private static final String HEADER = "\"Тема\",\"Дата начала\",\"Время начала\",\"Дата завершения\","
            + "\"Время завершения\",\"Ежедневное событие\",\"Оповещение вкл/выкл\",\"Дата оповещения\","
            + "\"Время оповещения\",\"В это время\",\"Важность\",\"Описание\",\"Пометка\"";

    @Test
    @DisplayName("parse every lesson of the real CIST export")
    void realExport() {
        var calendar = CalendarConverter.parse(Fixtures.text("teacher-393.csv"), "Дорошенко В. О.");

        assertThat(calendar.title()).isEqualTo("Дорошенко В. О.");
        assertThat(calendar.events()).hasSize(93);
        var lesson = lessonAt(calendar, kyiv(2026, 9, 21, 11, 15));
        assertThat(lesson.title()).isEqualTo("ВМ Лк");
        assertThat(lesson.details()).isEqualTo("ВМ Лк DL КІУКІу-26-1;КІУКІу-26-2");
        assertThat(lesson.end()).isEqualTo(kyiv(2026, 9, 21, 12, 50));
    }

    @Test
    @DisplayName("keep the Kyiv local time on both sides of the DST change")
    void daylightSavingTime() {
        var calendar = CalendarConverter.parse(Fixtures.text("teacher-393.csv"), "T");

        var summer = lessonAt(calendar, kyiv(2026, 9, 21, 11, 15)).start();
        var winter = lessonAt(calendar, kyiv(2026, 11, 2, 11, 15)).start();
        assertThat(summer.getOffset()).isEqualTo(ZoneOffset.ofHours(3));
        assertThat(winter.getOffset()).isEqualTo(ZoneOffset.ofHours(2));
    }

    @Test
    @DisplayName("return no events for a header-only body")
    void headerOnly() {
        assertThat(CalendarConverter.parse(HEADER + "\r", "T").events()).isEmpty();
        assertThat(CalendarConverter.parse("", "T").events()).isEmpty();
    }

    @Test
    @DisplayName("skip a line with a bad date")
    void badDate() {
        var csv = HEADER + "\r"
                + "\"x - ВМ Лк\",\"2026-09-21\",\"11:15:00\",\"21.09.2026\",\"12:50:00\","
                + "\"Ложь\",\"Истина\",\"21.09.2026\",\"11:10:00\",\"2\",\"Обычная\",\"ВМ Лк\",\"Обычный\"\r"
                + "\"x - ВМ Пз\",\"22.09.2026\",\"11:15:00\",\"22.09.2026\",\"12:50:00\","
                + "\"Ложь\",\"Истина\",\"22.09.2026\",\"11:10:00\",\"2\",\"Обычная\",\"ВМ Пз\",\"Обычный\"\r";

        var events = CalendarConverter.parse(csv, "T").events();

        assertThat(events).singleElement().extracting(Event::title).isEqualTo("ВМ Пз");
    }

    @Test
    @DisplayName("reject a CSV without the expected columns")
    void unexpectedFormat() {
        assertThatThrownBy(() -> CalendarConverter.parse("<html>maintenance</html>", "T"))
                .isInstanceOf(CistUnavailableException.class);
    }

    @Test
    @DisplayName("request the current academic year")
    void academicYear() {
        var directory = mock(TeacherDirectory.class);
        var cist = mock(CistClient.class);
        when(directory.find("ITM", "ВМ", "Дорошенко В. О."))
                .thenReturn(new TeacherRef(393, 4, "Дорошенко В. О."));
        var from = LocalDate.of(2026, 9, 1);
        var to = LocalDate.of(2027, 8, 31);
        when(cist.fetchTeacherCsv(393, from, to)).thenReturn(Fixtures.text("teacher-393.csv"));
        var clock = Clock.fixed(Instant.parse("2026-11-04T10:00:00Z"), ZoneOffset.UTC);
        var converter = new CalendarConverter(directory, cist, clock);

        var calendar = converter.fetchCalendar("ITM", "ВМ", "Дорошенко В. О.");

        assertThat(calendar.events()).hasSize(93);
        verify(cist).fetchTeacherCsv(393, from, to);
    }

    @Test
    @DisplayName("start the next academic year on 1 September in Kyiv time")
    void academicYearBoundary() {
        var directory = mock(TeacherDirectory.class);
        var cist = mock(CistClient.class);
        when(directory.find("a", "b", "c")).thenReturn(new TeacherRef(1, 2, "c"));
        var from = LocalDate.of(2027, 9, 1);
        var to = LocalDate.of(2028, 8, 31);
        when(cist.fetchTeacherCsv(1, from, to)).thenReturn("");
        // 2027-08-31T21:00Z is 00:00 on 1 September in Kyiv (UTC+3), but still 31 August in UTC.
        var clock = Clock.fixed(Instant.parse("2027-08-31T21:00:00Z"), ZoneOffset.UTC);

        new CalendarConverter(directory, cist, clock).fetchCalendar("a", "b", "c");

        verify(cist).fetchTeacherCsv(1, from, to);
    }

    private static Event lessonAt(Calendar calendar, ZonedDateTime start) {
        return calendar.events().stream()
                       .filter(e -> e.start().equals(start))
                       .findFirst()
                       .orElseThrow(() -> new AssertionError("No lesson at " + start));
    }

    private static ZonedDateTime kyiv(int year, int month, int day, int hour, int minute) {
        return ZonedDateTime.of(year, month, day, hour, minute, 0, 0, CalendarConverter.KYIV);
    }
}

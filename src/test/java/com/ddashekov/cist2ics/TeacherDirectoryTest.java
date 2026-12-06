package com.ddashekov.cist2ics;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("TeacherDirectory")
class TeacherDirectoryTest {

    private static final Instant NOW = Instant.parse("2026-11-04T10:00:00Z");

    private CistClient cist;
    private MutableClock clock;
    private TeacherDirectory directory;

    @BeforeEach
    void setUp() {
        cist = mock(CistClient.class);
        when(cist.fetchFaculties()).thenReturn(Fixtures.text("faculties.json"));
        when(cist.fetchStructure()).thenReturn(Fixtures.text("podr.json"));
        clock = new MutableClock(NOW);
        directory = new TeacherDirectory(cist, new ObjectMapper(), clock, Duration.ofHours(24));
    }

    @Test
    @DisplayName("find a teacher by short names")
    void shortNames() {
        var ref = directory.find("ITM", "ВМ", "Дорошенко В. О.");

        assertThat(ref).isEqualTo(new TeacherRef(393, 4, "Дорошенко В. О."));
    }

    @Test
    @DisplayName("find a teacher by full names")
    void fullNames() {
        var ref = directory.find("Факультет інформаційно - аналітичних технологій та менеджменту",
                                 "Кафедра вищої математики",
                                 "Дорошенко Володимир Олексійович");

        assertThat(ref).isEqualTo(new TeacherRef(393, 4, "Дорошенко В. О."));
    }

    @Test
    @DisplayName("ignore the case, extra spaces, and spaces after initials")
    void normalizedInput() {
        var ref = directory.find(" itm ", "вм", "дорошенко  В.О.");

        assertThat(ref.teacherId()).isEqualTo(393);
    }

    @Test
    @DisplayName("find a faculty that the raw JSON nests inside another faculty")
    void nestedFaculty() {
        // In the raw P_API_PODR_JSON, the faculty КН is nested inside the previous faculty.
        var ref = directory.find("КН", "ПІ", "Бабій А. С.");

        assertThat(ref).isEqualTo(new TeacherRef(5712051, 118, "Бабій А. С."));
    }

    @Test
    @DisplayName("treat apostrophe variants as equal")
    void apostrophes() {
        // CIST stores "Юр’Єв" with U+2019. The input uses an ASCII apostrophe.
        var ref = directory.find("КН", "Кафедра інформаційних управляючих систем", "Юр'єв І. О.");

        assertThat(ref.teacherId()).isEqualTo(5047007);
    }

    @Test
    @DisplayName("treat Latin look-alike letters as Cyrillic")
    void latinLookAlikes() {
        // CIST stores the department "ШI" with a Latin I. The input uses a Cyrillic І.
        var ref = directory.find("КН", "ШІ", "Аврунін О. Г.");

        assertThat(ref).isEqualTo(new TeacherRef(1697, 669, "Аврунін О. Г."));
    }

    @Test
    @DisplayName("select the department when a teacher works in several departments")
    void teacherInSeveralDepartments() {
        var first = directory.find("АКІТС", "КІТАР", "Євсєєв В. В.");
        var second = directory.find("АКІТС", "КІТАРБІ", "Євсєєв В. В.");

        assertThat(first.teacherId()).isEqualTo(second.teacherId());
        assertThat(first.departmentId()).isEqualTo(338);
        assertThat(second.departmentId()).isEqualTo(2004);
    }

    @Test
    @DisplayName("name the level that does not match")
    void notFound() {
        assertThatThrownBy(() -> directory.find("Немає", "ВМ", "Дорошенко В. О."))
                .isInstanceOf(TeacherNotFoundException.class)
                .hasMessageContaining("faculty");
        assertThatThrownBy(() -> directory.find("ITM", "Немає", "Дорошенко В. О."))
                .isInstanceOf(TeacherNotFoundException.class)
                .hasMessageContaining("department");
        assertThatThrownBy(() -> directory.find("ITM", "ВМ", "Немає"))
                .isInstanceOf(TeacherNotFoundException.class)
                .hasMessageContaining("teacher");
    }

    @Test
    @DisplayName("find teachers in a child department")
    void childDepartment() {
        when(cist.fetchFaculties()).thenReturn("""
                {"university":{"faculties":[{"id":1,"short_name":"Ф","full_name":"Факультет"}]}}""");
        when(cist.fetchStructure()).thenReturn("""
                {"university":{"faculties":[{"id":1,"short_name":"Ф","full_name":"Факультет","departments":[
                {"id":10,"short_name":"К","full_name":"Кафедра","departments":[
                {"id":11,"short_name":"Л","full_name":"Лабораторія","teachers":[
                {"id":100,"short_name":"Іваненко І. І.","full_name":"Іваненко Іван Іванович"}]}]}]}]}}""");

        var ref = directory.find("Ф", "Л", "Іваненко І. І.");

        assertThat(ref).isEqualTo(new TeacherRef(100, 11, "Іваненко І. І."));
    }

    @Test
    @DisplayName("load the directory once during its lifetime")
    void cachesDirectory() {
        directory.find("ITM", "ВМ", "Дорошенко В. О.");
        directory.find("КН", "ПІ", "Бабій А. С.");
        verify(cist, times(1)).fetchStructure();

        clock.advance(Duration.ofHours(25));
        directory.find("ITM", "ВМ", "Дорошенко В. О.");
        verify(cist, times(2)).fetchStructure();
    }

    @Test
    @DisplayName("keep the last good directory when CIST fails on a refresh")
    void keepsDirectoryOnFailure() {
        directory.find("ITM", "ВМ", "Дорошенко В. О.");
        when(cist.fetchStructure()).thenThrow(new CistUnavailableException("down"));
        clock.advance(Duration.ofHours(25));

        assertThat(directory.find("ITM", "ВМ", "Дорошенко В. О.").teacherId()).isEqualTo(393);
    }

    @Test
    @DisplayName("throw CistUnavailableException when CIST fails on the first load")
    void failsWithoutDirectory() {
        when(cist.fetchStructure()).thenThrow(new CistUnavailableException("down"));

        assertThatThrownBy(() -> directory.find("ITM", "ВМ", "Дорошенко В. О."))
                .isInstanceOf(CistUnavailableException.class);
    }

    private static final class MutableClock extends Clock {

        private final AtomicReference<Instant> now;

        private MutableClock(Instant now) {
            this.now = new AtomicReference<>(now);
        }

        void advance(Duration duration) {
            now.updateAndGet(i -> i.plus(duration));
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }
}

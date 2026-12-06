package com.ddashekov.cist2ics;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("CalendarService")
class CalendarServiceTest {

    private static final Calendar CALENDAR = new Calendar("T", List.of());

    private final CalendarConverter converter = mock(CalendarConverter.class);

    @Test
    @DisplayName("fetch a fresh calendar only once")
    void freshCache() {
        when(converter.fetchCalendar("ITM", "ВМ", "Дорошенко В. О.")).thenReturn(CALENDAR);
        var service = new CalendarService(converter, Duration.ofHours(1), Duration.ofDays(7));

        service.calendar("ITM", "ВМ", "Дорошенко В. О.");
        // Normalized names give the same cache key.
        var second = service.calendar("itm", "вм", "Дорошенко В.О.");

        assertThat(second).isSameAs(CALENDAR);
        verify(converter, times(1)).fetchCalendar("ITM", "ВМ", "Дорошенко В. О.");
    }

    @Test
    @DisplayName("serve the stale calendar when CIST fails")
    void staleOnFailure() {
        when(converter.fetchCalendar("a", "b", "c"))
                .thenReturn(CALENDAR)
                .thenThrow(new CistUnavailableException("down"));
        var service = new CalendarService(converter, Duration.ZERO, Duration.ofDays(7));

        service.calendar("a", "b", "c");

        assertThat(service.calendar("a", "b", "c")).isSameAs(CALENDAR);
        verify(converter, times(2)).fetchCalendar("a", "b", "c");
    }

    @Test
    @DisplayName("throw when CIST fails and no stale calendar exists")
    void failureWithoutStale() {
        when(converter.fetchCalendar("a", "b", "c")).thenThrow(new CistUnavailableException("down"));
        var service = new CalendarService(converter, Duration.ofHours(1), Duration.ofDays(7));

        assertThatThrownBy(() -> service.calendar("a", "b", "c"))
                .isInstanceOf(CistUnavailableException.class);
    }

    @Test
    @DisplayName("do not hide an unknown teacher behind a stale calendar")
    void notFoundIsNotStale() {
        when(converter.fetchCalendar("a", "b", "c"))
                .thenReturn(CALENDAR)
                .thenThrow(new TeacherNotFoundException("teacher", "c"));
        var service = new CalendarService(converter, Duration.ZERO, Duration.ofDays(7));
        service.calendar("a", "b", "c");

        assertThatThrownBy(() -> service.calendar("a", "b", "c"))
                .isInstanceOf(TeacherNotFoundException.class);
    }
}

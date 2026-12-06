package com.ddashekov.cist2ics;

import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Raw CIST responses, recorded live.
 *
 * <ul>
 *     <li>{@code podr.json}, {@code faculties.json}: 2026-11-04.
 *     <li>{@code teacher-393.csv}: 2026-11-07, teacher 393 with {@code Aid_kaf=0},
 *         from 01.09.2026 to 31.08.2027.
 * </ul>
 */
final class Fixtures {

    private Fixtures() {
    }

    static byte[] bytes(String name) {
        try (var in = Fixtures.class.getResourceAsStream("/cist/" + name)) {
            if (in == null) {
                throw new IllegalArgumentException("No fixture " + name);
            }
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Returns the fixture decoded as {@link CistClient} decodes it.
     */
    static String text(String name) {
        return new String(bytes(name), CistClient.CIST_CHARSET);
    }
}

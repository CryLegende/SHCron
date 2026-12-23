package org.Cry_Legende.sHCron.core;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class NextTest {

    private static final ZoneId PARIS = ZoneId.of("Europe/Paris");

    private static ZonedDateTime at(String iso) {
        return ZonedDateTime.of(LocalDateTime.parse(iso), PARIS);
    }

    private static ZonedDateTime next(String cron, String from) {
        return CronExpression.parse(cron).next(at(from));
    }

    @Test
    void nextRun() {
        assertEquals(at("2026-12-24T05:55"), next("55 5 * * *", "2026-12-23T18:00"));
        assertEquals(at("2026-12-23T05:55"), next("55 5 * * *", "2026-12-23T05:54:59"));
        // la minute en cours est déjà passée pour le moteur
        assertEquals(at("2026-12-24T05:55"), next("55 5 * * *", "2026-12-23T05:55:10"));
        assertEquals(at("2026-12-25T03:00"), next("0 3 */4 * *", "2026-12-23T18:00"));
        assertEquals(at("2026-12-28T20:00"), next("0 20 * * MON", "2026-12-23T18:00"));
        assertEquals(at("2028-02-29T00:00"), next("0 0 29 2 *", "2026-12-23T18:00"));
        assertEquals(at("2027-01-01T00:00"), next("@yearly", "2026-12-31T23:59"));
        assertNull(next("0 0 30 2 *", "2026-12-23T18:00"));
    }

    @Test
    void summerTimeGapIsSkipped() {
        assertEquals(at("2027-03-29T02:30"), next("30 2 * * *", "2027-03-28T00:00"));
    }

    @Test
    void commandNames() {
        assertEquals("tm", CronEngine.label("+5 /tm broadcast x", 3600));
        assertEquals("stop", CronEngine.label("stop", 3600));
        assertNull(CronEngine.label("wait: 5", 3600));
        assertNull(CronEngine.label("until 400: %shcargaison_actif% == non", 3600));
        assertNull(CronEngine.label("%x% y", 3600));
    }
}

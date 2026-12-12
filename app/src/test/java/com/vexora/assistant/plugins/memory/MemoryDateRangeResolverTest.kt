package com.vexora.assistant.plugins.memory

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class MemoryDateRangeResolverTest {
    private val zone = ZoneId.of("Asia/Karachi")

    private fun start(range: Pair<Long, Long>): LocalDate =
        Instant.ofEpochMilli(range.first).atZone(zone).toLocalDate()

    @Test fun resolvesExplicitIsoDate() {
        val range = MemoryDateRangeResolver.resolve("what did I say on 2026-12-05", LocalDate.of(2026, 12, 12), zone)!!
        assertEquals(LocalDate.of(2026, 12, 5), start(range))
        assertEquals(86_400_000L, range.second - range.first)
    }

    @Test fun resolvesRomanUrduYesterdayAndUrduYesterday() {
        val today = LocalDate.of(2026, 12, 12)
        assertEquals(LocalDate.of(2026, 12, 11), start(MemoryDateRangeResolver.resolve("kal", today, zone)!!))
        assertEquals(LocalDate.of(2026, 12, 11), start(MemoryDateRangeResolver.resolve("کل", today, zone)!!))
    }

    @Test fun resolvesPreviousFridayIncludingWhenTodayIsFriday() {
        val friday = LocalDate.of(2026, 12, 11)
        assertEquals(LocalDate.of(2026, 12, 4), start(MemoryDateRangeResolver.resolve("pichle Juma", friday, zone)!!))
        assertEquals(LocalDate.of(2026, 12, 4), start(MemoryDateRangeResolver.resolve("پچھلے جمعہ", friday, zone)!!))
    }

    @Test fun unknownDatePhraseDoesNotReturnBroadRange() {
        assertNull(MemoryDateRangeResolver.resolve("sometime last month", LocalDate.of(2026, 12, 12), zone))
    }
}

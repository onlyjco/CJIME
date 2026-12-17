package com.kingzcheung.xime.stats

import com.kingzcheung.xime.stats.TypingStatsData.Day
import com.kingzcheung.xime.stats.TypingStatsData.Fix
import com.kingzcheung.xime.stats.TypingStatsData.Source
import com.kingzcheung.xime.ui.settings.SponsorSupportPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TypingMonthlyReportTest {

    @Test
    fun buildMonthlyReportAggregatesLayer1AndLayer2Metrics() {
        val data = TypingStatsData()
        // 2026-10: 1000 chars
        val oct10 = LocalDate.of(2026, 10, 10).toEpochDay().toInt()
        data.add(oct10, Day.CHARS, 1000)

        // 2026-11: 3 consecutive days (Nov 5 Thu, Nov 6 Fri, Nov 7 Sat) + Nov 18 Wed
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        val nov6 = LocalDate.of(2026, 11, 6).toEpochDay().toInt()
        val nov7 = LocalDate.of(2026, 11, 7).toEpochDay().toInt()
        val nov18 = LocalDate.of(2026, 11, 18).toEpochDay().toInt()

        data.add(nov5, Day.CHARS, 400)
        data.add(nov5, Day.KEY_CHARS, 400)
        data.add(nov5, Day.KEYS, 800)
        data.add(nov5, Day.DELETES, 40)
        data.add(nov5, Day.CORRECTIONS, 12)
        data.add(nov5, Day.ASSOC_CHARS, 50)
        data.add(nov5, Day.PASTED, 20)
        data.add(nov5, Day.PICKS, 100)
        data.add(nov5, Day.FIRST_PICKS, 80)
        data.add(nov5, Day.ACTIVE_CHARS, 200)
        data.add(nov5, Day.ACTIVE_MS, 120_000) // 100 chars/min
        data.recordMonthCommit(nov5, hour = 23, source = Source.DOUBLE_PINYIN, chars = 400)

        data.add(nov6, Day.CHARS, 200)
        data.recordMonthCommit(nov6, hour = 0, source = Source.VOICE, chars = 200)

        data.add(nov7, Day.CHARS, 200)
        data.recordMonthCommit(nov7, hour = 23, source = Source.DOUBLE_PINYIN, chars = 200)

        data.add(nov18, Day.CHARS, 400)
        data.add(nov18, Day.CORRECTIONS, 28)
        data.add(nov18, Day.ASSOC_CHARS, 90)
        data.recordMonthCommit(nov18, hour = 10, source = Source.ENGLISH, chars = 400)

        // Monthly fix + wrong key pair tracking via recordPick
        repeat(5) { data.recordPick(nov5, index = 0, correction = "nu=ni hao") }
        repeat(2) { data.recordPick(nov18, index = 1, correction = "zhogn=zhong") }

        // Encode -> Decode round-trip must preserve Layer 2 monthly buckets
        val restored = TypingStatsData.decode(data.encode())
        val today = LocalDate.of(2026, 12, 15).toEpochDay().toInt()
        val nov = TypingMonthlyReportCalculator.build(restored, 2026, 11, today)

        assertEquals(202611, nov.yearMonthCode)
        assertFalse(nov.isCurrentMonth)
        assertEquals(1200L, nov.totalChars)
        assertEquals(4, nov.activeDays)
        assertEquals(3, nov.longestStreakInMonth)
        assertEquals(30, nov.daysInPeriod)
        assertEquals(300L, nov.avgCharsPerActiveDay)
        assertEquals(5, nov.bestDayOfMonth)
        assertEquals(400L, nov.bestDayChars)
        assertEquals(47L, nov.corrections) // 12 + 28 + 5 + 2
        assertEquals(140L, nov.assocChars)
        assertEquals(20L, nov.pastedChars)
        assertEquals(47L * 4L + 140L * 2L + 20L * 2L, nov.savedKeystrokesEstimate)
        assertEquals(100L, nov.avgSpeed)
        assertEquals(0.05, nov.deleteRate!!, 0.001)
        assertEquals(1.9, nov.keysPerChar!!, 0.01)
        assertEquals(1000L, nov.prevMonthChars)
        assertEquals("较上月 +20%", TypingMonthlyReportCalculator.momDeltaLabel(nov.totalChars, nov.prevMonthChars))

        // Layer 2 assertions
        assertTrue(nov.hasLayer2Details)
        assertEquals(23, nov.peakHour)
        assertEquals("深夜话痨", nov.chronotypeLabel)
        assertEquals(Source.DOUBLE_PINYIN, nov.sourceBreakdown.first().first)
        assertEquals(600L, nov.sourceBreakdown.first().second)
        assertEquals(Fix.REPLACE, nov.fixBreakdown.first().first)
        assertEquals(5L, nov.fixBreakdown.first().second)
        assertEquals(listOf(Triple('u', 'i', 5L)), nov.topWrongPairs)

        // Old month without monthly bucket gracefully hides Layer 2
        val oct = TypingMonthlyReportCalculator.build(restored, 2026, 10, today)
        assertFalse(oct.hasLayer2Details)
        assertTrue(oct.hourlyChars.isEmpty())
        assertTrue(oct.sourceBreakdown.isEmpty())

        val months = TypingMonthlyReportCalculator.availableMonths(restored, today)
        assertEquals(listOf(2026 to 12, 2026 to 11, 2026 to 10), months)
    }

    @Test
    fun autoPopupCandidateRespectsThresholdAndLastAutoShownMonth() {
        val data = TypingStatsData()
        val today = LocalDate.of(2026, 12, 1).toEpochDay().toInt()
        val nov20 = LocalDate.of(2026, 11, 20).toEpochDay().toInt()

        // Below 500 chars threshold -> no auto popup
        data.add(nov20, Day.CHARS, 300)
        assertNull(TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 0))

        // Reaches 500+ chars -> surfaces November report once starting Dec 1
        data.add(nov20, Day.CHARS, 300)
        val candidate = TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 0)
        assertNotNull(candidate)
        assertEquals(202611, candidate!!.yearMonthCode)
        assertEquals(600L, candidate.totalChars)

        // After auto-shown for 202611 -> never auto-pops again for 202611
        assertNull(TypingMonthlyReportCalculator.autoPopupCandidate(data, today, lastAutoShownYearMonthCode = 202611))
    }

    @Test
    fun milestoneCandidateTriggersOnceAndRespectsSupporterMark() {
        val heavy = TypingStatsData()
        val baseDay = LocalDate.of(2026, 11, 1).toEpochDay().toInt()
        // 6 days + 12,000 chars -> not enough days yet
        for (i in 0 until 6) heavy.add(baseDay + i, Day.CHARS, 2_000)
        assertNull(TypingMonthlyReportCalculator.milestoneCandidate(heavy, isSupporter = false, alreadyShown = false))

        // 7th active day -> qualifies (7 days + 14,000 chars)
        heavy.add(baseDay + 6, Day.CHARS, 2_000)
        val hit = TypingMonthlyReportCalculator.milestoneCandidate(heavy, isSupporter = false, alreadyShown = false)
        assertNotNull(hit)
        assertEquals(7, hit!!.activeDays)
        assertEquals(14_000L, hit.totalChars)

        // Suppressed if already marked supporter (e.g. from monthly report) or already shown once
        assertNull(TypingMonthlyReportCalculator.milestoneCandidate(heavy, isSupporter = true, alreadyShown = false))
        assertNull(TypingMonthlyReportCalculator.milestoneCandidate(heavy, isSupporter = false, alreadyShown = true))

        // Steady user: 14 active days + 3,500 chars -> qualifies
        val steady = TypingStatsData()
        for (i in 0 until 14) steady.add(baseDay + i, Day.CHARS, 250)
        val steadyHit = TypingMonthlyReportCalculator.milestoneCandidate(steady, isSupporter = false, alreadyShown = false)
        assertNotNull(steadyHit)
        assertEquals(14, steadyHit!!.activeDays)
        assertEquals(3_500L, steadyHit.totalChars)
    }

    @Test
    fun autoPopupOnlyShowsLatestCompletedMonthEvenAfterLongAbsence() {
        val data = TypingStatsData()
        val sep10 = LocalDate.of(2026, 9, 10).toEpochDay().toInt()
        val oct10 = LocalDate.of(2026, 10, 10).toEpochDay().toInt()
        val nov10 = LocalDate.of(2026, 11, 10).toEpochDay().toInt()
        data.add(sep10, Day.CHARS, 2_000)
        data.add(oct10, Day.CHARS, 3_000)
        data.add(nov10, Day.CHARS, 4_000)

        val dec5 = LocalDate.of(2026, 12, 5).toEpochDay().toInt()
        // 即使攒了 9、10、11 三个月没打开设置，也只弹出最近完成的 11 月这一份
        val latest = TypingMonthlyReportCalculator.autoPopupCandidate(data, dec5, lastAutoShownYearMonthCode = 0)
        assertNotNull(latest)
        assertEquals(202611, latest!!.yearMonthCode)
        // 标记看过 11 月后，绝不会回头补弹 10 月或 9 月
        assertNull(TypingMonthlyReportCalculator.autoPopupCandidate(data, dec5, lastAutoShownYearMonthCode = 202611))
    }

    @Test
    fun monthlyFunStoriesAndPersonaMatchMetrics() {
        val data = TypingStatsData()
        val nov5 = LocalDate.of(2026, 11, 5).toEpochDay().toInt()
        data.add(nov5, Day.CHARS, 6_000)
        data.add(nov5, Day.KEYS, 40_000)
        data.recordMonthCommit(nov5, hour = 23, source = Source.DOUBLE_PINYIN, chars = 6_000)
        repeat(8) { data.recordPick(nov5, index = 0, correction = "nu=ni hao") }
        val today = LocalDate.of(2026, 12, 1).toEpochDay().toInt()
        val report = TypingMonthlyReportCalculator.build(data, 2026, 11, today)

        val persona = TypingMonthlyReportCalculator.monthlyPersona(report)
        assertEquals("午夜键盘诗人", persona.badge)
        assertTrue(persona.tagline.isNotBlank())
        assertEquals("约 600 米", TypingMonthlyReportCalculator.fingerDistanceValue(report.totalKeys))
        assertTrue(TypingMonthlyReportCalculator.fingerDistanceCaption(report.totalKeys).contains("操场"))
        assertTrue(TypingMonthlyReportCalculator.topWrongPairStory(report)!!.contains("冤家键"))
        assertTrue(TypingMonthlyReportCalculator.peakDayStory(report)!!.contains("11 月 5 日"))
    }

    @Test
    fun alipayDirectUriEncodesQrUrl() {
        val uri = SponsorSupportPreferences.buildAlipayDirectUri("https://qr.alipay.com/tsx14878flu0nimiuct2p69")
        assertTrue(uri.startsWith("alipays://platformapi/startapp?saId=10000007&qrcode="))
        assertTrue(uri.contains("https%3A%2F%2Fqr.alipay.com%2Ftsx14878flu0nimiuct2p69"))
    }
}

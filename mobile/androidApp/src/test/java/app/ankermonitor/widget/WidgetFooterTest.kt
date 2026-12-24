package app.ankermonitor.widget

import app.ankermonitor.shared.Snapshot
import app.ankermonitor.shared.StatusResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class WidgetFooterTest {
    private val tokyo = TimeZone.getTimeZone("Asia/Tokyo")

    private fun at(month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(tokyo).apply {
            clear()
            set(2026, month - 1, day, hour, minute)
        }.timeInMillis

    private val status = StatusResponse()

    @Test
    fun 今日読めた値は時刻だけを出す() {
        val note = footerNote(Snapshot(status, at(12, 24, 9, 5)), nowMillis = at(12, 24, 9, 30), zone = tokyo)!!
        assertEquals("09:05 更新", note.text)
        assertFalse(note.failed)
    }

    @Test
    fun 前の日の値には日付を付ける() {
        val note = footerNote(Snapshot(status, at(12, 23, 18, 40)), nowMillis = at(12, 24, 9, 30), zone = tokyo)!!
        assertEquals("12/23 18:40 更新", note.text)
    }

    @Test
    fun 最後に読めた後で失敗していれば更新できていないことを先に出す() {
        val snapshot = Snapshot(status, at(12, 24, 9, 5), problemMessage = "接続できません", problemAtMillis = at(12, 24, 9, 20))
        val note = footerNote(snapshot, nowMillis = at(12, 24, 9, 30), zone = tokyo)!!
        assertEquals("更新できません · 09:05 の値", note.text)
        assertTrue(note.failed)
    }

    @Test
    fun 失敗の後で読めていれば失敗は出さない() {
        val snapshot = Snapshot(status, at(12, 24, 9, 25), problemMessage = "接続できません", problemAtMillis = at(12, 24, 9, 20))
        val note = footerNote(snapshot, nowMillis = at(12, 24, 9, 30), zone = tokyo)!!
        assertEquals("09:25 更新", note.text)
        assertFalse(note.failed)
    }

    @Test
    fun 一回も読めていなければ何も出さない() {
        assertNull(footerNote(Snapshot(problemMessage = "接続できません", problemAtMillis = at(12, 24, 9, 20)), zone = tokyo))
    }
}

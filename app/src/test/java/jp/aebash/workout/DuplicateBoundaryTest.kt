package jp.aebash.workout

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.TimeZone

/**
 * Real ViewModel and file-backed Room; only Android's monotonic clock is virtual.
 * No Compose auto-advancing clock and no reflection into lastDuplicate/busy/ready.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@LooperMode(LooperMode.Mode.PAUSED)
class DuplicateBoundaryTest {
    @get:Rule val applicationFactory = ApplicationFactoryIsolationRule()
    private lateinit var store: ViewModelStore
    private lateinit var vm: WorkoutViewModel
    private lateinit var originalZone: TimeZone
    private val day = "2026-10-06"
    private val source = SetRecord(
        "00000000-0000-0000-0000-000000000001", day, "bench-press", 0,
        "kg", 22500, 8, null, true, true
    )

    @Before fun setup() {
        originalZone = TimeZone.getDefault()
        val app = ApplicationProvider.getApplicationContext<Application>()
        store = ViewModelStore()
        vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[WorkoutViewModel::class.java]
        awaitSettled { vm.ready }
        assertTrue("Each test must start with its own empty Room database", vm.rows.isEmpty())
        vm.save(source, false) {}
        awaitRows(1)
    }

    @After fun cleanup() {
        if (::store.isInitialized) store.clear()
        if (::originalZone.isInitialized) TimeZone.setDefault(originalZone)
        ShadowLooper.idleMainLooper()
    }

    /** Room/platform work may advance the shadow clock; boundary tests account for it. */
    private fun awaitSettled(condition: () -> Boolean) {
        repeat(3000) {
            ShadowLooper.idleMainLooper() // Due tasks only; never run future scheduled tasks.
            if (condition()) return
            Thread.sleep(5) // Host wait, not Android SystemClock.sleep.
        }
        fail("Room/ViewModel did not settle: ready=${vm.ready}, busy=${vm.busy}, rows=${vm.rows.size}, error=${vm.error}")
    }

    private fun awaitRows(count: Int) {
        awaitSettled { !vm.busy && vm.rows.size == count }
        assertNull(vm.error)
        assertEquals(count, vm.rows.map { it.id }.distinct().size)
        assertEquals((0 until count).map(Int::toLong), vm.rows.map { it.position })
        vm.rows.forEach { row ->
            assertEquals(source.copy(id = row.id, position = row.position), row)
        }
    }

    private fun advance(millis: Long) = ShadowSystemClock.advanceBy(Duration.ofMillis(millis))

    private fun advanceTo(target: Long) {
        val remaining = target - SystemClock.elapsedRealtime()
        assertTrue("Room work already passed the target boundary: remaining=$remaining", remaining >= 0)
        advance(remaining)
        assertEquals(target, SystemClock.elapsedRealtime())
    }

    private fun assertRejectedWithoutBusyOrChange() {
        val before = vm.rows.toList()
        assertFalse(vm.busy)
        vm.duplicate(source, day)
        // run() sets busy synchronously on accepted operations, so this also
        // distinguishes immediate rejection from a not-yet-observed Room write.
        assertFalse("Rejected tap must not start a save", vm.busy)
        assertEquals(before, vm.rows)
        assertNull(vm.error)
    }

    @Test fun rejectsAt699msAndAcceptsAtExactly700ms() {
        val firstTap = SystemClock.elapsedRealtime()
        vm.duplicate(source, day)
        awaitRows(2)
        advanceTo(firstTap + 699)
        assertEquals(699L, SystemClock.elapsedRealtime() - firstTap)
        assertRejectedWithoutBusyOrChange()
        advance(1)
        assertEquals(700L, SystemClock.elapsedRealtime() - firstTap)
        vm.duplicate(source, day)
        awaitRows(3)
    }

    @Test fun rapidRepeatedRequestsPersistOnlyOneDuplicate() {
        val sameInstant = SystemClock.elapsedRealtime()
        repeat(20) {
            assertTrue("Burst must remain within the 700ms window", SystemClock.elapsedRealtime() - sameInstant < 700)
            vm.duplicate(source, day)
            assertTrue("Burst must remain within the 700ms window", SystemClock.elapsedRealtime() - sameInstant < 700)
        }
        awaitRows(2)
        assertTrue("Room write must finish within the debounce window", SystemClock.elapsedRealtime() - sameInstant < 700)
        // Repeat after the first SQL write finishes: busy alone cannot hide
        // a missing debounce implementation.
        repeat(20) {
            assertTrue("Second burst must remain within the original 700ms window", SystemClock.elapsedRealtime() - sameInstant < 700)
            assertRejectedWithoutBusyOrChange()
        }
        awaitRows(2)
    }

    @Test fun rejectedTapsDoNotExtendThe700msWindow() {
        val firstTap = SystemClock.elapsedRealtime()
        vm.duplicate(source, day)
        awaitRows(2)
        val settled = SystemClock.elapsedRealtime()
        assertTrue("Room write must finish before the 700ms boundary", settled - firstTap < 700)
        // Several rejected taps, with the last exactly 1ms before acceptance.
        listOf(settled, settled + (firstTap + 699 - settled) / 2, firstTap + 699).forEach { target ->
            advanceTo(target)
            assertRejectedWithoutBusyOrChange()
        }
        advance(1)
        assertEquals(700L, SystemClock.elapsedRealtime() - firstTap)
        vm.duplicate(source, day)
        awaitRows(3)
    }

    @Test fun timezoneChangesDoNotResetOrExtendDebounce() {
        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
        val firstTap = SystemClock.elapsedRealtime()
        vm.duplicate(source, day)
        awaitRows(2)
        advanceTo(firstTap + 699)
        TimeZone.setDefault(TimeZone.getTimeZone("America/Los_Angeles"))
        assertEquals(699L, SystemClock.elapsedRealtime() - firstTap)
        assertRejectedWithoutBusyOrChange()
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"))
        advance(1)
        assertEquals(700L, SystemClock.elapsedRealtime() - firstTap)
        vm.duplicate(source, day)
        awaitRows(3)
    }

    @Test fun elapsedRealtimeIncludingDeepSleepControlsBoundary() {
        val firstTap = SystemClock.elapsedRealtime()
        vm.duplicate(source, day)
        awaitRows(2)
        val uptime = SystemClock.uptimeMillis()
        val elapsed = SystemClock.elapsedRealtime()
        val remaining = firstTap + 699 - elapsed
        assertTrue("Room work already passed the 699ms boundary", remaining >= 0)
        ShadowSystemClock.simulateDeepSleep(Duration.ofMillis(remaining))
        assertEquals(uptime, SystemClock.uptimeMillis())
        assertEquals(firstTap + 699, SystemClock.elapsedRealtime())
        assertRejectedWithoutBusyOrChange()
        ShadowSystemClock.simulateDeepSleep(Duration.ofMillis(1))
        assertEquals(firstTap + 700, SystemClock.elapsedRealtime())
        assertEquals(uptime, SystemClock.uptimeMillis())
        vm.duplicate(source, day)
        awaitRows(3)
    }

    // Deliberately no "wall-clock change" test using SystemClock.setCurrentTimeMillis:
    // Robolectric 4.16's PAUSED shadow changes elapsedRealtime AND uptime with that
    // call, so it cannot faithfully model Android wall-clock-only changes. Timezone
    // changes above are real java.util.TimeZone changes; wall-clock independence
    // additionally rests on the production use of elapsedRealtime, not currentTimeMillis.
}

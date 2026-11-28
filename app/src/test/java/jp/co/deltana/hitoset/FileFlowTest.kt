package jp.co.deltana.hitoset

import android.net.Uri
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import java.io.File
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FileFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: WorkoutViewModel
    private lateinit var file: File
    private val uri: Uri get() = Uri.fromFile(file)
    private val row =
        SetRecord(
            "00000000-0000-0000-0000-000000000001",
            ymd("2026-10-06"),
            "bench-press",
            22500,
            WeightUnit.KG,
            8,
            null,
            null,
            true,
            1_700_000_000_000L
        )

    @Before fun launch() {
        file = File(compose.activity.cacheDir, "review-backup.json")
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[WorkoutViewModel::class.java] }
        awaitVm { vm.ready }
        compose.runOnIdle { vm.save(row, false) {} }
        awaitVm { !vm.isBackupRunning }
        assertNull(vm.error)
        awaitVm { vm.rows.size == 1 }
    }

    @After fun cleanUp() {
        file.delete()
    }

    private fun awaitVm(condition: () -> Boolean) = compose.waitUntil(15000) {
        compose.onAllNodes(isRoot()).fetchSemanticsNodes()
        condition()
    }

    private fun exportThenDelete() {
        compose.runOnIdle { vm.export(uri) }
        awaitVm { !vm.isBackupRunning }
        assertNull(vm.error)
        compose.runOnIdle { vm.delete(row) {} }
        awaitVm { !vm.isBackupRunning && vm.rows.isEmpty() }
    }

    private fun preview() {
        compose.runOnIdle { vm.previewImport(uri) }
        awaitVm { !vm.isBackupRunning && vm.pendingImport != null }
    }

    @Test fun exportWritesTheSavedSets() {
        compose.runOnIdle { vm.export(uri) }
        awaitVm { !vm.isBackupRunning }
        assertNull(vm.error)
        assertEquals(listOf(row), decodeSets(file.readText()))
    }

    @Test fun cancelledPreviewLeavesRecordsUntouched() {
        exportThenDelete()
        preview()
        compose.runOnIdle { vm.cancelImport() }
        assertNull(vm.pendingImport)
        assertTrue(vm.rows.isEmpty())
    }

    @Test fun restoreAfterPreviewBringsBackTheSets() {
        exportThenDelete()
        preview()
        compose.runOnIdle { vm.restore() }
        awaitVm { !vm.isBackupRunning }
        assertNull(vm.error)
        awaitVm { vm.rows.size == 1 }
        assertEquals(listOf(row), vm.rows)
    }

    @Test fun invalidFileIsRejectedWithoutTouchingRecords() {
        file.writeText("{broken")
        compose.runOnIdle { vm.previewImport(uri) }
        awaitVm { !vm.isBackupRunning && vm.error != null }
        assertNull(vm.pendingImport)
        assertEquals(listOf(row), vm.rows)
    }
}

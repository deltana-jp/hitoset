package jp.co.deltana.hitoset

import android.net.Uri
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import java.io.File
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.ui.WorkoutViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FileFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun resolverExportPreviewCancelRestoreAndInvalidFile() {
        lateinit var vm: WorkoutViewModel
        compose.runOnIdle { vm = ViewModelProvider(compose.activity)[WorkoutViewModel::class.java] }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.ready
        }
        val row =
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
        compose.runOnIdle { vm.save(row, false) {} }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning
        }
        assertNull(vm.error)
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.rows.size == 1
        }
        val file = File(compose.activity.cacheDir, "review-backup.json")
        val uri = Uri.fromFile(file)
        compose.runOnIdle { vm.export(uri) }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning
        }
        assertNull(vm.error)
        assertEquals(listOf(row), decodeSets(file.readText()))
        compose.runOnIdle { vm.delete(row) {} }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning && vm.rows.isEmpty()
        }
        compose.runOnIdle { vm.previewImport(uri) }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning && vm.pendingImport != null
        }
        compose.runOnIdle { vm.cancelImport() }
        assertNull(vm.pendingImport)
        assertTrue(vm.rows.isEmpty())
        compose.runOnIdle { vm.previewImport(uri) }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning && vm.pendingImport != null
        }
        compose.runOnIdle { vm.restore() }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning
        }
        assertNull(vm.error)
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            vm.rows.size == 1
        }
        assertEquals(listOf(row), vm.rows)
        file.writeText("{broken")
        compose.runOnIdle { vm.previewImport(uri) }
        compose.waitUntil(15000) {
            compose.onAllNodes(isRoot()).fetchSemanticsNodes()
            !vm.isBackupRunning && vm.error != null
        }
        assertNull(vm.pendingImport)
        assertEquals(listOf(row), vm.rows)
        file.delete()
    }
}

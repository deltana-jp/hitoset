package jp.co.deltana.hitoset

import java.io.InputStream
import java.io.SequenceInputStream
import jp.co.deltana.hitoset.data.Backup
import jp.co.deltana.hitoset.data.BackupData
import jp.co.deltana.hitoset.model.CUSTOM_ID_PREFIX
import jp.co.deltana.hitoset.model.Exercise
import jp.co.deltana.hitoset.model.InvalidInputException
import jp.co.deltana.hitoset.model.InvalidStateException
import jp.co.deltana.hitoset.model.Kind
import jp.co.deltana.hitoset.model.Localized
import jp.co.deltana.hitoset.model.SetRecord
import jp.co.deltana.hitoset.model.Side
import jp.co.deltana.hitoset.model.WeightUnit
import jp.co.deltana.hitoset.model.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Backup fields and validation, with expected values independent of the encoder. */
class BackupTest {
    private val day = ymd("2026-10-06")
    private fun id(n: Int) = "00000000-0000-0000-0000-${n.toString().padStart(12, '0')}"
    private val customExercise = Exercise(CUSTOM_ID_PREFIX + id(900), "斜め懸垂", Kind.BODYWEIGHT)
    private val customExerciseJson =
        """{"id":"${customExercise.id}","name":"斜め懸垂","kind":"BODYWEIGHT"}"""
    private fun rejects(file: String, resourceId: Int, case: String = file) {
        val error = assertThrows(case, RuntimeException::class.java) { Backup.decode(file) }
        assertTrue(case, error is InvalidInputException || error is InvalidStateException)
        assertErrorResource(case, resourceId, error as Localized)
    }

    private val fixture = """
        {"format":"hitoset","version":1,"exercises":[],"sets":[
          {"id":"00000000-0000-0000-0000-000000000001",
          "date":"2026-10-06",
          "exerciseId":"bench-press","weightMilli":22500,"weightUnit":"KG",
          "reps":8,"seconds":null,"side":null,"warmup":true,"createdAt":1791244800000},
          {"id":"00000000-0000-0000-0000-000000000002",
          "date":"2026-10-06",
          "exerciseId":"bodyweight-squat","weightMilli":null,"weightUnit":null,
          "reps":12,"seconds":null,"side":null,"warmup":false,"createdAt":1791244860000},
          {"id":"00000000-0000-0000-0000-000000000003",
          "date":"2026-10-06",
          "exerciseId":"plank","weightMilli":null,"weightUnit":null,
          "reps":null,"seconds":45,"side":null,"warmup":true,"createdAt":1791244920000},
          {"id":"00000000-0000-0000-0000-000000000004",
          "date":"2026-10-06",
          "exerciseId":"treadmill","weightMilli":null,"weightUnit":null,
          "reps":null,"seconds":600,"side":null,"warmup":false,"createdAt":1791244980000},
          {"id":"00000000-0000-0000-0000-000000000005",
          "date":"2026-10-06",
          "exerciseId":"push-up","weightMilli":25000,"weightUnit":"LB",
          "reps":10,"seconds":null,"side":null,"warmup":false,"createdAt":1791245040000}
        ]}
    """.trimIndent()

    private fun expected() = listOf(
        SetRecord(
            id(1),
            day,
            "bench-press",
            22500,
            WeightUnit.KG,
            8,
            null,
            null,
            true,
            1791244800000L
        ),
        SetRecord(
            id(2),
            day,
            "bodyweight-squat",
            null,
            null,
            12,
            null,
            null,
            false,
            1791244860000L
        ),
        SetRecord(id(3), day, "plank", null, null, null, 45, null, true, 1791244920000L),
        SetRecord(id(4), day, "treadmill", null, null, null, 600, null, false, 1791244980000L),
        SetRecord(
            id(5),
            day,
            "push-up",
            25000,
            WeightUnit.LB,
            10,
            null,
            null,
            false,
            1791245040000L
        )
    )

    @Test fun theFileReadsEveryFieldForAllFourKinds() {
        assertEquals(expected(), decodeSets(fixture))
        assertEquals(expected(), decodeSets(Backup.encode(expected())))
        // Whitespace after the document is not content.
        assertEquals(expected(), decodeSets(fixture + " \n\t"))
    }

    @Test fun addedExercisesTravelWithTheFile() {
        val data =
            BackupData(
                listOf(
                    SetRecord(
                        id(
                            1
                        ),
                        day, customExercise.id, null, null, 8, null, null, false, 1000L
                    )
                ),
                listOf(customExercise)
            )
        val decoded = Backup.decode(Backup.encode(data))
        assertEquals(data.sets, decoded.sets)
        assertEquals(data.customExercises, decoded.customExercises)
        assertEquals(
            listOf(customExercise),
            Backup.decode(
                """{"format":"hitoset","version":1,"exercises":[$customExerciseJson],"sets":[]}"""
            ).customExercises
        )
    }

    private fun unilateralFile(
        unilateral: Boolean = true,
        kind: String = "BODYWEIGHT",
        side: String = "\"LEFT\""
    ) = """
        {"format":"hitoset","version":1,"exercises":[
          {"id":"${customExercise.id}","name":"片側懸垂","kind":"$kind","unilateral":$unilateral}
        ],"sets":[
          {"id":"${id(1)}","date":"2026-10-06","exerciseId":"${customExercise.id}",
          "weightMilli":null,"weightUnit":null,"reps":8,"seconds":null,
          "side":$side,"warmup":false,"createdAt":1000},
          {"id":"${id(2)}","date":"2026-10-06","exerciseId":"${customExercise.id}",
          "weightMilli":null,"weightUnit":null,"reps":10,"seconds":null,
          "side":"RIGHT","warmup":false,"createdAt":2000}
        ]}
    """.trimIndent()

    @Test fun unilateralCustomExerciseAndBothSidesRoundTrip() {
        val decoded = Backup.decode(unilateralFile())
        assertEquals(
            listOf(customExercise.copy(name = "片側懸垂", unilateral = true)),
            decoded.customExercises
        )
        assertEquals(
            listOf(
                SetRecord(
                    id(1),
                    day,
                    customExercise.id,
                    null,
                    null,
                    8,
                    null,
                    Side.LEFT,
                    false,
                    1000L
                ),
                SetRecord(
                    id(2),
                    day,
                    customExercise.id,
                    null,
                    null,
                    10,
                    null,
                    Side.RIGHT,
                    false,
                    2000L
                )
            ),
            decoded.sets
        )
        val encoded = Backup.encode(decoded)
        assertTrue(encoded.contains("\"unilateral\":true"))
        assertTrue(encoded.contains("\"side\":\"LEFT\""))
        assertTrue(encoded.contains("\"side\":\"RIGHT\""))
        val roundTrip = Backup.decode(encoded)
        assertEquals(decoded.customExercises, roundTrip.customExercises)
        assertEquals(decoded.sets, roundTrip.sets)
    }

    @Test fun inconsistentUnilateralDataIsRejected() {
        rejects(unilateralFile(side = "null"), R.string.err_side, "unilateral missing side")
        rejects(unilateralFile(unilateral = false), R.string.err_side, "bilateral with side")
        rejects(unilateralFile(kind = "CARDIO"), R.string.err_time_fields, "unilateral cardio")
    }

    @Test fun malformedFilesAreRejected() {
        listOf(
            "{bad json",
            fixture + " garbage",
            fixture + " {}",
            """{"format":"hitoset","version":1,"sets":[]}""",
            """{"format":"other","version":1,"exercises":[],"sets":[]}""",
            // Missing fields.
            fixture.replace("\"weightMilli\":22500,", ""),
            fixture.replace("\"weightUnit\":\"KG\",", ""),
            fixture.replace("\"seconds\":null,", ""),
            fixture.replace(",\"warmup\":true", ""),
            fixture.replace(",\"createdAt\":1791244800000", ""),
            fixture.replace("\"date\":\"2026-10-06\",", ""),
            // A key the format does not have.
            fixture.replace("\"reps\":8,", "\"reps\":8,\"position\":0,"),
            // Wrong types.
            fixture.replace("\"warmup\":true", "\"warmup\":1"),
            fixture.replace("\"createdAt\":1791244800000", "\"createdAt\":\"now\""),
            fixture.replace("\"weightMilli\":22500", "\"weightMilli\":22500.5"),
            fixture.replace("\"weightUnit\":\"KG\"", "\"weightUnit\":\"ST\""),
            fixture.replace("\"exerciseId\":\"treadmill\"", "\"exerciseId\":42"),
            """{"format":"hitoset","version":1,"exercises":[${customExerciseJson.replace(
                "BODYWEIGHT",
                "x"
            )}],"sets":[]}""",
            """{"format":"hitoset","version":1,"exercises":[${customExerciseJson.replace(
                "\"斜め懸垂\"",
                "1"
            )}],"sets":[]}"""
        ).forEachIndexed { index, file ->
            rejects(file, R.string.err_backup_format, "malformed file $index: $file")
        }
    }

    @Test fun unsupportedVersionsAreRejected() {
        rejects(
            """{"format":"hitoset","version":2,"exercises":[],"sets":[]}""",
            R.string.err_backup_format,
            "future version"
        )
        rejects(
            """{"format":"hitoset","version":0,"exercises":[],"sets":[]}""",
            R.string.err_backup_format,
            "old version"
        )
    }

    @Test fun valuesOutsideWhatTheKindAllowsAreRejected() {
        listOf(
            fixture.replace("\"seconds\":45", "\"seconds\":0"),
            fixture.replace("\"seconds\":600", "\"seconds\":86401"),
            fixture.replace("\"reps\":8", "\"reps\":10001"),
            fixture.replace("\"weightMilli\":22500", "\"weightMilli\":0"),
            fixture.replace("\"weightMilli\":22500", "\"weightMilli\":2000001"),
            fixture.replace("\"weightMilli\":25000", "\"weightMilli\":5000001"),
            fixture.replace("\"weightUnit\":\"KG\"", "\"weightUnit\":null"),
            fixture.replace(
                "\"bodyweight-squat\",\"weightMilli\":null,\"weightUnit\":null",
                "\"bodyweight-squat\",\"weightMilli\":null,\"weightUnit\":\"KG\""
            ),
            fixture.replace("\"createdAt\":1791244800000", "\"createdAt\":-1"),
            fixture.replace("\"date\":\"2026-10-06\"", "\"date\":\"2026-02-29\""),
            fixture.replace("\"reps\":null,\"seconds\":45", "\"reps\":8,\"seconds\":45"),
            // Time and cardio take no weight; cardio cannot be a warm-up.
            fixture.replace(
                "\"weightMilli\":22500,\"weightUnit\":\"KG\"",
                "\"weightMilli\":null,\"weightUnit\":null"
            ),
            fixture.replace(
                "\"plank\",\"weightMilli\":null,\"weightUnit\":null",
                "\"plank\",\"weightMilli\":1000,\"weightUnit\":\"KG\""
            ),
            fixture.replace(
                "\"seconds\":600,\"side\":null,\"warmup\":false",
                "\"seconds\":600,\"side\":null,\"warmup\":true"
            )
        ).zip(
            listOf(
                "zero duration" to R.string.err_time,
                "duration overflow" to R.string.err_time,
                "reps overflow" to R.string.err_reps,
                "zero weight" to R.string.err_weight,
                "KG overflow" to R.string.err_weight,
                "LB overflow" to R.string.err_weight,
                "missing unit" to R.string.err_weight,
                "unit without weight" to R.string.err_weight,
                "negative creation time" to R.string.err_created_at,
                "invalid date" to R.string.err_date_required,
                "timed reps" to R.string.err_time,
                "missing weight" to R.string.err_weight_required,
                "timed weight" to R.string.err_weight_mismatch,
                "cardio warmup" to R.string.err_time_fields
            )
        ).forEach { (file, expected) ->
            rejects(file, expected.second, expected.first)
        }
    }

    @Test fun setsAndExercisesAreCheckedAgainstEachOther() {
        fun file(exercises: String, exerciseId: String) =
            """
            {"format":"hitoset","version":1,"exercises":[$exercises],"sets":[
              {"id":"${id(1)}","date":"2026-11-01","exerciseId":"$exerciseId",
              "weightMilli":null,"weightUnit":null,"reps":8,"seconds":null,
              "side":null,"warmup":false,"createdAt":1793491200000}
            ]}
            """.trimIndent()
        assertEquals(
            customExercise.id,
            decodeSets(file(customExerciseJson, customExercise.id)).single().exerciseId
        )
        assertEquals("push-up", decodeSets(file("", "push-up")).single().exerciseId)
        rejects(
            file("", customExercise.id),
            R.string.err_unknown_exercise,
            "missing custom exercise"
        )
        rejects(
            fixture.replace("treadmill", "not-a-known-exercise"),
            R.string.err_unknown_exercise,
            "unknown exercise"
        )
        // A custom exercise from an older backup may share a name with a built-in added later;
        // identity is by id, so duplicate ids are still rejected.
        val sameName = customExerciseJson.replace("斜め懸垂", "ベンチプレス")
        assertEquals(
            customExercise.id,
            decodeSets(file(sameName, customExercise.id)).single().exerciseId
        )
        rejects(
            file("$customExerciseJson,$customExerciseJson", customExercise.id),
            R.string.err_duplicate_exercise_id,
            "duplicate exercise"
        )
        // Nor may two sets share an id.
        rejects(fixture.replace(id(2), id(1)), R.string.err_duplicate_id, "duplicate set")
    }

    // Backups made in code undergo the same validation as decoded files.
    @Test fun backupDataIsCheckedWhereverItIsMade() {
        assertInputError("invalid reps", R.string.err_reps) {
            BackupData(listOf(expected()[0].copy(reps = 0)), emptyList())
        }
        assertInputError("duplicate set id", R.string.err_duplicate_id) {
            BackupData(listOf(expected()[0], expected()[0]), emptyList())
        }
        assertInputError("non-custom id", R.string.err_exercise_id) {
            BackupData(emptyList(), listOf(customExercise.copy(id = "bench-press")))
        }
    }

    @Test fun oversizedFileIsRefusedBeforeItIsRead() {
        val error = assertThrows(InvalidStateException::class.java) {
            Backup.decode(spaces(Backup.MAX_BYTES + 1))
        }
        assertEquals(text(R.string.err_file_too_large), error.text)
    }

    @Test fun streamAtTheSizeLimitIsAccepted() {
        val file = """{"format":"hitoset","version":1,"exercises":[],"sets":[]}"""
        SequenceInputStream(
            file.byteInputStream(),
            spaces(Backup.MAX_BYTES - file.length)
        ).use {
            assertEquals(emptyList<SetRecord>(), Backup.decode(it).sets)
        }
    }

    @Test fun streamRejectsTrailingContentAndUnknownKeys() {
        listOf(
            fixture + " garbage",
            fixture + " {}",
            fixture.replace("\"version\":1", "\"version\":1,\"unknown\":0"),
            fixture.replace("\"reps\":8", "\"reps\":8,\"unknown\":0")
        ).forEach { file ->
            val error = assertThrows(InvalidStateException::class.java) {
                Backup.decode(file.byteInputStream())
            }
            assertEquals(text(R.string.err_backup_format), error.text)
        }
        assertEquals(expected(), Backup.decode((fixture + " \n\t").byteInputStream()).sets)
    }

    private fun spaces(size: Int): InputStream = object : InputStream() {
        private var remaining = size

        override fun read(): Int = if (remaining == 0) {
            -1
        } else {
            remaining--
            ' '.code
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (remaining == 0) return -1
            val count = minOf(len, remaining)
            b.fill(' '.code.toByte(), off, off + count)
            remaining -= count
            return count
        }
    }
}

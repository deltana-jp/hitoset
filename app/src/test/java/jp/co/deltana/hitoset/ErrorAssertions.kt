package jp.co.deltana.hitoset

import jp.co.deltana.hitoset.model.InvalidInputException
import jp.co.deltana.hitoset.model.InvalidStateException
import jp.co.deltana.hitoset.model.Localized
import jp.co.deltana.hitoset.model.UiText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue

internal fun assertInputError(case: String, resourceId: Int, block: () -> Unit) {
    val error = assertThrows(case, InvalidInputException::class.java, block)
    assertErrorResource(case, resourceId, error)
}

internal fun assertStateError(case: String, resourceId: Int, block: () -> Unit) {
    val error = assertThrows(case, InvalidStateException::class.java, block)
    assertErrorResource(case, resourceId, error)
}

internal fun assertErrorResource(case: String, resourceId: Int, error: Localized) {
    assertTrue(case, error.text is UiText.Res)
    assertEquals(case, resourceId, (error.text as UiText.Res).id)
}

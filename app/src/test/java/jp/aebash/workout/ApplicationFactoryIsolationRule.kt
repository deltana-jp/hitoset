package jp.aebash.workout

import androidx.lifecycle.ViewModelProvider
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Lifecycle's AndroidViewModelFactory singleton retains its first Application.
 * Robolectric creates a new Application and database directory for each test,
 * while the AndroidX singleton can outlive that sandbox. Reset only the factory;
 * never delete application data to hide cross-test contamination.
 *
 * This must be the outer rule, before Activity launch and after Activity teardown.
 */
class ApplicationFactoryIsolationRule : TestRule {
    override fun apply(base: Statement, description: Description): Statement = object : Statement() {
        override fun evaluate() {
            resetFactory()
            try {
                base.evaluate()
            } finally {
                resetFactory()
            }
        }
    }

    private fun resetFactory() {
        ViewModelProvider.AndroidViewModelFactory::class.java
            .getDeclaredField("_instance")
            .apply { isAccessible = true }
            .set(null, null)
    }
}

@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.test

import io.kotest.core.spec.style.FreeSpec

/** Uses the platform's test-discovery integration without changing common specs. */
// The abstract base must not be discovered as an executable Kotest spec.
@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING", "UnnecessaryAbstractClass")
internal expect abstract class PlatformFreeSpec(body: FreeSpec.() -> Unit = {}) : FreeSpec

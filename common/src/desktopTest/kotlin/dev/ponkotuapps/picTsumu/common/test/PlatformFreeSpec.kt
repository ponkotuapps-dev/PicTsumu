@file:Suppress("MagicNumber")

package dev.ponkotuapps.picTsumu.common.test

// The abstract base must not be discovered as an executable Kotest spec.
@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING", "UnnecessaryAbstractClass")
internal actual abstract class PlatformFreeSpec actual constructor(
    body: io.kotest.core.spec.style.FreeSpec.() -> Unit,
) : io.kotest.core.spec.style.FreeSpec(body)

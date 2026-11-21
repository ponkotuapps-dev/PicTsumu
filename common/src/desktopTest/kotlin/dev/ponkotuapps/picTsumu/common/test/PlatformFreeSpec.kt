package dev.ponkotuapps.picTsumu.common.test

@Suppress("EXPECT_ACTUAL_CLASSIFIERS_ARE_IN_BETA_WARNING")
actual abstract class PlatformFreeSpec actual constructor(
    body: io.kotest.core.spec.style.FreeSpec.() -> Unit,
) : io.kotest.core.spec.style.FreeSpec(body)

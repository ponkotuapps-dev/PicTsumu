package dev.ponkotuapps.picTsumu.common.util

import java.io.IOException
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract

/** Check an I/O invariant without changing a recoverable I/O failure into a programming error. */
@OptIn(ExperimentalContracts::class)
fun checkIo(condition: Boolean, message: () -> String) {
    contract { returns() implies condition }
    if (!condition) throw IOException(message())
}

/** A platform I/O API may return null when the requested resource cannot be opened. */
@OptIn(ExperimentalContracts::class)
fun <T : Any> checkIoNotNull(value: T?, message: () -> String): T {
    contract { returns() implies (value != null) }
    return value ?: throw IOException(message())
}

/** Translate malformed persisted data into an I/O error without catching unrelated failures. */
fun <T> decodeSavedProject(message: String, decode: () -> T): T {
    val failure = try {
        return decode()
    } catch (error: java.nio.charset.CharacterCodingException) {
        error
    } catch (error: IllegalArgumentException) {
        error
    } catch (error: IllegalStateException) {
        error
    } catch (error: NoSuchElementException) {
        error
    }
    throw IOException(message, failure)
}

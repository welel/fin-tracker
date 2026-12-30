package io.github.welel.fintracker.data.exchange

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.MalformedJsonException
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.domain.Money
import java.io.EOFException
import java.io.Reader
import java.math.BigDecimal
import java.nio.charset.CharacterCodingException
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate

internal enum class LedgerFormatProblem {
    INVALID_JSON,
    INVALID_ARCHIVE,
    TOO_LARGE,
    UNSUPPORTED_FORMAT,
    UNSUPPORTED_VERSION,
    MISSING,
    INVALID_VALUE,
    DUPLICATE_ID,
    DUPLICATE_NAME,
    DUPLICATE_TAG,
    UNKNOWN_FOLDER,
    UNKNOWN_ACCOUNT,
    UNKNOWN_CATEGORY,
    UNKNOWN_TAG,
    CATEGORY_TYPE,
    MONEY_PRECISION,
    MONEY_RANGE,
    BALANCE_MISMATCH,
}

internal class LedgerFormatException(val path: String, val reason: LedgerFormatProblem) :
    Exception("$path — ${reason.name}")

internal fun invalid(
    path: String,
    problem: LedgerFormatProblem = LedgerFormatProblem.INVALID_VALUE,
): Nothing = throw LedgerFormatException(path, problem)

// A byte limit alone still allows millions of tiny JSON nodes before validation.
internal const val MAX_JSON_VALUES = 1_000_000L

internal fun readJson(reader: Reader, checkpoint: () -> Unit): JsonElement {
    val json = JsonReader(reader).apply { strictness = Strictness.STRICT }
    try {
        var values = 0L
        val strings = JsonStrings()
        val root =
            json.value(0, strings) {
                if (values % 1024 == 0L) checkpoint()
                if (++values > MAX_JSON_VALUES) invalid("$", LedgerFormatProblem.TOO_LARGE)
            }
        if (json.peek() != JsonToken.END_DOCUMENT) invalid("$", LedgerFormatProblem.INVALID_JSON)
        return root
    } catch (_: MalformedJsonException) {
        invalid("$", LedgerFormatProblem.INVALID_JSON)
    } catch (_: EOFException) {
        invalid("$", LedgerFormatProblem.INVALID_JSON)
    } catch (_: CharacterCodingException) {
        invalid("$", LedgerFormatProblem.INVALID_JSON)
    }
}

// A ledger repeats field names, currencies, dates and foreign IDs throughout its history.
// Share immutable primitives within a single parse; bound the cache even on hostile input.
private class JsonStrings {
    private val cache = HashMap<String, JsonPrimitive>()

    fun primitive(text: String): JsonPrimitive {
        cache[text]?.let {
            return it
        }
        val value = JsonPrimitive(text)
        if (cache.size < 4096 && text.length <= 128) cache[text] = value
        return value
    }
}

private fun JsonReader.value(depth: Int, strings: JsonStrings, count: () -> Unit): JsonElement {
    count()
    if (depth > 16) invalid("$")
    return when (peek()) {
        JsonToken.BEGIN_OBJECT ->
            JsonObject().apply {
                beginObject()
                while (hasNext()) {
                    val name = strings.primitive(nextName()).asString
                    // The input can contain arbitrary keys. Only include known names in
                    // diagnostics.
                    if (has(name)) invalid("$", LedgerFormatProblem.INVALID_JSON)
                    add(name, value(depth + 1, strings, count))
                }
                endObject()
            }
        JsonToken.BEGIN_ARRAY ->
            JsonArray().apply {
                beginArray()
                while (hasNext()) add(value(depth + 1, strings, count))
                endArray()
            }
        JsonToken.STRING -> strings.primitive(nextString())
        JsonToken.NUMBER -> {
            val text = nextString()
            if (text.length > 32) invalid("$")
            val number = text.toBigDecimalOrNull() ?: invalid("$")
            if (number.scale() !in -32..32) invalid("$")
            JsonPrimitive(number)
        }
        JsonToken.BOOLEAN -> JsonPrimitive(nextBoolean())
        JsonToken.NULL -> {
            nextNull()
            JsonNull.INSTANCE
        }
        else -> invalid("$", LedgerFormatProblem.INVALID_JSON)
    }
}

private val DECIMAL = Regex("-?[0-9]+(?:\\.[0-9]+)?")
private val DATE = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
private val UTC_INSTANT =
    Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]{1,9})?Z")

internal class LedgerRecord(element: JsonElement, private val path: String = "") {
    private val fields = (element as? JsonObject) ?: invalid(path.ifEmpty { "$" })

    fun path(key: String) = if (path.isEmpty()) key else "$path.$key"

    private fun field(key: String, optional: Boolean): JsonElement? {
        val value = fields.remove(key)
        if (value == null && !optional) invalid(path(key), LedgerFormatProblem.MISSING)
        return value?.takeUnless { optional && it.isJsonNull }
    }

    fun finish() {
        if (fields.size() != 0) invalid(path.ifEmpty { "$" })
    }

    fun text(key: String): String = field(key, false)!!.textAt(path(key))

    fun optionalText(key: String): String? = field(key, true)?.textAt(path(key))

    fun id(key: String = "id"): String = text(key).also { if (it.isBlank()) invalid(path(key)) }

    fun currency(key: String) =
        text(key).let { code ->
            Currency.entries.firstOrNull { it.name == code } ?: invalid(path(key))
        }

    fun flag(key: String, default: Boolean? = null): Boolean {
        val value = field(key, default != null)
        if (value == null) return checkNotNull(default)
        return (value as? JsonPrimitive)?.takeIf { it.isBoolean }?.asBoolean ?: invalid(path(key))
    }

    fun number(key: String, default: Long? = null): Long {
        val value = field(key, default != null)
        if (value == null) return checkNotNull(default)
        val number = (value as? JsonPrimitive)?.takeIf { it.isNumber } ?: invalid(path(key))
        return try {
            number.asBigDecimal.longValueExact()
        } catch (_: ArithmeticException) {
            invalid(path(key))
        }
    }

    fun array(key: String, optional: Boolean = false): JsonArray {
        val value = field(key, optional)
        if (value == null) return JsonArray()
        return value as? JsonArray ?: invalid(path(key))
    }

    fun <T> records(key: String, read: LedgerRecord.(Int) -> T): List<T> =
        array(key).mapIndexed { index, value ->
            LedgerRecord(value, "${path(key)}[$index]").run { read(index).also { finish() } }
        }

    fun date(key: String): Long = readDate(text(key), path(key))

    fun nullableDate(key: String): Long? =
        field(key, false)!!
            .takeUnless { it.isJsonNull }
            ?.let { readDate(it.textAt(path(key)), path(key)) }

    fun optionalDate(key: String): Long? = optionalText(key)?.let { readDate(it, path(key)) }

    fun instant(key: String): Instant {
        val value = text(key)
        if (!UTC_INSTANT.matches(value) || value.substring(17, 19) == "60") invalid(path(key))
        return try {
            Instant.parse(value).also {
                if (it.toString().take(19) != value.take(19)) invalid(path(key))
            }
        } catch (_: DateTimeException) {
            invalid(path(key))
        }
    }

    fun amount(key: String, currency: Currency): Long = readAmount(text(key), currency, path(key))

    fun optionalAmount(key: String, currency: Currency): Long? =
        optionalText(key)?.let { readAmount(it, currency, path(key)) }

    fun money(key: String): Money? =
        field(key, true)?.let {
            LedgerRecord(it, path(key)).run {
                val currency = currency("currency")
                Money(amount("amount", currency), currency).also { finish() }
            }
        }
}

internal fun JsonElement.textAt(path: String): String =
    (this as? JsonPrimitive)
        ?.takeIf { it.isString }
        ?.asString
        ?.also { text -> if (text.codePoints().anyMatch { it in 0xD800..0xDFFF }) invalid(path) }
        ?: invalid(path)

private fun readDate(value: String, path: String): Long {
    if (!DATE.matches(value)) invalid(path)
    return try {
        LocalDate.parse(value).toEpochDay()
    } catch (_: DateTimeException) {
        invalid(path)
    }
}

private fun readAmount(text: String, currency: Currency, path: String): Long {
    if (!DECIMAL.matches(text)) invalid(path)
    if (text.substringAfter('.', "").length > currency.minorDigits) {
        invalid(path, LedgerFormatProblem.MONEY_PRECISION)
    }
    val significant = text.removePrefix("-").trimStart('0')
    if (significant.substringBefore('.').length > 19) invalid(path, LedgerFormatProblem.MONEY_RANGE)
    val decimal = significant.ifEmpty { "0" }
    return try {
        val minor = BigDecimal(decimal).movePointRight(currency.minorDigits)
        (if (text.startsWith('-')) minor.negate() else minor).longValueExact()
    } catch (_: ArithmeticException) {
        invalid(path, LedgerFormatProblem.MONEY_RANGE)
    }
}

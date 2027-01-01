package com.dayone.app.domain.json

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Pure Kotlin RFC 8259 JSON utilities and strict UTF-8 decoder shared by backup and Drive sync
 * codecs so JVM unit tests run without Android `org.json` stubs.
 *
 * ## Security Invariants
 * - **Strict UTF-8:** [decodeStrictUtf8] uses `CodingErrorAction.REPORT` so malformed or truncated
 *   byte sequences fail with [CharacterCodingException] instead of substituting replacement chars.
 * - **Depth Limit:** Rejects container nesting deeper than [maxDepth] (`DEFAULT_MAX_JSON_DEPTH = 32`).
 * - **Strict Grammar:** Rejects duplicate object keys, raw control characters (`< 0x20`), unpaired
 *   UTF-16 surrogates (raw or `\uXXXX`-escaped), invalid escapes/numbers, and trailing tokens.
 */
object StrictJson {

    const val DEFAULT_MAX_JSON_DEPTH: Int = 32

    /**
     * Decodes UTF-8 [bytes] strictly using [CodingErrorAction.REPORT].
     *
     * @throws CharacterCodingException when [bytes] contain malformed or unmappable UTF-8 sequences.
     */
    fun decodeStrictUtf8(bytes: ByteArray): String =
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()

    /**
     * Parses a single JSON root object from [input] enforcing [maxDepth] and strict RFC 8259 rules.
     *
     * @throws IllegalArgumentException on any syntax error, depth overflow, or duplicate key.
     */
    fun parseRootObject(
        input: String,
        maxDepth: Int = DEFAULT_MAX_JSON_DEPTH,
    ): Map<String, Any?> = MiniJsonParser(input, maxDepth).parseRootObject()

    /** Returns an optional boolean property from [map], falling back to [defaultValue] if absent/null. */
    fun parseOptionalBoolean(
        map: Map<*, *>,
        key: String,
        defaultValue: Boolean,
    ): Boolean? {
        if (!map.containsKey(key) || map[key] == null) return defaultValue
        return map[key] as? Boolean
    }

    /** Encodes [value] as a properly escaped RFC 8259 JSON string literal. */
    fun quoteString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code < 0x20) {
                    sb.append("\\u")
                    sb.append(ch.code.toString(16).padStart(4, '0'))
                } else {
                    sb.append(ch)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    private class MiniJsonParser(
        private val input: String,
        private val maxDepth: Int,
    ) {
        private var pos = 0
        private var depth = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWhitespace()
            val value = parseObject()
            skipWhitespace()
            if (pos != input.length) {
                throw IllegalArgumentException("μη αναμενόμενοι χαρακτήρες στο τέλος")
            }
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= input.length) throw IllegalArgumentException("απρόσμενο τέλος JSON")
            return when (input[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("μη αναμενόμενος χαρακτήρας '${input[pos]}'")
            }
        }

        private fun enterContainer() {
            depth++
            if (depth > maxDepth) {
                throw IllegalArgumentException("υπέρβαση μέγιστου βάθους JSON ($maxDepth)")
            }
        }

        private fun exitContainer() {
            depth--
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            enterContainer()
            try {
                val map = linkedMapOf<String, Any?>()
                skipWhitespace()
                if (peek() == '}') {
                    pos++
                    return map
                }
                while (true) {
                    skipWhitespace()
                    val key = parseString()
                    if (map.containsKey(key)) {
                        throw IllegalArgumentException("διπλότυπο κλειδί JSON '$key'")
                    }
                    skipWhitespace()
                    expect(':')
                    val value = parseValue()
                    map[key] = value
                    skipWhitespace()
                    when (peek()) {
                        ',' -> pos++
                        '}' -> {
                            pos++
                            return map
                        }
                        else -> throw IllegalArgumentException("αναμενόταν ',' ή '}'")
                    }
                }
            } finally {
                exitContainer()
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            enterContainer()
            try {
                val list = mutableListOf<Any?>()
                skipWhitespace()
                if (peek() == ']') {
                    pos++
                    return list
                }
                while (true) {
                    list.add(parseValue())
                    skipWhitespace()
                    when (peek()) {
                        ',' -> pos++
                        ']' -> {
                            pos++
                            return list
                        }
                        else -> throw IllegalArgumentException("αναμενόταν ',' ή ']'")
                    }
                }
            } finally {
                exitContainer()
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < input.length) {
                val ch = input[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= input.length) throw IllegalArgumentException("ημιτελές escape sequence")
                        when (val esc = input[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                val firstCode = readUnicodeEscapeCodeUnit()
                                val firstChar = firstCode.toChar()
                                when {
                                    firstChar.isHighSurrogate() -> {
                                        if (pos + 2 > input.length || input[pos] != '\\' || input[pos + 1] != 'u') {
                                            throw IllegalArgumentException("ασύζευκτο high surrogate escape")
                                        }
                                        pos += 2
                                        val secondCode = readUnicodeEscapeCodeUnit()
                                        val secondChar = secondCode.toChar()
                                        if (!secondChar.isLowSurrogate()) {
                                            throw IllegalArgumentException("μη έγκυρο ζεύγος surrogate escape")
                                        }
                                        sb.append(firstChar)
                                        sb.append(secondChar)
                                    }
                                    firstChar.isLowSurrogate() -> {
                                        throw IllegalArgumentException("ασύζευκτο low surrogate escape")
                                    }
                                    else -> sb.append(firstChar)
                                }
                            }
                            else -> throw IllegalArgumentException("άγνωστο escape '\\$esc'")
                        }
                    }
                    else -> {
                        if (ch.code < 0x20) {
                            throw IllegalArgumentException("μη επιτρεπτός χαρακτήρας ελέγχου (0x${ch.code.toString(16).padStart(2, '0')})")
                        }
                        when {
                            ch.isHighSurrogate() -> {
                                if (pos >= input.length || !input[pos].isLowSurrogate()) {
                                    throw IllegalArgumentException("ασύζευκτο high surrogate στο JSON")
                                }
                                sb.append(ch)
                                sb.append(input[pos++])
                            }
                            ch.isLowSurrogate() -> {
                                throw IllegalArgumentException("ασύζευκτο low surrogate στο JSON")
                            }
                            else -> sb.append(ch)
                        }
                    }
                }
            }
            throw IllegalArgumentException("μη κλειστό string")
        }

        private fun readUnicodeEscapeCodeUnit(): Int {
            if (pos + 4 > input.length) {
                throw IllegalArgumentException("μη έγκυρο \\u escape")
            }
            val hex = input.substring(pos, pos + 4)
            val code = hex.toIntOrNull(16)
                ?: throw IllegalArgumentException("μη έγκυρο \\u$hex")
            pos += 4
            return code
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek() == '-') pos++
            if (pos >= input.length || !input[pos].isDigit()) {
                throw IllegalArgumentException("μη έγκυρος αριθμός")
            }
            if (input[pos] == '0') {
                pos++
            } else {
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            var isFloating = false
            if (peek() == '.') {
                isFloating = true
                pos++
                if (pos >= input.length || !input[pos].isDigit()) {
                    throw IllegalArgumentException("μη έγκυρος δεκαδικός αριθμός")
                }
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            if (peek() == 'e' || peek() == 'E') {
                isFloating = true
                pos++
                if (peek() == '+' || peek() == '-') pos++
                if (pos >= input.length || !input[pos].isDigit()) {
                    throw IllegalArgumentException("μη έγκυρος εκθέτης")
                }
                while (pos < input.length && input[pos].isDigit()) pos++
            }
            val token = input.substring(start, pos)
            return if (isFloating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("μη έγκυρος αριθμός $token")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()
                    ?: throw IllegalArgumentException("μη έγκυρος αριθμός $token")
            }
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!input.startsWith(literal, pos)) {
                throw IllegalArgumentException("αναμενόταν $literal")
            }
            pos += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isJsonWhitespace()) {
                pos++
            }
        }

        private fun Char.isJsonWhitespace(): Boolean =
            this == ' ' || this == '\t' || this == '\n' || this == '\r'

        private fun peek(): Char? = if (pos < input.length) input[pos] else null

        private fun expect(expected: Char) {
            if (pos >= input.length || input[pos] != expected) {
                throw IllegalArgumentException("αναμενόταν '$expected'")
            }
            pos++
        }
    }
}

package com.example.engine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PhpRuntimePreprocessor {

    private val shortEchoRegex = Regex("""<\?=\s*(.*?)\s*\?>""", setOf(RegexOption.DOT_MATCHES_ALL))
    private val phpBlockRegex = Regex("""<\?php\s*(.*?)\s*\?>""", setOf(RegexOption.DOT_MATCHES_ALL))

    fun containsPhp(source: String): Boolean =
        source.contains("<?php", ignoreCase = true) || source.contains("<?=")

    fun evaluate(source: String, appName: String = "Faysal Native", versionName: String = "1.0.0"): String {
        if (!containsPhp(source)) return source

        val vars = mutableMapOf<String, String>(
            "app_name" to appName,
            "appName" to appName,
            "version" to versionName
        )
        val arrays = mutableMapOf<String, List<String>>()

        // First process <?php ... ?> blocks in order
        var output = phpBlockRegex.replace(source) { match ->
            executePhpBlock(match.groupValues[1], vars, arrays, appName, versionName)
        }

        // Then process <?= $expr ?> short echoes
        output = shortEchoRegex.replace(output) { match ->
            evalExpression(match.groupValues[1], vars, appName, versionName)
        }

        return output
    }

    private fun executePhpBlock(
        code: String,
        vars: MutableMap<String, String>,
        arrays: MutableMap<String, List<String>>,
        appName: String,
        versionName: String
    ): String {
        val sb = StringBuilder()
        val foreachOutputs = mutableListOf<String>()

        // Handle simple foreach ($arr as $item) { echo ...; }
        val foreachRegex = Regex(
            """foreach\s*\(\s*\$(\w+)\s+as\s+\$(\w+)\s*\)\s*\{(.*?)\}""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)
        )
        val remaining = foreachRegex.replace(code) { m ->
            val arrName = m.groupValues[1]
            val itemVar = m.groupValues[2]
            val body = m.groupValues[3]
            val items = arrays[arrName].orEmpty()
            val rendered = items.joinToString("\n") { itemVal ->
                val localVars = vars.toMutableMap().apply { put(itemVar, itemVal) }
                executeStatements(body, localVars, arrays, appName, versionName)
            }
            foreachOutputs.add(rendered)
            ""
        }

        sb.append(executeStatements(remaining, vars, arrays, appName, versionName))
        foreachOutputs.forEach { sb.append(it) }
        return sb.toString()
    }

    private fun executeStatements(
        code: String,
        vars: MutableMap<String, String>,
        arrays: MutableMap<String, List<String>>,
        appName: String,
        versionName: String
    ): String {
        val out = StringBuilder()
        val statements = code.split(";")
        for (rawStmt in statements) {
            val stmt = rawStmt.trim()
            if (stmt.isEmpty() || stmt.startsWith("//") || stmt.startsWith("#")) continue

            // Array assignment: $items = ["A", "B"] or array("A", "B")
            val arrayAssign = Regex("""^\$(\w+)\s*=\s*(?:\[(.*)\]|array\((.*)\))$""", RegexOption.DOT_MATCHES_ALL).find(stmt)
            if (arrayAssign != null) {
                val name = arrayAssign.groupValues[1]
                val inner = arrayAssign.groupValues[2].ifBlank { arrayAssign.groupValues[3] }
                val items = inner.split(",").map { it.trim().trim('"', '\'') }.filter { it.isNotEmpty() }
                arrays[name] = items
                continue
            }

            // Variable assignment: $foo = "bar" . $baz
            val varAssign = Regex("""^\$(\w+)\s*=\s*(.+)$""").find(stmt)
            if (varAssign != null) {
                val name = varAssign.groupValues[1]
                val expr = varAssign.groupValues[2].trim()
                vars[name] = evalExpression(expr, vars, appName, versionName)
                continue
            }

            // echo / print statement
            val echoMatch = Regex("""^(?:echo|print)\s+(.+)$""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(stmt)
            if (echoMatch != null) {
                out.append(evalExpression(echoMatch.groupValues[1], vars, appName, versionName))
                continue
            }

            // define("KEY", "VALUE")
            val defineMatch = Regex("""^define\(\s*['"](\w+)['"]\s*,\s*(.+)\s*\)$""").find(stmt)
            if (defineMatch != null) {
                vars[defineMatch.groupValues[1]] = evalExpression(defineMatch.groupValues[2], vars, appName, versionName)
            }
        }
        return out.toString()
    }

    private fun evalExpression(
        expr: String,
        vars: Map<String, String>,
        appName: String,
        versionName: String
    ): String {
        // Split string concatenation by '.' outside quotes (simple practical split)
        val parts = splitConcat(expr)
        return parts.joinToString("") { part ->
            val p = part.trim()
            when {
                (p.startsWith("\"") && p.endsWith("\"")) || (p.startsWith("'") && p.endsWith("'")) -> {
                    val unquoted = p.substring(1, p.length - 1)
                    if (p.startsWith("\"")) interpolateVars(unquoted, vars) else unquoted
                }
                p.startsWith("$") -> vars[p.substring(1)] ?: ""
                p.startsWith("date(", ignoreCase = true) -> {
                    val fmt = Regex("""date\(\s*['"]([^'"]+)['"]\s*\)""", RegexOption.IGNORE_CASE).find(p)?.groupValues?.getOrNull(1) ?: "Y-m-d"
                    formatPhpDate(fmt)
                }
                p.equals("APP_NAME", ignoreCase = true) -> appName
                p.equals("APP_VERSION", ignoreCase = true) -> versionName
                p.toDoubleOrNull() != null -> p
                else -> p.trim('"', '\'')
            }
        }
    }

    private fun interpolateVars(text: String, vars: Map<String, String>): String {
        return Regex("""\$(\w+)""").replace(text) { m ->
            vars[m.groupValues[1]] ?: ""
        }
    }

    private fun splitConcat(expr: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inSingle = false
        var inDouble = false
        for (ch in expr) {
            when {
                ch == '\'' && !inDouble -> {
                    inSingle = !inSingle
                    current.append(ch)
                }
                ch == '"' && !inSingle -> {
                    inDouble = !inDouble
                    current.append(ch)
                }
                ch == '.' && !inSingle && !inDouble -> {
                    result.add(current.toString())
                    current.clear()
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) result.add(current.toString())
        return result
    }

    private fun formatPhpDate(phpFmt: String): String {
        val javaPattern = phpFmt
            .replace("Y", "yyyy")
            .replace("m", "MM")
            .replace("d", "dd")
            .replace("H", "HH")
            .replace("i", "mm")
            .replace("s", "ss")
        return runCatching {
            SimpleDateFormat(javaPattern, Locale.US).format(Date())
        }.getOrDefault(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
    }
}

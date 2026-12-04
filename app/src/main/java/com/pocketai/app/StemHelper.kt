package com.pocketai.app

import kotlin.math.*

object StemHelper {
    private val masses = mapOf(
        "H" to 1.008, "He" to 4.003, "Li" to 6.94, "Be" to 9.012, "B" to 10.81, "C" to 12.011,
        "N" to 14.007, "O" to 15.999, "F" to 18.998, "Ne" to 20.18, "Na" to 22.99, "Mg" to 24.305,
        "Al" to 26.982, "Si" to 28.085, "P" to 30.974, "S" to 32.06, "Cl" to 35.45, "K" to 39.098,
        "Ca" to 40.078, "Fe" to 55.845, "Cu" to 63.546, "Zn" to 65.38, "Br" to 79.904, "Ag" to 107.87, "I" to 126.9, "Ba" to 137.33
    )

    fun isStemQuery(q: String): Boolean = Regex(
        """(?i)\b(?:solve|calculate|derive|integrate|differentiate|molar|molarity|molality|ph|poh|mole|moles|stoichiometry|velocity|acceleration|force|newton|joule|watt|volt|ohm|ampere|momentum|kinetic|potential|entropy|enthalpy|wavelength|frequency|torque|density|pressure|gravity|quadratic|equation|derivative|integral|sqrt)\b|[=^*/+\-]|\d+\s*[eE][+-]?\d+"""
    ).containsMatchIn(q)

    fun molarMass(formula: String): Double? {
        var i = 0
        fun parseGroup(): Double {
            var sum = 0.0
            while (i < formula.length && formula[i] != ')') {
                if (formula[i] == '(') {
                    i++
                    val inner = parseGroup()
                    if (i < formula.length && formula[i] == ')') i++
                    val nStart = i
                    while (i < formula.length && formula[i].isDigit()) i++
                    sum += inner * (formula.substring(nStart, i).toIntOrNull() ?: 1)
                } else if (formula[i].isUpperCase()) {
                    val eStart = i++
                    if (i < formula.length && formula[i].isLowerCase()) i++
                    val el = formula.substring(eStart, i)
                    val m = masses[el] ?: return Double.NaN
                    val nStart = i
                    while (i < formula.length && formula[i].isDigit()) i++
                    sum += m * (formula.substring(nStart, i).toIntOrNull() ?: 1)
                } else return Double.NaN
            }
            return sum
        }
        val res = parseGroup()
        return if (i == formula.length && !res.isNaN() && res > 0.0) res else null
    }

    fun eval(raw: String): Double? = runCatching {
        val s = raw.replace(" ", "").replace("×", "*").replace("÷", "/").replace("pi", PI.toString(), true)
        val parser = object {
            var pos = 0
            fun ch() = if (pos < s.length) s[pos] else '\u0000'
        fun parseExpr(): Double {
            var x = parseTerm()
            while (ch() == '+' || ch() == '-') { val op = s[pos++]; val y = parseTerm(); x = if (op == '+') x + y else x - y }
            return x
        }
        fun parseTerm(): Double {
            var x = parsePow()
            while (ch() == '*' || ch() == '/') { val op = s[pos++]; val y = parsePow(); x = if (op == '*') x * y else x / y }
            return x
        }
        fun parsePow(): Double {
            val x = parseUnary()
            return if (ch() == '^') { pos++; x.pow(parsePow()) } else x
        }
        fun parseUnary(): Double = when (ch()) {
            '+' -> { pos++; parseUnary() }
            '-' -> { pos++; -parseUnary() }
            '(' -> { pos++; val v = parseExpr(); if (ch() == ')') pos++; v }
            else -> {
                val st = pos
                if (ch().isLetter()) {
                    while (ch().isLetter()) pos++
                    val fn = s.substring(st, pos).lowercase()
                    if (fn == "e") E else {
                        if (ch() == '(') pos++
                        val a = parseExpr()
                        if (ch() == ')') pos++
                        when (fn) {
                            "sqrt" -> sqrt(a); "abs" -> abs(a); "ln" -> ln(a); "log" -> log10(a)
                            "sin" -> sin(Math.toRadians(a)); "cos" -> cos(Math.toRadians(a)); "tan" -> tan(Math.toRadians(a))
                            else -> Double.NaN
                        }
                    }
                } else {
                    while (ch().isDigit() || ch() == '.' || ((ch() == 'e' || ch() == 'E') && pos > st)) {
                        pos++; if ((s[pos - 1] == 'e' || s[pos - 1] == 'E') && (ch() == '+' || ch() == '-')) pos++
                    }
                    s.substring(st, pos).toDouble()
                }
            }
        }
        }
        val v = parser.parseExpr()
        if (parser.pos == s.length && v.isFinite()) v else null
    }.getOrNull()

    fun buildStemHint(q: String): String {
        val hints = mutableListOf<String>()
        Regex("""(?i)\b(?:molar\s*mass|molecular\s*(?:mass|weight)|mw)\s*(?:of\s+)?([A-Z][A-Za-z0-9()]{1,20})""").find(q)?.groupValues?.get(1)?.let { f ->
            molarMass(f)?.let { hints.add("Exact molar mass of $f = ${"%.3f".format(it)} g/mol") }
        }
        Regex("""(?<![A-Za-z0-9.])((?:\d+(?:\.\d+)?|\b(?:sqrt|sin|cos|tan|log|ln)\([^)]+\)|[()+\-*/^]){3,})""").find(q)?.groupValues?.get(1)?.let { ex ->
            if (ex.any { it in "+-*/^" || it == '(' }) eval(ex)?.let { hints.add("Exact computed value of $ex = ${if (it % 1.0 == 0.0) it.toLong().toString() else "%.4f".format(it)}") }
        }
        val low = q.lowercase()
        val consts = buildList {
            if (Regex("""\b(gravity|free\s*fall|projectile|weight|g)\b""").containsMatchIn(low)) add("g=9.8 m/s^2")
            if (Regex("""\b(ideal\s*gas|pv=nrt|moles?|kelvin|gas)\b""").containsMatchIn(low)) add("R=8.314 J/(mol·K), N_A=6.022e23")
            if (Regex("""\b(light|photon|wavelength|frequency|relativity|energy)\b""").containsMatchIn(low)) add("c=3e8 m/s, h=6.626e-34 J·s")
            if (Regex("""\b(coulomb|charge|electric|electron)\b""").containsMatchIn(low)) add("k_e=8.99e9 N·m^2/C^2, e=1.602e-19 C")
        }
        if (consts.isNotEmpty()) hints.add("Constants: ${consts.joinToString(", ")}")
        hints.add("Format: Given -> Formula -> Step-by-step substitution -> Final Answer with SI units.")
        return hints.joinToString("\n")
    }
}

package dev.omega24.geode

import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import kotlin.test.assertEquals

/** One case of a rule: what goes in and what comes out. */
class Case<I, R>(val name: String, val input: I, val result: R)

/** A case that is named after what goes in. */
infix fun <I, R> I.gives(result: R) = Case("$this".ifBlank { "nothing" }, this, result)

/** One test for each case; its name stands in the failure. */
fun <I, R> table(vararg cases: Case<I, R>, rule: (I) -> R): List<DynamicTest> =
    cases.map { case -> dynamicTest(case.name) { assertEquals(case.result, rule(case.input)) } }

/** The same rule for each of [all], which says what is wrong with one or null. */
fun <T> each(all: Iterable<T>, name: (T) -> String = { "$it" }, wrong: (T) -> String?): List<DynamicTest> =
    all.map { one -> dynamicTest(name(one)) { assertEquals(null, wrong(one)) } }

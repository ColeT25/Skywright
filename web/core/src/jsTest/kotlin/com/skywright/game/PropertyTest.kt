package com.skywright.game

import kotlin.random.Random

internal fun <T> checkProperty(
    seed: Int,
    cases: Int,
    generate: (Random) -> T,
    assertProperty: (T) -> Unit,
) {
    require(cases > 0)
    val random = Random(seed)
    repeat(cases) { index ->
        val input = generate(random)
        try {
            assertProperty(input)
        } catch (failure: Throwable) {
            val context = "Property failed at case ${index + 1}/$cases (seed $seed)\nInput: $input"
            throw AssertionError("$context\n$failure", failure)
        }
    }
}

package com.angelonmx.soncorder.common.ui

fun <T> T.ifDifferentFrom(other: T) =
    if (this != other) this else null

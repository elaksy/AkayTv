package com.akay.tv

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Kumandadaki arama / ses tuşundan ve sistem aramasından gelen istekler. */
object SearchBus {
    var tick by mutableIntStateOf(0)
    var query by mutableStateOf("")
    fun request() { tick++ }
}

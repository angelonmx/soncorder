package com.angelonmx.soncorder.domain.recordings_list

import android.net.Uri

data class Recording(
    val id: Long,
    val uri: Uri, // todo: use kotlin's uri?
    val name: String,
    val durationMs: Long,
    val size: Int,
    val dateTaken: Long,
    val mimeType: String,
    /** Carpeta dentro de Recordings/SonCorder/. Cadena vacia = raiz. */
    val folder: String = "",
)
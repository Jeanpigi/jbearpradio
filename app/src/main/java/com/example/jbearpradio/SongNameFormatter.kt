package com.example.jbearpradio

object SongNameFormatter {
    fun clean(raw: String): String =
        raw.removeSuffix(".mp3")
            .replace("_", " ")
            .replace("-", " - ")
            .trim()
}

package my.noveldokusha.features.reader

/** Positive displacement accelerates forward; negative slows and eventually reverses. */
internal fun analogScrollSpeed(displacementDp: Float): Float {
    val d = displacementDp.coerceIn(-120f, 120f)
    return if (d >= 0f) (42f + d * 2.65f).coerceAtMost(360f)
    else (42f + d * 2.65f).coerceAtLeast(-240f)
}

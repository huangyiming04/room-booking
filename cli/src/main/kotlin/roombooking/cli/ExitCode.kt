package roombooking.cli

/** Stable process results for scripts; HTTP status is the authoritative category. */
object ExitCode {
    const val OK = 0
    const val FAILURE = 1
    const val USAGE = 2
    const val AUTH = 3
    const val NOT_FOUND = 4
    const val CONFLICT = 5
    const val SERVER = 6
    const val UNAVAILABLE = 7

    fun forHttpStatus(status: Int): Int =
        when (status) {
            400, 422 -> USAGE
            401, 403 -> AUTH
            404 -> NOT_FOUND
            409 -> CONFLICT
            in 500..599 -> SERVER
            else -> FAILURE
        }
}

package family.tracker.lab

internal enum class RegionalSource { RECEIPTS, LIVE }

/** Main-thread selection. Reopening the same stream must reject its previous callbacks. */
internal class RegionalSelection {
    class Request(val source: RegionalSource)

    private var current: Request? = null
    val source get() = current?.source

    fun open(source: RegionalSource) = Request(source).also { current = it }
    fun accepts(request: Request) = current === request
    fun close() { current = null }
}

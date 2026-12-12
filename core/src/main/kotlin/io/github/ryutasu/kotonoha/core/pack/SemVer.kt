package io.github.ryutasu.kotonoha.core.pack

/** MAJOR.MINOR.PATCH, as used by pack_version (docs/content-pack.md). */
data class SemVer(val major: Int, val minor: Int, val patch: Int) : Comparable<SemVer> {
    override fun compareTo(other: SemVer) = compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })

    companion object {
        private val PATTERN = Regex("""(\d+)\.(\d+)\.(\d+)""")

        fun parse(s: String): SemVer? = PATTERN.matchEntire(s)?.destructured?.let { (a, b, c) ->
            SemVer(a.toInt(), b.toInt(), c.toInt())
        }

        /** True when [candidate] should replace [installed]; unparsable installed versions (pre-1.0 builds) count as older. */
        fun isNewer(candidate: String, installed: String?): Boolean {
            val c = parse(candidate) ?: return false
            val i = installed?.let(::parse) ?: return true
            return c > i
        }
    }
}

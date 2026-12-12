package io.github.ryutasu.kotonoha.core.pack

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PackMetaTest {
    private val base = mapOf(
        "format" to "kotonoha-pack", "schema_version" to "1", "schema_minor" to "0",
        "pack_id" to "kotonoha-public", "pack_version" to "1.0.0", "kind" to "public",
        "title" to "言の葉 公開內容包", "created_at" to "2026-12-12T00:00:00Z", "generator" to "x",
    )

    @Test fun acceptsValidPack() {
        val r = PackMeta.check(base, userVersion = 1)
        assertTrue(r is PackCheck.Ok)
        val m = (r as PackCheck.Ok).meta
        assertEquals("kotonoha-public", m.packId)
        assertEquals(PackKind.Public, m.kind)
    }

    @Test fun newerMinorIsAccepted() =
        assertTrue(PackMeta.check(base + ("schema_minor" to "7"), 1) is PackCheck.Ok)

    @Test fun newerMajorIsRejected() =
        assertEquals(PackCheck.NeedsNewerApp, PackMeta.check(base + ("schema_version" to "2"), 2))

    @Test fun olderMajorIsTooOld() =
        assertEquals(PackCheck.TooOld, PackMeta.check(base + ("schema_version" to "0"), 0))

    @Test fun wrongFormatOrMismatchedUserVersionIsInvalid() {
        assertTrue(PackMeta.check(base + ("format" to "anki"), 1) is PackCheck.Invalid)
        assertTrue(PackMeta.check(base, 3) is PackCheck.Invalid)
        assertTrue(PackMeta.check(base - "title", 1) is PackCheck.Invalid)
        assertTrue(PackMeta.check(base + ("pack_id" to "../evil"), 1) is PackCheck.Invalid)
        assertTrue(PackMeta.check(base + ("kind" to "secret"), 1) is PackCheck.Invalid)
        assertTrue(PackMeta.check(base + ("pack_version" to "20261212-ab12cd3"), 1) is PackCheck.Invalid)
        assertTrue(PackMeta.check(base + ("pack_version" to "2.0.0"), 1) is PackCheck.Invalid)
    }
}

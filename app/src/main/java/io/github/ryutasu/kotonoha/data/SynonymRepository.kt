package io.github.ryutasu.kotonoha.data

import io.github.ryutasu.kotonoha.core.synonym.SynonymEntry
import io.github.ryutasu.kotonoha.core.synonym.Synonyms
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Inject
import javax.inject.Singleton

/** Synonym notes of all installed packs, linked to the installed words; reloaded when packs change. A malformed pack hides the notes rather than crashing the app-wide flow. */
@Singleton
class SynonymRepository @Inject constructor(store: PackStore) {
    @OptIn(ExperimentalCoroutinesApi::class)
    val entries: Flow<List<SynonymEntry>> = store.packs
        .mapLatest { runCatching { Synonyms.resolve(store.synonymNotes(), store.wordRefs()) }.getOrDefault(emptyList()) }
        .shareIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Lazily, replay = 1)

    suspend fun forWord(mergeKey: String): List<SynonymEntry> = entries.first().filter { it.contains(mergeKey) }

    suspend fun entry(packId: String, key: String): SynonymEntry? = entries.first().firstOrNull { it.note.packId == packId && it.note.key == key }
}

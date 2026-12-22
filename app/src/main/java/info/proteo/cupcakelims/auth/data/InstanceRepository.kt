package info.proteo.cupcakelims.auth.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import info.proteo.cupcakelims.bench.data.BenchChecklistStore
import info.proteo.cupcakelims.core.network.ForceOfflineController
import info.proteo.cupcakelims.core.storage.ActiveContext
import info.proteo.cupcakelims.core.storage.KnownInstance
import info.proteo.cupcakelims.core.storage.KnownInstanceStore
import info.proteo.cupcakelims.core.storage.SecureTokenStore
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.data.backup.RestoredNotebookSummary
import info.proteo.cupcakelims.data.backup.TutorialNotebook
import info.proteo.cupcakelims.data.db.CupcakeDatabaseProvider
import info.proteo.cupcakelims.session.data.PendingAnnotationFileStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class InstanceRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val knownInstanceStore: KnownInstanceStore,
    private val databaseProvider: CupcakeDatabaseProvider,
    private val secureTokenStore: SecureTokenStore,
    private val pendingAnnotationFileStorage: PendingAnnotationFileStorage,
    private val forceOfflineController: ForceOfflineController,
    private val benchChecklistStore: BenchChecklistStore
) {
    @Volatile
    private var preTutorialForceOffline: Boolean? = null

    val activeContext: Flow<ActiveContext> = knownInstanceStore.activeContext

    private val loadedContext: StateFlow<ActiveContext?> = knownInstanceStore.activeContext
        .stateIn(CoroutineScope(SupervisorJob() + Dispatchers.Default), SharingStarted.Eagerly, null)

    fun currentContext(): ActiveContext = loadedContext.value ?: ActiveContext.None

    suspend fun awaitCurrentContext(): ActiveContext = loadedContext.filterNotNull().first()

    private suspend fun catchUpLoadedContext() {
        val actual = knownInstanceStore.activeContextSnapshot()
        withTimeoutOrNull(2_000) { loadedContext.first { it == actual } }
    }
    val knownInstances: Flow<List<KnownInstance>> = knownInstanceStore.instances
    val restoredNotebooks: Flow<List<RestoredNotebookSummary>> = knownInstanceStore.restoredNotebooks

    suspend fun addInstance(label: String, baseUrl: String): KnownInstance {
        val instance = KnownInstance(id = UUID.randomUUID().toString(), label = label, baseUrl = baseUrl)
        knownInstanceStore.addOrUpdate(instance)
        switchToInstance(instance)
        return instance
    }

    suspend fun switchToInstance(instance: KnownInstance) {
        leavingTutorial { knownInstanceStore.setActiveInstance(instance.id) }
        databaseProvider.databaseFor(instance.id)
    }

    suspend fun switchToStandalone() {
        leavingTutorial { knownInstanceStore.setActiveStandalone() }
        databaseProvider.databaseFor(null)
    }

    suspend fun switchToRestoredNotebook(notebook: RestoredNotebookSummary) {
        knownInstanceStore.addOrUpdateRestored(notebook)
        leavingTutorial { knownInstanceStore.setActiveRestored(notebook.id) }
        databaseProvider.databaseFor(notebook.storageKey)
    }

    private suspend fun leavingTutorial(switch: suspend () -> Unit) {
        val wasTutorial = knownInstanceStore.isTutorialActive()
        switch()
        if (wasTutorial) {
            databaseProvider.closeDatabase(TutorialNotebook.STORAGE_KEY)
            forceOfflineController.setForceOffline(preTutorialForceOffline ?: false)
            preTutorialForceOffline = null
            TutorialNotebook.consumeSimulatedNotice()
        }
        catchUpLoadedContext()
    }

    suspend fun registerRestoredNotebook(notebook: RestoredNotebookSummary, openImmediately: Boolean) {
        knownInstanceStore.addOrUpdateRestored(notebook)
        if (openImmediately) {
            switchToRestoredNotebook(notebook)
        }
    }

    suspend fun removeRestoredNotebook(notebook: RestoredNotebookSummary) {
        knownInstanceStore.removeRestored(notebook.id)
        databaseProvider.deleteNotebookFiles(notebook.storageKey)
        val contextKey = PendingAnnotationFileStorage.contextKey(notebook.storageKey)
        pendingAnnotationFileStorage.removeContext(contextKey)
        benchChecklistStore.clearContext(contextKey)
    }

    suspend fun enterTutorial(): Boolean {
        if (knownInstanceStore.isTutorialActive()) return false
        preTutorialForceOffline = forceOfflineController.isForceOffline.value
        val rebuilt = TutorialNotebook.prepare(context, databaseProvider, pendingAnnotationFileStorage)
        forceOfflineController.setForceOffline(true)
        knownInstanceStore.setTutorialActive(true)
        databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
        catchUpLoadedContext()
        return rebuilt
    }

    suspend fun resetTutorial() {
        TutorialNotebook.reset(context, databaseProvider, pendingAnnotationFileStorage)
        TutorialNotebook.clearProgress(context)
        benchChecklistStore.clearContext(TutorialNotebook.attachmentContextKey())
        if (knownInstanceStore.isTutorialActive()) {
            databaseProvider.databaseFor(TutorialNotebook.STORAGE_KEY)
            knownInstanceStore.reloadTutorial()
            catchUpLoadedContext()
        }
    }

    suspend fun exitTutorial() {
        if (!knownInstanceStore.isTutorialActive()) return
        val savedForceOffline = preTutorialForceOffline ?: false
        preTutorialForceOffline = null
        TutorialNotebook.consumeSimulatedNotice()
        knownInstanceStore.setTutorialActive(false)
        databaseProvider.closeDatabase(TutorialNotebook.STORAGE_KEY)
        forceOfflineController.setForceOffline(savedForceOffline)
        val restoredContext = knownInstanceStore.persistedContextSnapshot()
        if (restoredContext != ActiveContext.None) {
            databaseProvider.databaseFor(restoredContext.instanceIdOrNull())
        }
        catchUpLoadedContext()
    }

    suspend fun leaveActiveContext() {
        leavingTutorial { knownInstanceStore.clearActive() }
    }

    suspend fun removeInstance(instance: KnownInstance) {
        secureTokenStore.clear(instance.id)
        knownInstanceStore.remove(instance.id)
        val contextKey = PendingAnnotationFileStorage.contextKey(instance.id)
        pendingAnnotationFileStorage.removeContext(contextKey)
        benchChecklistStore.clearContext(contextKey)
    }

    fun observeLastVerifiedBackup(storageKey: String): Flow<Long?> =
        knownInstanceStore.observeLastVerifiedBackup(storageKey)

    suspend fun recordVerifiedBackup(storageKey: String, epochMillis: Long = System.currentTimeMillis()) {
        knownInstanceStore.recordVerifiedBackup(storageKey, epochMillis)
    }

    fun isTutorialActive(): Boolean = knownInstanceStore.isTutorialActive()

    fun deviceTokenFor(instanceId: String?): String? =
        if (RestoredNotebookSummary.isRestoredKey(instanceId) || TutorialNotebook.isTutorialKey(instanceId)) {
            null
        } else {
            secureTokenStore.deviceToken(instanceId)
        }
}

package info.proteo.cupcakelims.metadata.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import info.proteo.cupcakelims.auth.data.InstanceRepository
import info.proteo.cupcakelims.core.network.ApiError
import info.proteo.cupcakelims.core.network.userFacingMessage
import info.proteo.cupcakelims.core.storage.instanceIdOrNull
import info.proteo.cupcakelims.labgroup.data.LabGroupEntity
import info.proteo.cupcakelims.labgroup.data.LabGroupRepository
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionDto
import info.proteo.cupcakelims.metadata.data.FavouriteMetadataOptionRepository
import info.proteo.cupcakelims.metadata.data.FavouriteScope
import info.proteo.cupcakelims.metadata.data.MetadataColumnDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FavouritesViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val favouriteRepository: FavouriteMetadataOptionRepository,
    private val labGroupRepository: LabGroupRepository
) : ViewModel() {

    var targetColumn by mutableStateOf<MetadataColumnDto?>(null)
        private set
    var personalFavourites by mutableStateOf<List<FavouriteMetadataOptionDto>>(emptyList())
        private set
    var labGroupFavourites by mutableStateOf<List<FavouriteMetadataOptionDto>>(emptyList())
        private set
    var globalFavourites by mutableStateOf<List<FavouriteMetadataOptionDto>>(emptyList())
        private set
    var labGroups by mutableStateOf<List<LabGroupEntity>>(emptyList())
        private set
    var selectedScope by mutableStateOf(FavouriteScope.PERSONAL)
        private set
    var selectedLabGroupId by mutableStateOf<Long?>(null)
        private set
    var searchText by mutableStateOf("")
        private set
    var displayNameOverride by mutableStateOf("")
        private set
    var isSaving by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    fun favouritesFor(scope: FavouriteScope): List<FavouriteMetadataOptionDto> = when (scope) {
        FavouriteScope.PERSONAL -> personalFavourites
        FavouriteScope.LAB_GROUP -> labGroupFavourites
        FavouriteScope.GLOBAL -> globalFavourites
    }

    fun open(column: MetadataColumnDto) {
        targetColumn = column
        selectedScope = FavouriteScope.PERSONAL
        searchText = ""
        displayNameOverride = ""
        errorMessage = null
        viewModelScope.launch {
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            labGroupRepository.observeLabGroups(instanceId).first().let { groups ->
                labGroups = groups
                if (selectedLabGroupId == null) selectedLabGroupId = groups.firstOrNull()?.serverId
            }
            loadAll(instanceId, column.name)
        }
    }

    fun dismiss() {
        targetColumn = null
    }

    fun onScopeChange(scope: FavouriteScope) {
        selectedScope = scope
        searchText = ""
    }

    fun onLabGroupChange(labGroupId: Long) {
        selectedLabGroupId = labGroupId
        val column = targetColumn ?: return
        viewModelScope.launch {
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            loadLabGroupFavourites(instanceId, column.name)
        }
    }

    fun onSearchTextChange(text: String) {
        searchText = text
    }

    fun onDisplayNameChange(text: String) {
        displayNameOverride = text
    }

    private suspend fun loadAll(instanceId: String?, columnName: String) {
        favouriteRepository.fetchPersonalFavourites(instanceId, columnName).onSuccess { personalFavourites = it }
        favouriteRepository.fetchGlobalFavourites(instanceId, columnName).onSuccess { globalFavourites = it }
        loadLabGroupFavourites(instanceId, columnName)
    }

    private suspend fun loadLabGroupFavourites(instanceId: String?, columnName: String) {
        val labGroupId = selectedLabGroupId
        labGroupFavourites = if (labGroupId == null) {
            emptyList()
        } else {
            favouriteRepository.fetchLabGroupFavourites(instanceId, columnName, labGroupId).getOrDefault(emptyList())
        }
    }

    fun addToFavourites(value: String, onAdded: () -> Unit) {
        val column = targetColumn ?: return
        if (value.isBlank()) return
        val displayValue = displayNameOverride.trim().takeIf { it.isNotEmpty() }
        val labGroupId = if (selectedScope == FavouriteScope.LAB_GROUP) selectedLabGroupId ?: return else null
        viewModelScope.launch {
            isSaving = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            val result = favouriteRepository.createFavourite(
                instanceId,
                column.name,
                column.type,
                value,
                displayValue,
                labGroupId,
                selectedScope == FavouriteScope.GLOBAL
            )
            isSaving = false
            result.fold(
                onSuccess = {
                    displayNameOverride = ""
                    loadAll(instanceId, column.name)
                    onAdded()
                },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}

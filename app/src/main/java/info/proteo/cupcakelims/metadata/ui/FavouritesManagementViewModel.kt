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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class FavouritesManagementViewModel @Inject constructor(
    private val instanceRepository: InstanceRepository,
    private val favouriteRepository: FavouriteMetadataOptionRepository,
    private val labGroupRepository: LabGroupRepository
) : ViewModel() {

    var personalFavourites by mutableStateOf<List<FavouriteMetadataOptionDto>>(emptyList())
        private set
    var labGroupFavourites by mutableStateOf<List<FavouriteMetadataOptionDto>>(emptyList())
        private set
    var globalFavourites by mutableStateOf<List<FavouriteMetadataOptionDto>>(emptyList())
        private set
    var labGroups by mutableStateOf<List<LabGroupEntity>>(emptyList())
        private set
    var selectedLabGroupId by mutableStateOf<Long?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var errorMessage by mutableStateOf<String?>(null)
        private set

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            isLoading = true
            errorMessage = null
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            labGroups = labGroupRepository.observeLabGroups(instanceId).first()
            if (selectedLabGroupId == null) selectedLabGroupId = labGroups.firstOrNull()?.serverId

            favouriteRepository.fetchAllPersonalFavourites(instanceId).fold(
                onSuccess = { personalFavourites = it },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            favouriteRepository.fetchAllGlobalFavourites(instanceId).fold(
                onSuccess = { globalFavourites = it },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
            loadLabGroupFavourites(instanceId)
            isLoading = false
        }
    }

    fun onLabGroupChange(labGroupId: Long) {
        selectedLabGroupId = labGroupId
        viewModelScope.launch {
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            loadLabGroupFavourites(instanceId)
        }
    }

    private suspend fun loadLabGroupFavourites(instanceId: String?) {
        val labGroupId = selectedLabGroupId
        labGroupFavourites = if (labGroupId == null) {
            emptyList()
        } else {
            favouriteRepository.fetchAllLabGroupFavourites(instanceId, labGroupId).getOrDefault(emptyList())
        }
    }

    fun delete(favourite: FavouriteMetadataOptionDto) {
        viewModelScope.launch {
            val instanceId = instanceRepository.activeContext.first().instanceIdOrNull()
            favouriteRepository.deleteFavourite(instanceId, favourite.id).fold(
                onSuccess = { load() },
                onFailure = { error -> errorMessage = (error as? ApiError)?.userFacingMessage ?: error.message }
            )
        }
    }
}

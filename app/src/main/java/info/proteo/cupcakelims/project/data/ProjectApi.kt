package info.proteo.cupcakelims.project.data

import info.proteo.cupcakelims.protocol.data.PaginatedResponse
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Url

interface ProjectApi {
    @GET("projects/")
    suspend fun listProjects(@Header("Authorization") authorization: String): PaginatedResponse<ProjectDto>

    @GET
    suspend fun listProjectsPage(
        @Url absoluteUrl: String,
        @Header("Authorization") authorization: String
    ): PaginatedResponse<ProjectDto>

    @GET("projects/{id}/")
    suspend fun getProject(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    ): ProjectDto

    @POST("projects/")
    suspend fun createProject(
        @Header("Authorization") authorization: String,
        @Body body: CreateProjectRequest
    ): ProjectDto

    @PATCH("projects/{id}/")
    suspend fun updateProject(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long,
        @Body body: UpdateProjectRequest
    ): ProjectDto

    @DELETE("projects/{id}/")
    suspend fun deleteProject(
        @Header("Authorization") authorization: String,
        @Path("id") id: Long
    )
}

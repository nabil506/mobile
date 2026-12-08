package com.example.student_task_manager.network

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Query

interface TaskApiService {

    @GET("health")
    suspend fun getHealth(): Response<HealthResponse>

    @POST("auth/login")
    suspend fun login(
        @Body body: LoginRequest
    ): Response<AuthResponse>

    @POST("auth/register")
    suspend fun register(
        @Body body: RegisterRequest
    ): Response<AuthResponse>

    @GET("auth/me")
    suspend fun getMe(): Response<ProfileDto>

    @POST("auth/logout")
    suspend fun logout(): Response<MessageResponse>

    @GET("bootstrap")
    suspend fun getBootstrap(): Response<BootstrapResponse>

    @GET("courses")
    suspend fun getCourses(): Response<List<CourseDto>>

    @GET("tasks")
    suspend fun getTasks(
        @Query("q") query: String? = null,
        @Query("status") status: String? = null
    ): Response<List<TaskDto>>

    @GET("tasks/detail")
    suspend fun getTaskDetail(
        @Query("id") id: Int
    ): Response<TaskDto>

    @POST("tasks")
    suspend fun createTask(
        @Body body: CreateTaskRequest
    ): Response<TaskDto>

    @PUT("tasks")
    suspend fun updateTask(
        @Query("id") id: Int,
        @Body body: UpdateTaskRequest
    ): Response<TaskDto>

    @PATCH("tasks/toggle")
    suspend fun toggleTaskCompleted(
        @Query("id") id: Int
    ): Response<TaskDto>

    @DELETE("tasks")
    suspend fun deleteTask(
        @Query("id") id: Int
    ): Response<MessageResponse>

    @DELETE("tasks/completed")
    suspend fun clearCompletedTasks(): Response<ClearCompletedResponse>

    @POST("tasks/subtasks")
    suspend fun addSubTask(
        @Query("id") taskId: Int,
        @Body body: AddSubTaskRequest
    ): Response<TaskDto>

    @PATCH("tasks/subtasks/toggle")
    suspend fun toggleSubTask(
        @Query("id") taskId: Int,
        @Query("subTaskId") subTaskId: Int
    ): Response<TaskDto>

    @DELETE("tasks/subtasks")
    suspend fun deleteSubTask(
        @Query("id") taskId: Int,
        @Query("subTaskId") subTaskId: Int
    ): Response<DeleteSubTaskResponse>

    @GET("profile")
    suspend fun getProfile(): Response<ProfileDto>

    @PUT("profile")
    suspend fun updateProfile(
        @Body body: UpdateProfileRequest
    ): Response<ProfileDto>

    @GET("preferences")
    suspend fun getPreferences(): Response<PreferencesDto>

    @PUT("preferences")
    suspend fun updatePreferences(
        @Body body: UpdatePreferencesRequest
    ): Response<PreferencesDto>
}

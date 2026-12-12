package su.bvgm.grpc

import android.util.Log
import io.grpc.ManagedChannel
import io.grpc.ManagedChannelBuilder
import io.grpc.StatusException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import su.bvgm.Collection
import su.bvgm.ConfigServiceGrpcKt
import su.bvgm.GetConfigRequest
import su.bvgm.GetConfigResponse
import su.bvgm.ID
import su.bvgm.MediaFilter
import su.bvgm.MediaItem
import su.bvgm.MediaServiceGrpcKt
import su.bvgm.Tag
import su.bvgm.TagFilter
import java.util.concurrent.TimeUnit

class GrpcClient(host: String, port: Int, useTls: Boolean) {

    private val channel: ManagedChannel = if (useTls) {
        ManagedChannelBuilder.forAddress(host, port)
            .useTransportSecurity()
            .build()
    } else {
        ManagedChannelBuilder.forAddress(host, port)
            .usePlaintext()
            .build()
    }

    private val stub = MediaServiceGrpcKt.MediaServiceCoroutineStub(channel)
    private val configStub = ConfigServiceGrpcKt.ConfigServiceCoroutineStub(channel)

    private fun call(): MediaServiceGrpcKt.MediaServiceCoroutineStub =
        stub.withDeadlineAfter(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)

    private fun configCall(): ConfigServiceGrpcKt.ConfigServiceCoroutineStub =
        configStub.withDeadlineAfter(CALL_TIMEOUT_SECONDS, TimeUnit.SECONDS)

    fun getMediaListByFilter(filter: MediaFilter): Flow<MediaItem> = flow {
        try {
            call().getMediaListByFilter(filter).collect { emit(it) }
        } catch (e: Exception) {
            logError("getMediaListByFilter", e)
            throw e
        }
    }.flowOn(Dispatchers.IO)

    fun getCollections(id: Long): Flow<Collection> = flow {
        try {
            call().getCollections(ID.newBuilder().setID(id).build()).collect { emit(it) }
        } catch (e: Exception) {
            logError("getCollections", e)
            throw e
        }
    }.flowOn(Dispatchers.IO)

    fun getCollectionMedia(collectionId: Long): Flow<MediaItem> = flow {
        try {
            call().getCollectionMedia(ID.newBuilder().setID(collectionId).build()).collect { emit(it) }
        } catch (e: Exception) {
            logError("getCollectionMedia", e)
            throw e
        }
    }.flowOn(Dispatchers.IO)

    fun getTags(tokens: List<String>, pageNumber: Int, pageSize: Int): Flow<Tag> = flow {
        try {
            val req = TagFilter.newBuilder()
                .addAllTokens(tokens)
                .setPageNumber(pageNumber)
                .setPageSize(pageSize)
                .build()
            call().getTags(req).collect { emit(it) }
        } catch (e: Exception) {
            logError("getTags", e)
            throw e
        }
    }.flowOn(Dispatchers.IO)

    suspend fun getConfig(): GetConfigResponse {
        return try {
            configCall().getConfig(GetConfigRequest.getDefaultInstance())
        } catch (e: Exception) {
            logError("getConfig", e)
            throw e
        }
    }

    fun shutdown() {
        channel.shutdown().awaitTermination(5, TimeUnit.SECONDS)
    }

    private fun logError(method: String, e: Exception) {
        val status = if (e is StatusException) " [${e.status.code}: ${e.status.description}]" else ""
        Log.e("GrpcClient", "$method error$status: ${e.message}")
        var cause: Throwable? = e.cause
        var depth = 0
        while (cause != null && depth < 5) {
            Log.e("GrpcClient", "  cause[$depth]: ${cause.javaClass.simpleName}: ${cause.message}")
            cause = cause.cause
            depth++
        }
    }

    private companion object {
        const val CALL_TIMEOUT_SECONDS = 15L
    }
}
